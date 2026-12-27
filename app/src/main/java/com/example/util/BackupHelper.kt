package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import com.example.util.SecureLog
import com.example.data.AppDatabase
import com.example.data.sync.SyncCursors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Internal archive only. Contains the database key and selected settings.
 * The Drive uploader must encrypt this ZIP using the recovery phrase before
 * transmission. PIN, consent and recovery phrase stay on the device.
 */
object BackupHelper {

    private const val TAG = "BackupHelper"

    // Format 2: manifest + kunci DB + prefs terenkripsi sebagai teks.
    // Format 1 (lama) tidak punya entri baru; pemulihannya tetap didukung.
    private const val FORMAT_VERSION = 2
    private const val ENTRY_DB = "database/financial_tracker_database"
    private const val ENTRY_KEY = "db_key.txt"
    private const val ENTRY_MANIFEST = "manifest.json"
    private const val PREFIX_RAW_PREFS = "shared_prefs/"
    private const val PREFIX_JSON_PREFS = "prefs_json/"

    private const val MAX_DB_BYTES = 500L * 1024 * 1024
    private const val MAX_PREFS_BYTES = 1L * 1024 * 1024
    private const val MAX_ARCHIVE_BYTES = 520L * 1024 * 1024

    /**
     * Prefs yang TIDAK pernah ikut cadangan:
     * - sync_meta: posisi sinkron perangkat ini (kalau ikut, sinkronisasi kacau)
     * - secure_db_prefs: wadah kunci DB (kunci sendiri ikut lewat entri db_key.txt)
     * - pin_prefs: hash PIN (sengaja tidak dipindah antar perangkat)
     * - onboarding_prefs: klasifikasi instalasi dan status tur khusus perangkat ini
     * - ai_cloud_consent_prefs: izin tidak boleh ikut pindah perangkat
     */
    private val EXCLUDED_PREFS = setOf(
        "sync_meta", "secure_db_prefs", "pin_prefs", "ai_cloud_consent_prefs",
        com.example.ui.onboarding.ONBOARDING_PREFS_NAME
    )

    /**
     * Prefs terenkripsi. XML mentahnya terikat Keystore perangkat asal sehingga
     * TIDAK portabel; nilainya diekspor lewat API (lihat PrefsBackupCodec) lalu
     * diimpor ulang di perangkat tujuan.
     */
    private val ENCRYPTED_PREFS = listOf(
        "security_prefs",
        "app_security_prefs",
        "financial_tracker_prefs"
    )

    internal fun canTransferRawPreferences(name: String): Boolean =
        name in setOf("app_display_prefs", "reminder_prefs", "ui_prefs")

    sealed interface BackupResult {
        data class Success(val file: File) : BackupResult
        data class Error(val message: String) : BackupResult
    }

    data class RestoreResult(val success: Boolean, val message: String)

