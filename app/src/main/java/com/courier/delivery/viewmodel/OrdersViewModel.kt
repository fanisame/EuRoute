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
import com.courier.delivery.util.GeocoderHelper
import com.courier.delivery.util.LocationHelper
import com.courier.delivery.util.Optimizer
import com.courier.delivery.util.PersistenceHelper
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

    /** (current, total) while missing coordinates are being looked up, otherwise null. */
    var geocodeProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private var geocodeJob: Job? = null
    private var lastCompleted: Pair<Int, Order>? = null

    fun load(context: Context) {
        lang = Lang.fromCode(PersistenceHelper.loadLang(context))
        completedCount = PersistenceHelper.loadCompleted(context)
        orders.clear()
        val loaded = PersistenceHelper.loadOrders(context)
        val location = LocationHelper.getLastKnownLocation(context)
        val updated = Optimizer.updateDistances(loaded, location?.latitude, location?.longitude)
        orders.addAll(updated)
    }

    fun setLanguage(newLang: Lang, context: Context) {
        lang = newLang
        PersistenceHelper.saveLang(context, newLang.code)
    }

    fun addOrder(order: Order, context: Context) {
        if (orders.size >= MAX_ORDERS) return
        orders.add(order)
        saveAndUpdate(context)
    }

    /** Marks the stop as done: removes it and counts it. Can be reverted with [undoComplete]. */
    fun completeOrder(order: Order, context: Context) {
        val idx = orders.indexOfFirst { it.id == order.id }
        if (idx < 0) return
        lastCompleted = idx to orders[idx]
        orders.removeAt(idx)
        completedCount++
        PersistenceHelper.saveCompleted(context, completedCount)
        saveAndUpdate(context)
    }

    fun undoComplete(context: Context) {
        val (idx, order) = lastCompleted ?: return
        lastCompleted = null
        orders.add(idx.coerceIn(0, orders.size), order)
        completedCount = (completedCount - 1).coerceAtLeast(0)
        PersistenceHelper.saveCompleted(context, completedCount)
        saveAndUpdate(context)
    }

    /** Moves the stop to the end of the list. */
    fun skipOrder(order: Order, context: Context) {
        val idx = orders.indexOfFirst { it.id == order.id }
        if (idx < 0 || orders.size < 2) return
        val item = orders.removeAt(idx)
        orders.add(item)
        saveAndUpdate(context)
    }

    /** @return false when no current location is available. */
    fun optimize(context: Context): Boolean {
        val location = LocationHelper.getLastKnownLocation(context) ?: return false
        val optimized = Optimizer.optimize(orders.toList(), location.latitude, location.longitude)
        orders.clear()
        orders.addAll(optimized)
        saveAndUpdate(context)
        return true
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
                added++
            }
        }
        if (added > 0) saveAndUpdate(context)
        return added
    }

    /** Looks up coordinates (Nominatim, ~1 request/second) for every order that has none. */
    fun geocodeMissing(context: Context, onDone: (found: Int) -> Unit) {
        if (geocodeJob?.isActive == true) return
        val appContext = context.applicationContext
        val targets = orders.filter { it.latitude == null || it.longitude == null }.map { it.id }
        if (targets.isEmpty()) {
            onDone(0)
            return
        }
        geocodeJob = viewModelScope.launch {
            var found = 0
            for ((i, id) in targets.withIndex()) {
                geocodeProgress = (i + 1) to targets.size
                val order = orders.firstOrNull { it.id == id } ?: continue
                val result = withContext(Dispatchers.IO) {
                    GeocoderHelper.geocode("${order.address}, ${order.area} ${order.postalCode}")
                }
                if (result != null) {
                    val idx = orders.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        orders[idx] = orders[idx].copy(latitude = result.first, longitude = result.second)
                        found++
                    }
                }
                delay(1100)
            }
            geocodeProgress = null
            saveAndUpdate(appContext)
            onDone(found)
        }
    }

    private fun saveAndUpdate(context: Context) {
        PersistenceHelper.saveOrders(context, orders)
        val location = LocationHelper.getLastKnownLocation(context)
        val updated = Optimizer.updateDistances(orders.toList(), location?.latitude, location?.longitude)
        orders.clear()
        orders.addAll(updated)
    }
}
