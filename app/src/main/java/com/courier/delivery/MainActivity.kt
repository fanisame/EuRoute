package com.courier.delivery

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.courier.delivery.ocr.ScanImportScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    EuRouteApp()
                }
            }
        }
    }
}

@Composable
fun EuRouteApp(vm: MainViewModel = viewModel()) {
    val el = vm.lang == "el"
    var tab by remember { mutableIntStateOf(0) }
    var showScan by remember { mutableStateOf(false) }

    BackHandler(enabled = showScan) { showScan = false }

    if (showScan) {
        ScanImportScreen(
            el = el,
            onImport = { lines ->
                vm.importLines(lines)
                showScan = false
                tab = 0
            },
            onClose = { showScan = false }
        )
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Text("📋") },
                        label = { Text(tr(el, "Στάσεις", "Stops")) }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Text("🚚") },
                        label = { Text(tr(el, "Παράδοση", "Delivery")) }
                    )
                }
            }
        ) { pad ->
            Box(modifier = Modifier.padding(pad).fillMaxSize()) {
                if (tab == 0) {
                    StopsScreen(vm, el, onScan = { showScan = true })
                } else {
                    DeliveryScreen(vm, el)
                }
            }
        }
    }
}

@Composable
fun StopsScreen(vm: MainViewModel, el: Boolean, onScan: () -> Unit) {
    var street by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var postal by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var pkgs by remember { mutableStateOf("1") }
    var showPaste by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Stop?>(null) }

    val openCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCsv(uri)
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(uri)
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.optimizeFromHere()
    }

    val suggestions = vm.suggest(street)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("EuRoute", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.toggleLang() }) { Text(if (el) "EL → EN" else "EN → EL") }
            }
        }

        if (vm.busy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        vm.notice?.let { n ->
            item {
                Card(modifier = Modifier.fillMaxWidth().clickable { vm.notice = null }) {
                    Text(n, modifier = Modifier.padding(12.dp))
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = street,
                    onValueChange = { street = it },
                    label = { Text(tr(el, "Οδός (ελληνικά ή greeklish)", "Street (Greek or Latin)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (suggestions.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        suggestions.forEach { s ->
                            TextButton(onClick = { street = s }) { Text(s) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text(tr(el, "Αριθμός", "No.")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = postal,
                        onValueChange = { postal = it },
                        label = { Text(tr(el, "ΤΚ", "Postal")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text(tr(el, "Πόλη / περιοχή", "City / area")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = info,
                        onValueChange = { info = it },
                        label = { Text(tr(el, "Όροφος / θέση στο φορτηγό", "Floor / truck position")) },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = pkgs,
                        onValueChange = { pkgs = it },
                        label = { Text(tr(el, "Δέματα", "Pkgs")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        vm.addStop(street, number, postal, city, info, pkgs.toIntOrNull() ?: 1)
                        street = ""
                        number = ""
                        info = ""
                        pkgs = "1"
                    },
                    enabled = street.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(tr(el, "Προσθήκη στάσης", "Add stop")) }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { showPaste = true }, modifier = Modifier.weight(1f)) {
                        Text(tr(el, "Επικόλληση", "Paste"))
                    }
                    OutlinedButton(onClick = onScan, modifier = Modifier.weight(1f)) {
                        Text(tr(el, "Φωτογραφίες", "Photos"))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { openCsv.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                        Text(tr(el, "Εισαγωγή CSV", "Import CSV"))
                    }
                    OutlinedButton(onClick = { saveCsv.launch("euroute.csv") }, modifier = Modifier.weight(1f)) {
                        Text(tr(el, "Εξαγωγή CSV", "Export CSV"))
                    }
                }
                Button(
                    onClick = {
                        permissions.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(tr(el, "Ταξινόμηση διαδρομής από εδώ (GPS)", "Sort route from here (GPS)")) }
            }
        }

        itemsIndexed(vm.stops, key = { _, s -> s.id }) { index, s ->
            StopCard(
                index = index,
                s = s,
                el = el,
                onInfo = { editing = s },
                onDelete = { vm.delete(s.id) }
            )
        }
    }

    if (showPaste) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text(tr(el, "Επικόλληση παραγγελιών (μία ανά γραμμή)", "Paste orders (one per line)")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.importLines(text.lines())
                    showPaste = false
                }) { Text(tr(el, "Προσθήκη", "Add")) }
            },
            dismissButton = {
                TextButton(onClick = { showPaste = false }) { Text(tr(el, "Ακύρωση", "Cancel")) }
            }
        )
    }

    editing?.let { st ->
        var text by remember(st.id) { mutableStateOf(st.info) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(tr(el, "Όροφος / θέση στο φορτηγό", "Floor / truck position")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setInfo(st.id, text)
                    editing = null
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text(tr(el, "Ακύρωση", "Cancel")) }
            }
        )
    }
}

@Composable
fun StopCard(index: Int, s: Stop, el: Boolean, onInfo: () -> Unit, onDelete: () -> Unit) {
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (s.done) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("${index + 1}. ${s.addressLine}", fontWeight = FontWeight.Bold)
            if (s.info.isNotBlank()) Text("ℹ ${s.info}")
            val meta = buildString {
                append("📦 ${s.packages}")
                if (s.lat == null && !s.done) append(tr(el, "  · χωρίς θέση στον χάρτη", "  · not on map yet"))
                val t = s.doneAt
                if (s.done && t != null) append("  · ✓ ${fmt.format(Date(t))}")
            }
            Text(meta, style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = onInfo) { Text(tr(el, "✎ Πληροφορία", "✎ Info")) }
                TextButton(onClick = onDelete) { Text("✕") }
            }
        }
    }
}

