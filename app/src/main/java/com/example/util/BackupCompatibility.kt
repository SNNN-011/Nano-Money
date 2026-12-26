package com.example.util

import java.io.File

/** Classify by file contents. Old Drive names may end in .db even for a ZIP. */
internal object BackupCompatibility {
    private val sqlite = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private val regularName = Regex("""(?:NanoMoney|Catbit)_backup_\d{8}_\d{6}(?:_\d{3})?\.zip\.nmbackup""")

    fun listable(name: String, size: Long): Boolean =
        size > 0 && (name == "Cadangan_Data_NanoMoney.db" ||
            (listOf("Catbit_backup_", "NanoMoney_backup_", "DataNanoMoney_", "backup_").any { name.startsWith(it) } &&
                listOf(".db", ".zip", ".zip.nmbackup").any { name.endsWith(it, ignoreCase = true) }))

    fun isLegacyDatabase(file: File): Boolean {
        if (file.length() < 100) return false
        val header = ByteArray(sqlite.size)
        file.inputStream().use { java.io.DataInputStream(it).readFully(header) }
        return header.contentEquals(sqlite)
    }

    // Drive returns the newest item first. Never rotate legacy files, safety copies,
    // files with unrelated names, or the item that was just uploaded.
    fun rotationCandidates(files: List<Pair<String, String>>, protectedId: String?): List<String> =
        files.filter { regularName.matches(it.second) }.drop(5)
            .map { it.first }.filterNot { it == protectedId }

    suspend fun withSafetyCopy(
        upload: suspend () -> Boolean,
        restore: suspend () -> BackupHelper.RestoreResult
    ): BackupHelper.RestoreResult {
        val ready = try {
            upload()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!ready) return BackupHelper.RestoreResult(false,
            "Pemulihan dihentikan. Cadangan pengaman belum terunggah. Periksa frasa pemulihan, koneksi, akun dan ruang Drive.")
        return restore()
    }
}