    /** Nama berkas cadangan bertanggal: Catbit_backup_<stamp>.zip */
    fun newBackupFileName(): String =
        "Catbit_backup_" +
            SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) +
            ".zip"

    /**
     * Membuat ZIP cadangan di cache (bukan penyimpanan permanen). Pemanggil
     * bertanggung jawab menghapus berkasnya setelah selesai (unggah/manual).
     */
    suspend fun performBackup(context: Context): BackupResult = withContext(Dispatchers.IO) {
        var zipFile: File? = null
        try {
            val db = AppDatabase.getDatabase(context)

            // 1. Database tidak boleh sedang transaksi.
            val inTransaction = try {
                db.openHelper.writableDatabase.inTransaction()
            } catch (e: Exception) {
                false
            }
            if (inTransaction) {
                TelemetryHelper.trackBackupAction("backup", false, "Database is in active transaction")
                return@withContext BackupResult.Error("Database sedang dalam transaksi aktif oleh proses lain. Mohon tunggu sejenak.")
            }

            try {
                db.openHelper.writableDatabase.query("SELECT 1", emptyArray()).use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getInt(0)
                    }
                }
            } catch (e: Exception) {
                TelemetryHelper.trackBackupAction("backup", false, "Database access failed: ${e.message}")
                return@withContext BackupResult.Error("Database terkunci atau tidak dapat diakses untuk pencadangan: ${e.localizedMessage}")
            }

            val dbFile = context.getDatabasePath("financial_tracker_database")
            if (!dbFile.exists()) {
                SecureLog.e(TAG, "Database file does not exist!")
                TelemetryHelper.trackBackupAction("backup", false, "Database file does not exist")
                return@withContext BackupResult.Error("Database file belum terbentuk! Harap isi minimal satu catatan keuangan terlebih dahulu.")
            }

            // 2. Siapkan direktori staging (selalu dibersihkan dulu).
            val stagingDir = File(context.cacheDir, "backup_staging")
            if (!stagingDir.exists()) stagingDir.mkdirs()
            // A manual backup may still be uploading while an automatic job starts.
            val staleBefore = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            stagingDir.listFiles()?.filter { it.isFile && it.lastModified() < staleBefore }?.forEach { it.delete() }

            val dbSize = dbFile.length()
            val freeSpace = stagingDir.freeSpace
            // VACUUM snapshot and its ZIP coexist. Allow for uncheckpointed pages.
            val walSize = File(dbFile.path + "-wal").length()
            val requiredSpace = 2L * (dbSize + walSize) + 5L * 1024 * 1024
            if (freeSpace < requiredSpace) {
                val dbSizeMb = dbSize.toDouble() / (1024 * 1024)
                val freeSpaceMb = freeSpace.toDouble() / (1024 * 1024)
                TelemetryHelper.trackBackupAction("backup", false, "Insufficient storage space: db=${dbSizeMb}MB, free=${freeSpaceMb}MB")
                return@withContext BackupResult.Error(
                    String.format(
                        Locale.getDefault(),
                        "Penyimpanan hampir penuh! Membutuhkan %.2f MB, tetapi hanya tersedia %.2f MB.",
                        requiredSpace.toDouble() / (1024 * 1024),
                        freeSpaceMb
                    )
                )
            }

            // VACUUM INTO keeps the snapshot consistent across journal modes.
            val snapshotFile = File(stagingDir, "snapshot-${java.util.UUID.randomUUID()}.db")
            try {
                val escaped = snapshotFile.absolutePath.replace("'", "''")
                db.openHelper.writableDatabase.execSQL("VACUUM INTO '$escaped'")
            } catch (e: Exception) {
                snapshotFile.delete()
                SecureLog.e(TAG, "VACUUM INTO gagal, backup dibatalkan agar tidak kehilangan data", e)
                TelemetryHelper.trackBackupAction("backup", false, "VACUUM INTO failed: ${e.message}")
                return@withContext BackupResult.Error("Gagal menyiapkan database untuk dicadangkan: ${e.localizedMessage}")
            }
            if (!snapshotFile.exists() || snapshotFile.length() == 0L) {
                SecureLog.e(TAG, "Snapshot hasil VACUUM INTO kosong")
                return@withContext BackupResult.Error("Gagal menyiapkan database untuk dicadangkan: snapshot kosong.")
            }

            val passphraseBytes = DatabaseKeyManager.getOrCreatePassphrase(context)
            val zip = File(stagingDir, newBackupFileName())
            zipFile = zip

            try {
                ZipOutputStream(zip.outputStream()).use { zos ->
                    // A. Manifest ringkas untuk diagnostik & kompatibilitas.
                    zos.putNextEntry(ZipEntry(ENTRY_MANIFEST))
                    val dbVersion = probeDbVersion(snapshotFile, passphraseBytes)
                    check(dbVersion in 1..9) { "Snapshot cadangan tidak dapat diverifikasi." }
                    zos.write(buildManifest(context, dbVersion).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    // B. Kunci database (polos, lihat catatan desain di atas).
                    zos.putNextEntry(ZipEntry(ENTRY_KEY))
                    zos.write(android.util.Base64.encodeToString(passphraseBytes, android.util.Base64.NO_WRAP).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    // C. Snapshot database.
                    zos.putNextEntry(ZipEntry(ENTRY_DB))
                    snapshotFile.inputStream().use { input -> input.copyTo(zos) }
                    zos.closeEntry()

                    // D. Prefs polos: salinan XML apa adanya. Prefs sensitif
                    // (EXCLUDED_PREFS) dan prefs terenkripsi tidak lewat sini.
                    val sharedPrefsDir = File(
                        context.applicationContext.dataDir ?: context.filesDir.parentFile ?: context.dataDir,
                        "shared_prefs"
                    )
                    if (sharedPrefsDir.exists() && sharedPrefsDir.isDirectory) {
                        sharedPrefsDir.listFiles { _, name -> name.endsWith(".xml") }?.forEach { xmlFile ->
                            val baseName = xmlFile.name.removeSuffix(".xml")
                            if (!canTransferRawPreferences(baseName)) return@forEach
                            zos.putNextEntry(ZipEntry("$PREFIX_RAW_PREFS${xmlFile.name}"))
                            xmlFile.inputStream().use { input -> input.copyTo(zos) }
                            zos.closeEntry()
                        }
                    } else {
                        SecureLog.w(TAG, "Folder shared_prefs tidak ditemukan: ${sharedPrefsDir.absolutePath}")
                    }

                    // E. Prefs terenkripsi: nilai polos via codec (portabel lintas perangkat).
                    ENCRYPTED_PREFS.forEach { name ->
                        try {
                            val prefs = SecurePrefsHelper.getEncryptedPrefs(context, name)
                            val text = PrefsBridge.exportEncryptedPrefs(prefs)
                            zos.putNextEntry(ZipEntry("$PREFIX_JSON_PREFS$name"))
                            zos.write(text.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                        } catch (e: Exception) {
                            // Satu prefs gagal tidak boleh menggagalkan seluruh cadangan.
                            SecureLog.e(TAG, "Gagal mengekspor prefs terenkripsi '$name'", e)
                        }
                    }
                }
            } finally {
                java.util.Arrays.fill(passphraseBytes, 0.toByte())
                if (snapshotFile.exists()) snapshotFile.delete()
            }

            SecureLog.d(TAG, "Cadangan dibuat: ${zip.absolutePath} (${zip.length()} byte)")
            TelemetryHelper.trackBackupAction("backup", true)
            BackupResult.Success(zip)
        } catch (e: Exception) {
            SecureLog.e(TAG, "Error during backup: ${e.message}", e)
            zipFile?.delete()
            val errMsg = e.localizedMessage ?: e.toString()
            TelemetryHelper.trackBackupAction("backup", false, errMsg)
            TelemetryHelper.logNonFatal(e, "Backup failed")
            BackupResult.Error(errMsg)
        }
    }

    private fun buildManifest(context: Context, dbVersion: Int): String {
        val versionName = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
        return org.json.JSONObject().apply {
            put("format", FORMAT_VERSION)
            put("createdAt", System.currentTimeMillis())
            put("appVersion", versionName)
            put("dbVersion", dbVersion)
            // The device model is not required to restore an archive.
        }.toString()
    }

    /** Versi skema DB di dalam snapshot; -1 bila tidak terbaca. */
    private fun probeDbVersion(snapshotFile: File, passphraseBytes: ByteArray): Int {
        val probeKey = if (BackupCompatibility.isLegacyDatabase(snapshotFile)) ByteArray(0)
            else passphraseBytes.copyOf()
        return try {
            net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                snapshotFile.absolutePath,
                probeKey,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY,
                null,
                null
            ).use { it.version }
        } catch (e: Exception) {
            SecureLog.w(TAG, "Versi DB cadangan tidak terbaca.")
            -1
        } finally {
            probeKey.fill(0)
        }
    }

    suspend fun restoreLocalBackup(context: Context, source: Uri): RestoreResult =
        withContext(Dispatchers.IO) {
            var staged: File? = null
            try {
                check(!SyncCursors.isSyncEnabled(context)) { "Matikan sinkronisasi cloud sebelum memulihkan dari berkas." }
                val archive = File.createTempFile("restore-local-", ".zip", context.cacheDir)
                staged = archive
                val input = checkNotNull(context.contentResolver.openInputStream(source)) {
                    "Berkas cadangan tidak bisa dibaca."
                }
                input.use { writeEntryToFile(it, archive, MAX_ARCHIVE_BYTES) }
                check(!SyncCursors.isSyncEnabled(context)) { "Matikan sinkronisasi cloud sebelum memulihkan dari berkas." }
                restoreBackup(context, archive)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IllegalStateException) {
                RestoreResult(false, error.message ?: "Berkas cadangan tidak dapat dipulihkan.")
            } catch (_: Exception) {
                RestoreResult(false, "Berkas cadangan tidak dapat dibaca.")
            } finally {
                staged?.delete()
            }
        }

    /**
     * Memulihkan cadangan ZIP (format 2, atau format 1 lama).
     *
     * Urutan aman:
     *  1. ekstrak database + kunci + prefs ke cache, validasi database
     *     (kunci perangkat saat ini -> kunci dari ZIP -> mode polos);
     *  2. sesuaikan kunci salinan dengan kunci perangkat dan validasi migrasi Room;
     *  3. salin pengaman DB lama, tukar berkas, verifikasi ulang;
     *  4. tulis balik prefs (XML polos + prefs terenkripsi lewat API);
     *  5. tandai hasil restore untuk sinkronisasi, lalu mulai ulang aplikasi.
     */
    suspend fun restoreBackup(context: Context, backupFile: File): RestoreResult = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "restore_unpack")
        var restoreLockAcquired = false
        try {
            recoverPendingRestore(context)
            require(backupFile.isFile && backupFile.length() in 1..MAX_ARCHIVE_BYTES) {
                "Ukuran berkas cadangan tidak sah atau melebihi batas 520 MiB."
            }
            tempDir.deleteRecursively()
            check(tempDir.mkdirs() || tempDir.isDirectory)
            val tempDbFile = File(tempDir, "financial_tracker_database")
            var keyBase64: String? = null
            val rawPrefs = LinkedHashMap<String, ByteArray>()
            val jsonPrefs = LinkedHashMap<String, ByteArray>()
            var expandedBytes = 0L
            var entryCount = 0

            if (BackupCompatibility.isLegacyDatabase(backupFile)) {
                require(backupFile.length() <= MAX_DB_BYTES) { "Database lama terlalu besar." }
                backupFile.copyTo(tempDbFile)
            } else ZipInputStream(backupFile.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    check(++entryCount <= 256) { "Cadangan berisi terlalu banyak entri." }
                    if (entry.isDirectory) {
                        expandedBytes += skipEntry(zis, MAX_PREFS_BYTES)
                    } else {
                        val entryName = entry.name
                        val entryBytes = when {
                            entryName == ENTRY_DB -> {
                                check(!tempDbFile.exists()) { "Isi database cadangan ganda." }
                                writeEntryToFile(zis, tempDbFile, MAX_DB_BYTES)
                            }

                            entryName == ENTRY_KEY -> readEntryBytes(zis, 8 * 1024).also {
                                keyBase64 = String(it, Charsets.UTF_8).trim()
                            }.size.toLong()

                            entryName == ENTRY_MANIFEST -> try {
                                readEntryBytes(zis, 64 * 1024).size.toLong() // metadata; tidak dipakai saat pulih
                            } catch (e: Exception) {
                                throw IllegalStateException("Manifest cadangan melebihi batas ukuran.", e)
                            }

                            entryName.startsWith(PREFIX_RAW_PREFS) -> {
                                val fileName = entryName.substringAfter(PREFIX_RAW_PREFS)
                                val baseName = fileName.removeSuffix(".xml")
                                if (fileName.endsWith(".xml") && isSafeFileName(fileName) &&
                                    canTransferRawPreferences(baseName)
                                ) {
                                    readEntryBytes(zis, MAX_PREFS_BYTES).also { rawPrefs[fileName] = it }.size.toLong()
                                } else skipEntry(zis, MAX_PREFS_BYTES)
                            }

                            entryName.startsWith(PREFIX_JSON_PREFS) -> {
                                val baseName = entryName.substringAfter(PREFIX_JSON_PREFS)
                                if (baseName in ENCRYPTED_PREFS && isSafeFileName(baseName)) {
                                    readEntryBytes(zis, MAX_PREFS_BYTES).also { jsonPrefs[baseName] = it }.size.toLong()
                                } else skipEntry(zis, MAX_PREFS_BYTES)
                            }
                            else -> skipEntry(zis, MAX_PREFS_BYTES)
                        }
                        expandedBytes += entryBytes
                        check(expandedBytes <= MAX_ARCHIVE_BYTES) { "Isi cadangan melebihi batas 520 MiB." }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (!tempDbFile.exists() || tempDbFile.length() == 0L) {
                throw IllegalStateException("File database di dalam cadangan tidak ditemukan atau kosong.")
            }

            System.loadLibrary("sqlcipher")

            // Database polos (dari versi lama) dikenali dari header SQLite;
            // database SQLCipher tidak punya header itu.
            val header = ByteArray(16)
            tempDbFile.inputStream().use { it.read(header) }
            val isPlaintextDb = String(header, Charsets.US_ASCII).startsWith("SQLite format 3")

            val zipKeyBytes: ByteArray? = keyBase64?.let {
                try {
                    android.util.Base64.decode(it, android.util.Base64.DEFAULT)
                } catch (e: Exception) {
                    null
                }
            }

            val currentPassphrase = DatabaseKeyManager.getOrCreatePassphrase(context)
            // Reuse only the initial probe. Migration/rekey still require a new check.
            val candidates = if (isPlaintextDb) listOf(ByteArray(0))
                else listOfNotNull(currentPassphrase, zipKeyBytes)
            val (sourcePassphrase, candidateProbe) = candidates.firstNotNullOfOrNull { key ->
                probeDatabase(tempDbFile, key)?.let { key to it }
            } ?: throw IllegalStateException("Database di dalam cadangan tidak bisa dibuka: berkas rusak atau kunci tidak cocok.")
            check(candidateProbe.version in 1..9) {
                "Versi skema database cadangan tidak didukung (${candidateProbe.version})."
            }
            SecureLog.d(TAG, "CADANGAN: versi=${candidateProbe.version} total=${candidateProbe.total} terlihat=${candidateProbe.visible} polos=$isPlaintextDb")

            // Convert the staged copy to this device's existing key; never replace the active key.
            if (isPlaintextDb) {
                AppDatabase.migratePlaintextToEncryptedIfNeeded(context, currentPassphrase, tempDbFile)
            } else if (!sourcePassphrase.contentEquals(currentPassphrase)) {
                rekeyDatabase(tempDbFile, sourcePassphrase, currentPassphrase)
            }
            AppDatabase.verifyStagedRestore(context, tempDbFile, currentPassphrase)
            val staged = probeDatabase(tempDbFile, currentPassphrase)
            check(staged != null && staged.version == 9 && staged.total == candidateProbe.total) {
                "Database cadangan gagal diverifikasi dengan kunci perangkat ini."
            }

            val dbFile = context.getDatabasePath("financial_tracker_database")
            val dataDir = context.applicationContext.dataDir ?: context.filesDir.parentFile ?: context.dataDir
            val keyPrefsFile = File(File(dataDir, "shared_prefs"), "secure_db_prefs.xml")
            val recoveryDir = File(context.filesDir, "restore_recovery")
            AppDatabase.beginRestore()
            restoreLockAcquired = true
            RestoreFileTransaction.begin(dbFile, keyPrefsFile, recoveryDir)

            val walFile = File(dbFile.path + "-wal")
            val shmFile = File(dbFile.path + "-shm")
            val installFile = File(dbFile.path + ".restore-installing")
            check(!installFile.exists() || installFile.delete())
            tempDbFile.copyTo(installFile, overwrite = true)
            FileOutputStream(installFile, true).use { it.fd.sync() }
            val rollbackJournal = File(dbFile.path + "-journal")
            check(!rollbackJournal.exists() || rollbackJournal.delete())
            check(!walFile.exists() || walFile.delete())
            check(!shmFile.exists() || shmFile.delete())
            RestoreFileTransaction.moveAtomically(installFile, dbFile)

            val verify = probeDatabase(dbFile, currentPassphrase)
                ?: throw IllegalStateException("Database hasil pemulihan tidak dapat dibuka kembali.")

            // Prefs polos: salinan XML apa adanya.
            val sharedPrefsDir = File(dataDir, "shared_prefs")
            if (!sharedPrefsDir.exists()) sharedPrefsDir.mkdirs()
            rawPrefs.forEach { (fileName, bytes) ->
                try {
                    File(sharedPrefsDir, fileName).writeBytes(bytes)
                } catch (e: Exception) {
                    SecureLog.e(TAG, "Gagal memulihkan prefs '$fileName'", e)
                }
            }

            // Prefs terenkripsi: tulis lewat API supaya dienkripsi ulang dengan
            // Keystore perangkat ini (XML mentahnya tidak portabel).
            var prefsRestored = 0
            jsonPrefs.putIfAbsent("financial_tracker_prefs", byteArrayOf())
            jsonPrefs.forEach { (name, bytes) ->
                try {
                    val prefs = SecurePrefsHelper.getEncryptedPrefs(context, name)
                    prefsRestored += PrefsBackupCodec.import(
                        prefs, String(bytes, Charsets.UTF_8), replaceLocalCategories = name == "financial_tracker_prefs"
                    )
                } catch (e: Exception) {
                    SecureLog.e(TAG, "Gagal memulihkan prefs terenkripsi '$name'", e)
                }
            }

            // Hasil restore tidak boleh kalah dari versi lama di Firestore.
            check(RestoreSyncMarker.markPending(context)) {
                "Berkas cadangan sudah dipulihkan, tetapi penanda pemulihan gagal disimpan. Aplikasi tidak dimulai ulang otomatis."
            }

            RestoreFileTransaction.commit(recoveryDir)
            TelemetryHelper.trackBackupAction("restore", true)
            SecureLog.d(
                TAG,
                "Pemulihan selesai: versi=${verify.version} baris=${verify.total} prefs_terenkripsi=$prefsRestored"
            )

            // Process.killProcess may prevent a caller's finally block from running.
            if (backupFile.parentFile == context.cacheDir &&
                backupFile.name == "restore_download.zip") backupFile.delete()
            runCatching { tempDir.deleteRecursively() }
            restartApplication(context)
            RestoreResult(
                success = true,
                message = "Cadangan dipulihkan: ${verify.visible} transaksi aktif (versi skema ${verify.version})."
            )
        } catch (e: Exception) {
            runCatching { recoverPendingRestore(context) }
                .onFailure { rollbackError -> SecureLog.e(TAG, "Rollback pemulihan gagal; jurnal disimpan untuk pemulihan saat startup.", rollbackError) }
            SecureLog.e(TAG, "Gagal memulihkan cadangan: ${e.message}", e)
            TelemetryHelper.trackBackupAction("restore", false, e.message)
            TelemetryHelper.logNonFatal(e, "Restore failed")
            RestoreResult(false, e.localizedMessage ?: "Pemulihan gagal.")
        } finally {
            if (restoreLockAcquired) AppDatabase.endRestore()
            try {
                tempDir.deleteRecursively()
            } catch (e: Exception) {
                // abaikan: cache akan dibersihkan sistem nanti
            }
        }
    }

    // ---- Utilitas entri ZIP (semua dengan batas ukuran anti decompression bomb) ----

    private data class DbProbe(val version: Int, val total: Int, val visible: Int)

    /** Coba buka database; null kalau kunci salah atau berkas rusak. */
    private fun probeDatabase(dbFile: File, passphrase: ByteArray): DbProbe? {
        return try {
            val probe = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                passphrase,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY,
                null,
                null
            )
            try {
                probe.rawQuery("PRAGMA quick_check", null).use { cursor ->
                    check(cursor.moveToFirst() && cursor.getString(0) == "ok") { "Integritas database cadangan gagal." }
                }
                var total = -1
                var visible = -1
                probe.rawQuery("SELECT COUNT(*) FROM financial_records", null).use { c ->
                    if (c.moveToFirst()) total = c.getInt(0)
                }
                // Versions 1–3 predate the trash column.
                val visibleSql = if (probe.version < 4) "SELECT COUNT(*) FROM financial_records"
                    else "SELECT COUNT(*) FROM financial_records WHERE isDeleted = 0"
                probe.rawQuery(visibleSql, null).use { c ->
                    if (c.moveToFirst()) visible = c.getInt(0)
                }
                DbProbe(probe.version, total, visible)
            } finally {
                probe.close()
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun isSafeFileName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && !name.contains('/') && !name.contains('\\')

    internal fun recoverPendingRestore(context: Context) {
        val databaseFile = context.getDatabasePath("financial_tracker_database")
        val dataDir = context.applicationContext.dataDir ?: context.filesDir.parentFile ?: context.dataDir
        val keyPrefsFile = File(File(dataDir, "shared_prefs"), "secure_db_prefs.xml")
        RestoreFileTransaction.recover(
            databaseFile,
            keyPrefsFile,
            File(context.filesDir, "restore_recovery")
        )
    }

    private fun rekeyDatabase(databaseFile: File, sourcePassphrase: ByteArray, targetPassphrase: ByteArray) {
        val database = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            databaseFile.absolutePath,
            sourcePassphrase,
            null,
            net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE,
            null,
            null
        )
        try {
            database.changePassword(targetPassphrase)
        } finally {
            database.close()
        }
    }

    private fun writeEntryToFile(input: InputStream, target: File, maxBytes: Long): Long {
        target.parentFile?.mkdirs()
        var bytesWritten = 0L
        target.outputStream().use { output ->
            val buffer = ByteArray(8192)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                bytesWritten += read
                if (bytesWritten > maxBytes) {
                    throw IllegalStateException("Entri cadangan melebihi batas ukuran: ${target.name}")
                }
                output.write(buffer, 0, read)
            }
        }
        return bytesWritten
    }

    private fun readEntryBytes(zis: ZipInputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        var read: Int
        while (zis.read(buffer).also { read = it } != -1) {
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("Entri cadangan melebihi batas ukuran")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun skipEntry(zis: ZipInputStream, maxBytes: Long): Long {
        val buffer = ByteArray(8192)
        var total = 0L
        var read: Int
        while (zis.read(buffer).also { read = it } != -1) {
            total += read
            if (total > maxBytes) throw IllegalStateException("Entri ZIP yang tidak dikenal melebihi batas ukuran.")
        }
        return total
    }

    private fun restartApplication(context: Context) {
        val packageManager = context.packageManager
        val intent = packageManager.getLaunchIntentForPackage(context.packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(intent)
            Process.killProcess(Process.myPid())
        }
    }
}

/**
 * Jembatan tipis ke SecurePrefsHelper supaya BackupHelper tetap bisa diuji dan
 * tidak menyebarkan pemanggilan prefs terenkripsi ke mana-mana.
 */
private object PrefsBridge {
    fun exportEncryptedPrefs(prefs: android.content.SharedPreferences): String =
        PrefsBackupCodec.export(prefs)
}
