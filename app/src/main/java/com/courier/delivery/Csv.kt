package com.courier.delivery

import com.courier.delivery.ocr.AddressParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Csv {

    fun export(stops: List<Stop>): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val sb = StringBuilder("street,number,postal,city,info,packages,status,delivered_at\n")
        for (s in stops) {
            val cells = listOf(
                s.street, s.number, s.postalCode, s.city, s.info, s.packages.toString(),
                if (s.done) "done" else "pending",
                s.doneAt?.let { fmt.format(Date(it)) } ?: ""
            )
            sb.append(cells.joinToString(",") { esc(it) }).append("\n")
        }
        return sb.toString()
    }

    private fun esc(v: String): String =
        if (v.any { it == ',' || it == ';' || it == '"' || it == '\n' }) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else v

    fun parseRows(text: String): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        val firstLine = clean.lineSequence().firstOrNull().orEmpty()
        val delim = if (firstLine.count { it == ';' } > firstLine.count { it == ',' }) ';' else ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endCell() {
            row.add(cell.toString())
            cell.setLength(0)
        }
        fun endRow() {
            endCell()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        while (i < clean.length) {
            val c = clean[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < clean.length && clean[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            } else if (c == '"') {
                inQuotes = true
            } else if (c == delim) {
                endCell()
            } else if (c == '\n') {
                endRow()
            } else if (c != '\r') {
                cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    private val streetNames = setOf("street", "odos", "address")
    private val numberNames = setOf("number", "no", "nr", "arithmos")
    private val postalNames = setOf("postal", "postalcode", "zip", "tk")
    private val cityNames = setOf("city", "poli")
    private val infoNames = setOf("info", "notes", "note", "floor", "orofos")
    private val pkgNames = setOf("packages", "pkgs", "qty", "temaxia")

    /** Εισαγωγή: με κεφαλίδα (street,number,postal,...), χωρίς κεφαλίδα (θέσεις), ή μία στήλη διεύθυνσης. */
    fun import(text: String): List<Stop> {
        val rows = parseRows(text)
        if (rows.isEmpty()) return emptyList()
        val head = rows[0].map { TextKey.key(it).replace(" ", "") }
        val hasHeader = head.any { it in streetNames }

        fun idx(names: Set<String>) = head.indexOfFirst { it in names }

        if (hasHeader) {
            val iStreet = idx(streetNames)
            val iNum = idx(numberNames)
            val iPostal = idx(postalNames)
            val iCity = idx(cityNames)
            val iInfo = idx(infoNames)
            val iPkg = idx(pkgNames)
            return rows.drop(1).mapNotNull { r ->
                fun cellAt(i: Int) = if (i >= 0) r.getOrNull(i)?.trim().orEmpty() else ""
                val street = cellAt(iStreet)
                if (street.isBlank()) null
                else Stop(
                    id = 0, street = street, number = cellAt(iNum), postalCode = cellAt(iPostal),
                    city = cellAt(iCity), info = cellAt(iInfo),
                    packages = cellAt(iPkg).toIntOrNull()?.coerceAtLeast(1) ?: 1
                )
            }
        }

        return rows.mapNotNull { r ->
            if (r.size >= 3) {
                val street = r[0].trim()
                if (street.isBlank()) null
                else Stop(
                    id = 0, street = street,
                    number = r.getOrNull(1)?.trim().orEmpty(),
                    postalCode = r.getOrNull(2)?.trim().orEmpty(),
                    city = r.getOrNull(3)?.trim().orEmpty(),
                    info = r.getOrNull(4)?.trim().orEmpty(),
                    packages = r.getOrNull(5)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                )
            } else {
                val line = r[0].trim()
                if (line.isBlank()) null
                else {
                    val p = AddressParser.parse(listOf(line)).firstOrNull()
                    if (p != null) Stop(0, p.street, p.number, p.postalCode, p.city) else Stop(0, line)
                }
            }
        }
    }
}
