package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.AppDatabase
import com.example.data.sync.SyncCursors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

/** Manual device backup. Reuses Catbit.book/1 and the existing ZIP restore path. */
internal object LocalBackup {
    private const val TAG = "LocalBackup"
    private const val MAX_COPY_BYTES = 520L * 1024 * 1024
    private val prefsName = "financial_tracker_prefs"

    enum class Kind { ENCRYPTED, BOOK, ZIP, LEGACY_DB, UNKNOWN }

    data class InspectResult(val kind: Kind, val staged: File)

    fun newFileName(): String =
        "Catbit_backup_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) +
            ".book"

    fun inspect(file: File): Kind = when {
        LocalBackupCrypto.isEncrypted(file) -> Kind.ENCRYPTED
        LocalBackupCrypto.isBook(file) -> Kind.BOOK
        BackupCompatibility.isLegacyDatabase(file) -> Kind.LEGACY_DB
        isZip(file) -> Kind.ZIP
        else -> Kind.UNKNOWN
    }

    suspend fun write(context: Context, destination: Uri, password: CharArray?): BackupHelper.RestoreResult =
        withContext(Dispatchers.IO) {
            val temps = mutableListOf<File>()
            try {
                currentCoroutineContext().ensureActive()
                val book = temp(context, "local-book-", ".book").also(temps::add)
                val db = AppDatabase.getDatabase(context)
                val store = SecurePrefsHelper.getEncryptedPrefs(context, prefsName)
                val digest = AccountArchive.snapshot(db, store, book)
                check(AccountArchive.verify(book).contentEquals(digest)) {
                    "Cadangan gagal diverifikasi sebelum disimpan."
                }
                val payload = if (password != null) {
                    temp(context, "local-lock-", ".book").also(temps::add).also {
                        LocalBackupCrypto.encrypt(book, it, password)
                    }
                } else book
                currentCoroutineContext().ensureActive()
                writeUri(context, destination, payload)
                BackupHelper.RestoreResult(true, "Cadangan tersimpan di perangkat.")
            } catch (cancelled: CancellationException) {
                deleteUri(context, destination)
                throw cancelled
            } catch (error: Exception) {
                deleteUri(context, destination)
                SecureLog.e(TAG, "Gagal membuat cadangan lokal", error)
                BackupHelper.RestoreResult(false, error.message ?: "Cadangan lokal gagal dibuat.")
            } finally {
                temps.forEach { runCatching { it.delete() } }
                password?.fill('\u0000')
            }
        }

    suspend fun stage(context: Context, source: Uri): InspectResult = withContext(Dispatchers.IO) {
        val staged = temp(context, "restore-local-", ".bin")
        try {
            val input = checkNotNull(context.contentResolver.openInputStream(source)) {
                "Berkas cadangan tidak bisa dibaca."
            }
            input.use { copyLimited(it, staged, MAX_COPY_BYTES) }
            InspectResult(inspect(staged), staged)
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
    }

    suspend fun restore(
        context: Context,
        staged: File,
        password: CharArray?
    ): BackupHelper.RestoreResult = withContext(Dispatchers.IO) {
        val temps = mutableListOf<File>()
        try {
            check(!SyncCursors.isSyncEnabled(context)) {
                "Matikan sinkronisasi cloud sebelum memulihkan dari berkas."
            }
            currentCoroutineContext().ensureActive()
            val result = when (inspect(staged)) {
                Kind.ZIP, Kind.LEGACY_DB -> BackupHelper.restoreBackup(context, staged)
                Kind.UNKNOWN -> BackupHelper.RestoreResult(false, "Berkas cadangan tidak dikenali atau rusak.")
                Kind.ENCRYPTED, Kind.BOOK -> restoreBook(context, staged, password, temps)
            }
            if (result.success) staged.delete()
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (wrong: LocalBackupCrypto.WrongPasswordException) {
            BackupHelper.RestoreResult(false, wrong.message ?: "Password salah atau berkas cadangan rusak.")
        } catch (error: Exception) {
            SecureLog.e(TAG, "Gagal memulihkan cadangan lokal", error)
            BackupHelper.RestoreResult(false, error.message ?: "Berkas cadangan tidak dapat dipulihkan.")
        } finally {
            temps.forEach { runCatching { it.delete() } }
            password?.fill('\u0000')
        }
    }

    private suspend fun restoreBook(
        context: Context,
        staged: File,
        password: CharArray?,
        temps: MutableList<File>
    ): BackupHelper.RestoreResult {
        val book = if (inspect(staged) == Kind.ENCRYPTED) {
            check(password != null && password.isNotEmpty()) { "Masukkan password cadangan." }
            temp(context, "restore-book-", ".book").also(temps::add).also {
                LocalBackupCrypto.decrypt(staged, it, password)
            }
        } else staged
        check(LocalBackupCrypto.isBook(book)) { "Isi cadangan tidak dikenali setelah dibuka." }
        AccountArchive.verify(book)
        val db = AppDatabase.getDatabase(context)
        val store = SecurePrefsHelper.getEncryptedPrefs(context, prefsName)
        val beforeFile = temp(context, "restore-before-", ".book").also(temps::add)
        val before = AccountArchive.snapshot(db, store, beforeFile)
        try {
            com.example.data.sync.SyncManager.withBookRestore {
                AccountArchive.replace(db, store, book, before) { !SyncCursors.isSyncEnabled(context) }
                AccountArchive.finish(context, db.openHelper.writableDatabase)
            }
            check(RestoreSyncMarker.markPending(context)) {
                "Buku sudah dipulihkan, tetapi penanda pemulihan gagal disimpan."
            }
            return BackupHelper.RestoreResult(true, "Buku berhasil dipulihkan.")
        } catch (error: Exception) {
            runCatching { AccountArchive.finish(context, db.openHelper.writableDatabase) }
            throw error
        }
    }

    private fun writeUri(context: Context, destination: Uri, source: File) {
        val output = checkNotNull(context.contentResolver.openOutputStream(destination, "wt")) {
            "Lokasi penyimpanan tidak bisa ditulis."
        }
        output.use { sink ->
            source.inputStream().use { input -> input.copyTo(sink) }
            sink.flush()
        }
    }

    private fun deleteUri(context: Context, destination: Uri) {
        runCatching { context.contentResolver.delete(destination, null, null) }
    }

    private fun temp(context: Context, prefix: String, suffix: String): File =
        File.createTempFile(prefix, suffix, context.cacheDir)

    private fun copyLimited(input: InputStream, target: File, maxBytes: Long) {
        var written = 0L
        target.outputStream().use { output ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                written += read
                check(written <= maxBytes) { "Berkas cadangan melebihi batas ukuran." }
                output.write(buffer, 0, read)
            }
        }
        check(written > 0L) { "Berkas cadangan kosong." }
    }

    private fun isZip(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        val header = ByteArray(4)
        file.inputStream().use { if (it.read(header) < 4) return false }
        if (header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte()) return false
        return try {
            ZipFile(file).use { it.entries().hasMoreElements() }
        } catch (_: Exception) {
            true
        }
    }
}
