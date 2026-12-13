package com.courier.delivery.ocr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Οθόνη εισαγωγής από φωτογραφίες ετικετών (μία ή πολλές).
 * onImport παίρνει τις διευθύνσεις ως γραμμές κειμένου ("ODOS 12, 10563 ATHINA").
 * Συνδέστε το με την υπάρχουσα συνάρτηση που προσθέτει παραγγελίες / γεωκωδικοποιεί.
 */
@Composable
fun ScanImportScreen(
    el: Boolean,
    onImport: (List<String>) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember { mutableStateListOf<String>() }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                loading = true
                message = null
                var failed = 0
                var empty = 0
                for (uri in uris) {
                    try {
                        val stops = AddressParser.parse(OcrScanner.readLines(context, uri))
                        if (stops.isEmpty()) empty++
                        for (s in stops) {
                            val line = s.toLine()
                            if (items.none { it.equals(line, ignoreCase = true) }) items.add(line)
                        }
                    } catch (e: Exception) {
                        failed++
                    }
                }
                if (empty + failed > 0) {
                    message = if (el) "Χωρίς διεύθυνση: $empty φωτογραφίες, σφάλμα: $failed"
                    else "No address found: $empty photos, errors: $failed"
                }
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = { picker.launch("image/*") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (el) "Επιλογή φωτογραφιών ετικετών" else "Pick label photos")
        }

        if (loading) CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        message?.let { Text(it) }

        if (items.isNotEmpty()) {
            Text(
                if (el) "Έλεγξε και διόρθωσε πριν την εισαγωγή (${items.size} στάσεις)"
                else "Check and fix before importing (${items.size} stops)"
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(items) { index, text ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { items[index] = it },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { items.removeAt(index) }) { Text("✕") }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) {
                Text(if (el) "Ακύρωση" else "Cancel")
            }
            Button(
                onClick = { onImport(items.filter { it.isNotBlank() }) },
                enabled = items.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (el) "Εισαγωγή" else "Import")
            }
        }
    }
}
