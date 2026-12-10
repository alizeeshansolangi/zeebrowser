package com.zeebrowser.app.browser

data class PlainLoginEntry(
    val name: String,
    val url: String,
    val username: String,
    val password: String,
    val note: String = ""
)

object PasswordCsvCodec {

    private const val HEADER = "name,url,username,password,note"

    fun toChromeCsv(entries: List<PlainLoginEntry>): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        for (e in entries) {
            sb.append(escapeCsv(e.name)).append(',')
                .append(escapeCsv(e.url)).append(',')
                .append(escapeCsv(e.username)).append(',')
                .append(escapeCsv(e.password)).append(',')
                .append(escapeCsv(e.note)).append('\n')
        }
        return sb.toString()
    }

    fun parseChromeCsv(csvText: String): List<PlainLoginEntry> {
        val rows = parseCsvRows(csvText)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        val nameIdx = header.indexOf("name").takeIf { it >= 0 } ?: 0
        val urlIdx = header.indexOf("url").takeIf { it >= 0 } ?: 1
        val userIdx = header.indexOf("username").takeIf { it >= 0 } ?: 2
        val passIdx = header.indexOf("password").takeIf { it >= 0 } ?: 3
        val noteIdx = header.indexOf("note")

        val out = mutableListOf<PlainLoginEntry>()
        val startRow = if (header.contains("url") || header.contains("password")) 1 else 0
        for (i in startRow until rows.size) {
            val cols = rows[i]
            val url = cols.getOrNull(urlIdx)?.trim().orEmpty()
            val user = cols.getOrNull(userIdx)?.trim().orEmpty()
            val pass = cols.getOrNull(passIdx).orEmpty()
            if (url.isBlank() || pass.isEmpty()) continue
            val name = cols.getOrNull(nameIdx)?.trim().orEmpty()
                .ifBlank { UrlUtils.extractHost(url) ?: url }
            val note = if (noteIdx >= 0) cols.getOrNull(noteIdx)?.trim().orEmpty() else ""
            out += PlainLoginEntry(
                name = name,
                url = url,
                username = user,
                password = pass,
                note = note
            )
        }
        return out
    }

    private fun escapeCsv(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        if (!needsQuote) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                    }
                    '\n' -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\r' -> {}
                    else -> cell.append(c)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
        }
        return rows
    }
}
