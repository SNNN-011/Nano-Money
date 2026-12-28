package com.example.util

import java.io.File

/** Classify by file contents. Local ZIP compatibility is independent of Drive. */
internal object BackupCompatibility {
    private val sqlite = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private val regularName = Regex("""Catbit_1_book_[a-f0-9-]{36}[.]book""")
    private val safetyName = Regex("""Catbit_1_safety_[a-f0-9-]{36}[.]book""")

    fun listable(name: String, size: Long): Boolean = size in 40..AccountArchive.MAX_BYTES &&
        (regularName.matches(name) || safetyName.matches(name))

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
            "Pemulihan dihentikan. Cadangan pengaman belum terunggah. Periksa koneksi, akun dan ruang Drive.")
        return restore()
    }
}
