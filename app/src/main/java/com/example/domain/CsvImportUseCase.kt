package com.example.domain

import com.example.data.FinancialRecord

class CsvImportUseCase {
    private val amountPattern = Regex("[0-9]+|[0-9]{1,3}([.][0-9]{3})+|[0-9]{1,3}(,[0-9]{3})+")
    // Neutralize spreadsheet formula injection on import
    private fun sanitizeCsvField(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.isNotEmpty() && trimmed[0] in setOf('=', '+', '-', '@', '\t', '\r', '\n')) {
            "'" + trimmed
        } else trimmed
    }

    // Parses a single CSV line acknowledging quotes and double quotes escape
    private fun parseCsvLine(line: String, sepChar: Char): List<String> {
        val result = mutableListOf<String>()
        var current = java.lang.StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i += 2
                } else {
                    inQuotes = !inQuotes
                    i++
                }
            } else if (c == sepChar && !inQuotes) {
                result.add(current.toString())
                current = java.lang.StringBuilder()
                i++
            } else {
                current.append(c)
                i++
            }
        }
        result.add(current.toString())
        return result
    }

    private fun records(input: java.io.Reader): Sequence<String> = sequence {
        val row = StringBuilder()
        var quoted = false
        var first = true
        val buffer = CharArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            for (index in 0 until count) {
                val char = buffer[index]
                if (first) {
                    first = false
                    if (char == '\uFEFF') continue
                }
                if (char == '"') quoted = !quoted
                if (!quoted && char == '\n') {
                    yield(row.toString().removeSuffix("\r"))
                    row.setLength(0)
                } else row.append(char)
            }
        }
        require(!quoted) { "Kutipan pada CSV tidak ditutup." }
        if (row.isNotEmpty()) yield(row.toString().removeSuffix("\r"))
    }

    // Attempt to parse standard date configurations
    private fun dateFormats(): List<java.text.SimpleDateFormat> {
        val formats = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd",
            "dd/MM/yyyy HH:mm:ss",
            "dd/MM/yyyy",
            "dd-MM-yyyy HH:mm:ss",
            "dd-MM-yyyy",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd"
        )
        return formats.map { java.text.SimpleDateFormat(it, java.util.Locale.getDefault()).apply { isLenient = false } }
    }

    private fun tryParseDate(dateStr: String, formats: List<java.text.SimpleDateFormat>): Long? {
        for (sdf in formats) {
            try {
                val pos = java.text.ParsePosition(0)
                val date = sdf.parse(dateStr, pos)
                if (date != null && pos.index == dateStr.length) return date.time
            } catch (e: Exception) {
                // Try next pattern
            }
        }
        return null
    }

    // Import from spreadsheet Excel / CSV
    fun parseCsvString(csvStr: String) = parse(csvStr.reader())

    fun parseStream(input: java.io.InputStream, maxBytes: Long): List<FinancialRecord> {
        val bounded = object : java.io.FilterInputStream(input) {
            var remaining = maxBytes
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val n = super.read(buffer, offset, length)
                if (n > 0) remaining -= n
                require(remaining >= 0) { "Ukuran file melebihi 20 MB." }
                return n
            }

            override fun read(): Int {
                val value = super.read()
                if (value >= 0) remaining--
                require(remaining >= 0) { "Ukuran file melebihi 20 MB." }
                return value
            }
        }
        return parse(bounded.reader(Charsets.UTF_8))
    }

    private fun parse(reader: java.io.Reader): List<FinancialRecord> {
        val formats by lazy(LazyThreadSafetyMode.NONE) { dateFormats() }
        val iterator = records(reader).iterator()
        if (!iterator.hasNext()) throw IllegalArgumentException("File CSV kosong.")
        
        var firstLine: String? = null
        while (iterator.hasNext()) {
            val line = iterator.next()
            if (line.trim().isNotEmpty()) {
                firstLine = line
                break
            }
        }
        if (firstLine == null) throw IllegalArgumentException("File CSV tidak memiliki data.")
        val separator = if (parseCsvLine(firstLine, ';').size > 1) ';' else ','
        val headers = parseCsvLine(firstLine, separator).map { it.trim().lowercase() }
        
        val descIndex = headers.indexOfFirst { it.contains("deskripsi") || it.contains("description") }
        val amountIndex = headers.indexOfFirst { it.contains("jumlah") || it.contains("amount") }
        val typeIndex = headers.indexOfFirst { it.contains("tipe") || it.contains("type") }
        val catIndex = headers.indexOfFirst { it.contains("kategori") || it.contains("category") }
        val dateIndex = headers.indexOfFirst { it.contains("tanggal") || it.contains("date") }
        val notesIndex = headers.indexOfFirst { it.contains("catatan") || it.contains("notes") }
        
        if (descIndex == -1 || amountIndex == -1 || typeIndex == -1 || catIndex == -1) {
            throw IllegalArgumentException("Header CSV harus mengandung kolom Deskripsi, Jumlah, Tipe, dan Kategori.")
        }
        
        val parsedList = mutableListOf<FinancialRecord>()
        var row = 1
        while (iterator.hasNext()) {
            val line = iterator.next()
            row++
            if (line.isBlank()) continue
            
            val columns = parseCsvLine(line, separator)
            require(columns.size == headers.size) { "Jumlah kolom pada record CSV $row tidak sesuai." }
            
            val rawDesc = sanitizeCsvField(columns[descIndex].trim())
            require(rawDesc.isNotEmpty()) { "Deskripsi CSV pada record $row kosong." }

            val rawAmountStr = columns[amountIndex].trim()
            require(rawAmountStr.matches(amountPattern)) {
                "Format nominal pada record CSV $row tidak valid."
            }
            val cleanAmountStr = rawAmountStr.replace(".", "").replace(",", "")
            val amount = cleanAmountStr.toLongOrNull()
            if (amount == null || amount <= 0) {
                throw IllegalArgumentException("Jumlah transaksi '$rawAmountStr' harus berupa angka positif.")
            }
            
            var type = columns[typeIndex].trim().lowercase()
            if (type.contains("pemasukan") || type.contains("income") || type == "masuk" || type == "+") {
                type = "income"
            } else if (type.contains("pengeluaran") || type.contains("expense") || type == "keluar" || type == "-") {
                type = "expense"
            } else {
                throw java.lang.IllegalArgumentException("Tipe transaksi '$type' harus 'Pemasukan' atau 'Pengeluaran'.")
            }
            
            val category = sanitizeCsvField(columns[catIndex].trim())
            if (category.isEmpty()) {
                throw java.lang.IllegalArgumentException("Kategori transaksi tidak boleh kosong.")
            }
            
            var date: Long = System.currentTimeMillis()
            if (dateIndex != -1 && dateIndex < columns.size) {
                val rawDateStr = columns[dateIndex].trim()
                if (rawDateStr.isNotEmpty()) {
                    date = rawDateStr.toLongOrNull()?.takeIf { it > 0 } ?: tryParseDate(rawDateStr, formats)
                        ?: throw IllegalArgumentException("Tanggal pada record CSV $row tidak valid.")
                }
            }
            
            val notes = if (notesIndex != -1 && notesIndex < columns.size) sanitizeCsvField(columns[notesIndex].trim()) else ""
            
            parsedList.add(
                FinancialRecord(
                    description = rawDesc,
                    amount = amount,
                    type = type,
                    category = category,
                    date = date,
                    notes = notes
                )
            )
        }
        
        if (parsedList.isEmpty()) {
            throw IllegalArgumentException("Tidak ada data transaksi valid yang ditemukan untuk diimpor.")
        }
        
        return parsedList
    }
}