@Composable
fun DeliveryScreen(vm: MainViewModel, el: Boolean) {
    val ctx = LocalContext.current
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val pending = vm.stops.filter { !it.done }
    val done = vm.stops.filter { it.done }
    val cur = pending.firstOrNull()
    val next = pending.getOrNull(1)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            tr(el, "Παραδόθηκαν ${done.size} από ${vm.stops.size}", "Delivered ${done.size} of ${vm.stops.size}"),
            style = MaterialTheme.typography.titleMedium
        )

        if (cur == null) {
            Text(
                if (vm.stops.isEmpty()) tr(el, "Δεν υπάρχουν στάσεις ακόμα.", "No stops yet.")
                else tr(el, "Όλες οι παραδόσεις ολοκληρώθηκαν! 🎉", "All deliveries done! 🎉"),
                style = MaterialTheme.typography.titleLarge
            )
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr(el, "Τρέχουσα στάση", "Current stop"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        "${cur.street} ${cur.number}".trim(),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val tail = listOf(cur.postalCode, cur.city).filter { it.isNotBlank() }.joinToString(" ")
                    if (tail.isNotBlank()) Text(tail, style = MaterialTheme.typography.titleLarge)
                    if (cur.info.isNotBlank()) Text("ℹ ${cur.info}", style = MaterialTheme.typography.titleMedium)
                    Text("📦 ${cur.packages}", style = MaterialTheme.typography.titleMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { Nav.maps(ctx, cur) }, modifier = Modifier.weight(1f)) {
                    Text("Google Maps")
                }
                OutlinedButton(onClick = { Nav.waze(ctx, cur) }, modifier = Modifier.weight(1f)) {
                    Text("Waze")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.markDone(cur.id) }, modifier = Modifier.weight(1f)) {
                    Text(tr(el, "✓ Παραδόθηκε", "✓ Delivered"))
                }
                OutlinedButton(
                    onClick = { vm.skip(cur.id) },
                    enabled = next != null,
                    modifier = Modifier.weight(1f)
                ) { Text(tr(el, "Παράλειψη", "Skip")) }
            }
            if (next != null) {
                Text(tr(el, "Επόμενη: ", "Next: ") + next.addressLine, style = MaterialTheme.typography.bodyLarge)
            }
        }

        if (done.isNotEmpty()) {
            Text(tr(el, "Ολοκληρωμένες", "Completed"), style = MaterialTheme.typography.titleMedium)
            done.reversed().forEach { d ->
                val t = d.doneAt
                val time = if (t != null) fmt.format(Date(t)) else "--:--"
                Text("✓ $time  ${d.addressLine}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
