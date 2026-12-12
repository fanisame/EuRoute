package com.courier.delivery.util

import com.courier.delivery.model.Order
import com.courier.delivery.model.OrderType
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.Normalizer

/**
 * CSV import / export.
 * Export: UTF-8 with BOM and ';' delimiter (opens correctly in Greek Excel and Google Sheets).
 * Import: auto-detects ';' ',' or TAB, UTF-8 or Windows-1253, with or without a header row.
 */
object CsvHelper {
    private const val DELIM = ';'

    // Default column order when the file has no recognisable header
    private val DEFAULT_ORDER = listOf("name", "phone", "postal", "address", "area", "type", "lat", "lon", "info", "tfrom", "tto")
    private val EXPORT_HEADER = listOf("name", "phone", "postal_code", "address", "area", "type", "latitude", "longitude", "info", "time_from", "time_to")

    private val RAW_SYNONYMS: Map<String, Set<String>> = mapOf(
        "name" to setOf("name", "customer", "customername", "ονομα", "πελατης", "επωνυμο", "ονοματεπωνυμο"),
        "phone" to setOf("phone", "tel", "telephone", "mobile", "τηλεφωνο", "τηλ", "κινητο"),
        "postal" to setOf("postal", "postalcode", "zip", "zipcode", "tk", "τκ", "ταχυδρομικοσ", "ταχυδρομικοσκωδικασ"),
        "address" to setOf("address", "street", "διευθυνση", "οδοσ", "οδος"),
        "area" to setOf("area", "city", "region", "περιοχη", "πολη"),
        "type" to setOf("type", "τυποσ", "τυπος", "ειδοσ", "ειδος"),
        "lat" to setOf("lat", "latitude", "πλατοσ", "πλατος"),
        "lon" to setOf("lon", "lng", "long", "longitude", "μηκοσ", "μηκος"),
        "info" to setOf("info", "notes", "note", "comment", "comments", "πληροφοριεσ", "σημειωσεισ", "σημειωσεις", "οροφοσ", "οροφος", "σχολια", "παρατηρησεισ", "παρατηρησεις"),
        "tfrom" to setOf("timefrom", "from", "after", "απο", "αποωρα", "μετα", "ωρααπο"),
        "tto" to setOf("timeto", "to", "until", "before", "εωσ", "εωσωρα", "μεχρι", "ωραεωσ")
    )

    // Normalise the synonyms the same way as the file headers (accents off, final sigma = sigma)
    private val SYNONYMS: Map<String, Set<String>> by lazy {
        RAW_SYNONYMS.mapValues { entry -> entry.value.map { normalize(it) }.toSet() }
    }

    fun decode(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, charset("windows-1253"))
        }
    }

    fun export(orders: List<Order>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append(EXPORT_HEADER.joinToString(DELIM.toString())).append("\r\n")
        for (o in orders) {
            val row = listOf(
                o.customerName,
                o.phone,
                o.postalCode,
                o.address,
                o.area,
                if (o.type == OrderType.DELIVERY) "DELIVERY" else "PICKUP",
                o.latitude?.toString() ?: "",
                o.longitude?.toString() ?: "",
                o.info.orEmpty(),
                o.timeFrom.orEmpty(),
                o.timeTo.orEmpty()
            )
            sb.append(row.joinToString(DELIM.toString()) { escape(it) }).append("\r\n")
        }
        return sb.toString()
    }

    private fun escape(value: String): String {
        val needsQuotes = value.any { it == DELIM || it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    fun parse(rawText: String): List<Order> {
        val text = rawText.removePrefix("\uFEFF")
        if (text.isBlank()) return emptyList()

        val firstLine = text.lineSequence().first()
        val delimiter = listOf(';', ',', '\t').maxByOrNull { d -> firstLine.count { it == d } } ?: ';'

        val rows = parseRows(text, delimiter)
        if (rows.isEmpty()) return emptyList()

        val headerNorm = rows[0].map { normalize(it) }
        val columns = mutableMapOf<String, Int>()
        for ((field, keys) in SYNONYMS) {
            val idx = headerNorm.indexOfFirst { it in keys }
            if (idx >= 0) columns[field] = idx
        }
        val hasHeader = columns.size >= 2
        if (!hasHeader) {
            columns.clear()
            DEFAULT_ORDER.forEachIndexed { i, field -> columns[field] = i }
        }
        val dataRows = if (hasHeader) rows.drop(1) else rows

        fun cell(row: List<String>, field: String): String {
            val idx = columns[field] ?: return ""
            return row.getOrNull(idx)?.trim() ?: ""
        }

        val result = mutableListOf<Order>()
        for (row in dataRows) {
            val address = cell(row, "address")
            if (address.isBlank()) continue
            val typeNorm = normalize(cell(row, "type"))
            val type = if (typeNorm == "pickup" || typeNorm == "p" || typeNorm == "παραλαβη") OrderType.PICKUP else OrderType.DELIVERY
            result.add(
                Order(
                    customerName = cell(row, "name").ifBlank { address },
                    phone = cell(row, "phone"),
                    postalCode = cell(row, "postal"),
                    address = address,
                    area = cell(row, "area"),
                    type = type,
                    latitude = cell(row, "lat").replace(',', '.').toDoubleOrNull(),
                    longitude = cell(row, "lon").replace(',', '.').toDoubleOrNull(),
                    info = cell(row, "info").ifBlank { null },
                    timeFrom = TimeUtil.clean(cell(row, "tfrom")),
                    timeTo = TimeUtil.clean(cell(row, "tto"))
                )
            )
        }
        return result
    }

    // Lower-case, strip accents, remove spaces/underscores/dashes
    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{M}+"), "")
            .replace('ς', 'σ')
            .replace(Regex("[\\s_\\-.]"), "")
    }

    private fun parseRows(text: String, delim: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else if (c == '"') {
                inQuotes = true
            } else if (c == delim) {
                row.add(field.toString())
                field.setLength(0)
            } else if (c == '\n') {
                row.add(field.toString())
                field.setLength(0)
                if (row.any { it.isNotBlank() }) rows.add(row)
                row = mutableListOf()
            } else if (c != '\r') {
                field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            if (row.any { it.isNotBlank() }) rows.add(row)
        }
        return rows
    }
}
