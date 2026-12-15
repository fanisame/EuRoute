package com.courier.delivery.viewmodel

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.courier.delivery.model.Lang
import com.courier.delivery.model.Order
import com.courier.delivery.util.AddressBook
import com.courier.delivery.util.FreshLocation
import com.courier.delivery.util.GeoSearch
import com.courier.delivery.util.Grouping
import com.courier.delivery.util.LocationHelper
import com.courier.delivery.util.Optimizer
import com.courier.delivery.util.PackagePhotos
import com.courier.delivery.util.PersistenceHelper
import com.courier.delivery.util.geoQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OrdersViewModel : ViewModel() {
    companion object {
        const val MAX_ORDERS = 200
    }

    val orders: SnapshotStateList<Order> = mutableStateListOf()

    var lang by mutableStateOf(Lang.EL)
        private set

    /** Stops completed today. */
    var completedCount by mutableIntStateOf(0)
        private set

    /** (current, total) while locations are being looked up, otherwise null. */
    var geocodeProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private var geocodeJob: Job? = null
    private var lastCompleted: List<Pair<Int, Order>>? = null

    fun load(context: Context) {
        lang = Lang.fromCode(PersistenceHelper.loadLang(context))
        completedCount = PersistenceHelper.loadCompleted(context)
        orders.clear()
        val loaded = PersistenceHelper.loadOrders(context)
        AddressBook.seedIfEmpty(context, loaded)
        PackagePhotos.purge(context, loaded.mapNotNull { it.photoPath }.toSet())
        val location = LocationHelper.getLastKnownLocation(context)
        val updated = Optimizer.updateDistances(loaded, location?.latitude, location?.longitude)
        orders.addAll(updated)
    }

    fun setLanguage(newLang: Lang, context: Context) {
        lang = newLang
        PersistenceHelper.saveLang(context, newLang.code)
    }

    /** Adds the order, remembers it in the address book and looks up its location in the background. */
    fun addOrder(order: Order, context: Context) {
        if (orders.size >= MAX_ORDERS) return
        AddressBook.remember(context, order)
        orders.add(order)
        saveAndUpdate(context)
        if (order.latitude == null || order.longitude == null) {
            geocodeMissing(context)
        }
    }

    /** Sets a confirmed location (e.g. picked from several matches) and clears the "check location" flag. */
    fun setOrderLocation(id: String, lat: Double, lon: Double, context: Context) {
        val idx = orders.indexOfFirst { it.id == id }
        if (idx < 0) return
        val updated = orders[idx].copy(latitude = lat, longitude = lon, geoNote = null)
        orders[idx] = updated
        AddressBook.remember(context, updated, countUse = false)
        saveAndUpdate(context)
    }

    /** Marks one or more orders (e.g. all packages of a stop) as done. Can be reverted with [undoComplete]. */
    fun completeOrders(list: List<Order>, context: Context) {
        val ids = list.map { it.id }.toSet()
        val removed = mutableListOf<Pair<Int, Order>>()
        for (i in orders.indices) {
            if (orders[i].id in ids) removed.add(i to orders[i])
        }
        if (removed.isEmpty()) return
        for (item in removed.asReversed()) orders.removeAt(item.first)
        lastCompleted = removed
        completedCount += removed.size
        PersistenceHelper.saveCompleted(context, completedCount)
        saveAndUpdate(context)
        // photos of finished orders go away (the last batch is kept so that Undo still has its photos)
        PackagePhotos.purge(
            context,
            (orders.mapNotNull { it.photoPath } + removed.mapNotNull { it.second.photoPath }).toSet()
        )
    }

    fun completeOrder(order: Order, context: Context) = completeOrders(listOf(order), context)

    fun undoComplete(context: Context) {
        val items = lastCompleted ?: return
        lastCompleted = null
        for ((idx, order) in items) orders.add(idx.coerceIn(0, orders.size), order)
        completedCount = (completedCount - items.size).coerceAtLeast(0)
        PersistenceHelper.saveCompleted(context, completedCount)
        saveAndUpdate(context)
    }

    /** Moves the whole stop (all packages at that address) to the end of the list. */
    fun skipOrder(order: Order, context: Context) {
        val key = Grouping.key(order)
        val group = orders.filter { Grouping.key(it) == key }
        if (group.isEmpty() || group.size == orders.size) return
        orders.removeAll { Grouping.key(it) == key }
        orders.addAll(group)
        saveAndUpdate(context)
    }

    /**
     * Sorts the route from a fresh position. Orders without a pin are placed near the other orders of the
     * same ΤΚ (instead of being thrown to the end of the route). [onResult] gets false when there is no position.
     */
    fun optimize(context: Context, onResult: (Boolean) -> Unit) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val location = FreshLocation.get(appContext)
            if (location == null) {
                onResult(false)
                return@launch
            }
            val current = orders.toList()
            val byPostal = current
                .filter { it.latitude != null && it.longitude != null && it.postalCode.isNotBlank() }
                .groupBy { it.postalCode.trim() }
            val estimated = current.map { o ->
                if (o.latitude == null || o.longitude == null) {
                    val group = byPostal[o.postalCode.trim()]
                    if (group != null) {
                        o.copy(
                            latitude = group.map { it.latitude!! }.average(),
                            longitude = group.map { it.longitude!! }.average()
                        )
                    } else o
                } else o
            }
            val optimized = Optimizer.optimize(estimated, location.latitude, location.longitude)
            val originalById = current.associateBy { it.id }
            orders.clear()
            orders.addAll(optimized.map { originalById[it.id] ?: it })
            saveAndUpdate(appContext)
            onResult(true)
        }
    }

    /** Forgets every remembered pin and finds all the locations again. */
    fun resetLocations(context: Context) {
        AddressBook.clearCoords(context)
        for (i in orders.indices) {
            orders[i] = orders[i].copy(latitude = null, longitude = null, geoNote = null)
        }
        saveAndUpdate(context)
        geocodeMissing(context)
    }

    /** Adds imported orders (skipping duplicates and respecting the limit). @return how many were added. */
    fun importOrders(context: Context, imported: List<Order>): Int {
        var added = 0
        for (o in imported) {
            if (orders.size >= MAX_ORDERS) break
            val duplicate = orders.any {
                it.address.equals(o.address, ignoreCase = true) &&
                    it.postalCode == o.postalCode &&
                    it.customerName.equals(o.customerName, ignoreCase = true)
            }
            if (!duplicate) {
                orders.add(o)
                AddressBook.remember(context, o)
                added++
            }
        }
        if (added > 0) saveAndUpdate(context)
        return added
    }

    /**
     * Looks up coordinates for every order that has none (Nominatim, ~1 request/second).
     * - a pin already confirmed for the same address + ΤΚ is reused without any request
     * - when several different places match (same street name and ΤΚ), the one closest to the courier is
     *   used and the order is flagged "ambiguous" so the location can be checked
     */
    fun geocodeMissing(context: Context, onDone: (found: Int) -> Unit = {}) {
        if (geocodeJob?.isActive == true) return
        val appContext = context.applicationContext
        if (orders.none { it.latitude == null || it.longitude == null }) {
            onDone(0)
            return
        }
        geocodeJob = viewModelScope.launch {
            var found = 0
            val tried = HashSet<String>()
            while (true) {
                val targets = orders
                    .filter { (it.latitude == null || it.longitude == null) && it.id !in tried }
                    .map { it.id }
                if (targets.isEmpty()) break
                val offset = tried.size
                val total = offset + targets.size
                for ((i, id) in targets.withIndex()) {
                    tried.add(id)
                    geocodeProgress = (offset + i + 1) to total
                    val order = orders.firstOrNull { it.id == id } ?: continue

                    val known = AddressBook.findCoords(appContext, order.address, order.postalCode)
                    if (known != null) {
                        val idx = orders.indexOfFirst { it.id == id }
                        if (idx >= 0) {
                            orders[idx] = orders[idx].copy(latitude = known.first, longitude = known.second, geoNote = null)
                            found++
                        }
                        continue
                    }

                    val near = LocationHelper.getLastKnownLocation(appContext)
                    val result = withContext(Dispatchers.IO) {
                        GeoSearch.candidatesWithFallback(
                            geoQuery(order.address, order.area, order.postalCode),
                            near?.latitude,
                            near?.longitude
                        )
                    }
                    val candidates = result.candidates
                    if (candidates.isNotEmpty()) {
                        val best = candidates[0]
                        // an approximate pin (house number or street dropped) is always flagged for checking
                        val streetOnly = result.approximate
                        val ambiguous = streetOnly || GeoSearch.isAmbiguous(candidates)
                        val idx = orders.indexOfFirst { it.id == id }
                        if (idx >= 0) {
                            val updated = orders[idx].copy(
                                latitude = best.lat,
                                longitude = best.lon,
                                geoNote = if (streetOnly) "street" else if (ambiguous) "ambiguous" else null
                            )
                            orders[idx] = updated
                            // only a certain pin is remembered for next time
                            if (!ambiguous) AddressBook.remember(appContext, updated, countUse = false)
                            found++
                        }
                    }
                    delay(1100)
                }
            }
            geocodeProgress = null
            saveAndUpdate(appContext)
            onDone(found)
        }
    }

    private fun saveAndUpdate(context: Context) {
        // packages for the same address always stay together
        val regrouped = Grouping.regroup(orders.toList())
        PersistenceHelper.saveOrders(context, regrouped)
        val location = LocationHelper.getLastKnownLocation(context)
        val updated = Optimizer.updateDistances(regrouped, location?.latitude, location?.longitude)
        orders.clear()
        orders.addAll(updated)
    }
}
