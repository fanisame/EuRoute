package com.courier.delivery

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.courier.delivery.ocr.AddressParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val appCtx: Application = app
    private val store = Store(app)

    var stops by mutableStateOf(store.loadStops())
        private set

    var streetHistory by mutableStateOf(store.loadStreets())
        private set

    var lang by mutableStateOf(store.lang)
        private set

    var busy by mutableStateOf(false)
        private set

    var notice by mutableStateOf<String?>(null)

    private var nextId: Long = (stops.maxOfOrNull { it.id } ?: 0L) + 1L

    private val el: Boolean
        get() = lang == "el"

    private fun persist() {
        store.saveStops(stops)
    }

    fun toggleLang() {
        lang = if (lang == "el") "en" else "el"
        store.lang = lang
    }

    // ---------- προσθήκη ----------

    fun addStop(street: String, number: String, postal: String, city: String, info: String, packages: Int) {
        if (street.isBlank()) return
        addDrafts(
            listOf(
                Stop(
                    id = 0, street = street.trim(), number = number.trim(), postalCode = postal.trim(),
                    city = city.trim(), info = info.trim(), packages = packages.coerceAtLeast(1)
                )
            )
        )
    }

    /** Ίδια διεύθυνση που περιμένει ήδη = ένα δέμα παραπάνω στην ίδια στάση (ομαδοποίηση). */
    fun addDrafts(drafts: List<Stop>) {
        val list = stops.toMutableList()
        for (d in drafts) {
            if (d.street.isBlank()) continue
            val idx = list.indexOfFirst { !it.done && it.groupKey == d.groupKey }
            if (idx >= 0) {
                val e = list[idx]
                list[idx] = e.copy(
                    packages = e.packages + d.packages,
                    info = if (e.info.isBlank()) d.info else e.info
                )
            } else {
                val at = list.indexOfLast { !it.done } + 1
                list.add(at, d.copy(id = nextId++))
            }
        }
        stops = list
        persist()
        rememberStreets(drafts.map { it.street })
        geocodeMissing()
    }

    fun importLines(lines: List<String>) {
        val drafts = lines.mapNotNull { raw ->
            val line = raw.trim()
            if (line.isBlank()) {
                null
            } else {
                val p = AddressParser.parse(listOf(line)).firstOrNull()
                if (p != null) Stop(0, p.street, p.number, p.postalCode, p.city) else Stop(0, line)
            }
        }
        addDrafts(drafts)
        notice = tr(el, "Προστέθηκαν ${drafts.size} γραμμές", "Added ${drafts.size} lines")
    }

    private fun rememberStreets(newStreets: List<String>) {
        val merged = (newStreets.map { it.trim() } + streetHistory).filter { it.isNotBlank() }
        val seen = HashSet<String>()
        streetHistory = merged.filter { seen.add(TextKey.key(it)) }.take(500)
        store.saveStreets(streetHistory)
    }

    /** Προτάσεις δρόμων από αυτούς που έχεις ξαναγράψει (ελληνικά ή greeklish). */
    fun suggest(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        val k = TextKey.key(query)
        if (k.isEmpty()) return emptyList()
        return streetHistory.filter {
            val ck = TextKey.key(it)
            ck.contains(k) && ck != k
        }.take(5)
    }

    // ---------- ροή παράδοσης ----------

    fun markDone(id: Long) {
        val s = stops.firstOrNull { it.id == id } ?: return
        val rest = stops.filter { it.id != id }
        stops = rest + s.copy(done = true, doneAt = System.currentTimeMillis())
        persist()
    }

    fun skip(id: Long) {
        val s = stops.firstOrNull { it.id == id } ?: return
        val rest = stops.filter { it.id != id }
        val at = rest.indexOfLast { !it.done } + 1
        stops = rest.toMutableList().apply { add(at, s) }
        persist()
    }

    fun delete(id: Long) {
        stops = stops.filter { it.id != id }
        persist()
    }

    fun setInfo(id: Long, info: String) {
        stops = stops.map { if (it.id == id) it.copy(info = info.trim()) else it }
        persist()
    }

    // ---------- γεωκωδικοποίηση / διαδρομή ----------

    private fun geocodeMissing() {
        viewModelScope.launch {
            val todo = stops.filter { !it.done && it.lat == null }
            for (s in todo) {
                val p = Geo.geocode(appCtx, s) ?: continue
                stops = stops.map { if (it.id == s.id) it.copy(lat = p.first, lng = p.second) else it }
                persist()
            }
        }
    }

    fun optimizeFromHere() {
        viewModelScope.launch {
            busy = true
            val loc = LocationHelper.current(appCtx)
            if (loc == null) {
                notice = tr(
                    el,
                    "Δεν βρέθηκε θέση GPS. Έλεγξε την άδεια τοποθεσίας.",
                    "No GPS fix. Check the location permission."
                )
                busy = false
                return@launch
            }
            for (s in stops.filter { !it.done && it.lat == null }) {
                val p = Geo.geocode(appCtx, s) ?: continue
                stops = stops.map { if (it.id == s.id) it.copy(lat = p.first, lng = p.second) else it }
            }
            val pending = stops.filter { !it.done }
            val done = stops.filter { it.done }
            stops = Route.nearestFirst(loc.latitude, loc.longitude, pending) + done
            persist()
            val missing = stops.count { !it.done && it.lat == null }
            notice = if (missing == 0) {
                tr(el, "Η διαδρομή ταξινομήθηκε από την τρέχουσα θέση.", "Route sorted from your position.")
            } else {
                tr(
                    el,
                    "Ταξινομήθηκε. $missing στάσεις δεν βρέθηκαν στον χάρτη και μπήκαν στο τέλος.",
                    "Sorted. $missing stops were not found on the map and were put last."
                )
            }
            busy = false
        }
    }

    // ---------- CSV ----------

    fun importCsv(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    appCtx.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() } ?: ""
                }
                val drafts = Csv.import(text)
                addDrafts(drafts)
                notice = tr(el, "Εισήχθησαν ${drafts.size} γραμμές από CSV", "Imported ${drafts.size} CSV rows")
            } catch (e: Exception) {
                notice = tr(el, "Σφάλμα ανάγνωσης CSV", "CSV read error")
            }
        }
    }

    fun exportCsv(uri: Uri) {
        val snapshot = stops
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    appCtx.contentResolver.openOutputStream(uri)?.use {
                        it.write(("\uFEFF" + Csv.export(snapshot)).toByteArray(Charsets.UTF_8))
                    }
                }
                notice = tr(el, "Το CSV αποθηκεύτηκε", "CSV saved")
            } catch (e: Exception) {
                notice = tr(el, "Σφάλμα αποθήκευσης CSV", "CSV save error")
            }
        }
    }
}
