package com.example.util

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object GoogleDriveHelper {
    private const val TAG = "GoogleDriveHelper"
    private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"

    /**
     * Nama berkas cadangan lama (satu nama tetap, isi saling menimpa).
     * Hanya dipertahankan supaya cadangan lama tetap muncul di daftar.
     * Cadangan baru memakai nama bertanggal `Catbit_backup_<stamp>.zip`
     * sehingga tiap unggahan menyimpan versi tersendiri (riwayat 5 terbaru).
     */
    private const val LEGACY_BACKUP_FILE_NAME = "Cadangan_Data_NanoMoney.db"

    /** Nama folder tujuan di Drive. */
    const val BACKUP_FOLDER_NAME = "Backup Catbit"
    private const val OLD_FOLDER_NAME = "Backup Nano Money"

    data class DriveBackupFile(
        val id: String,
        val name: String,
        val createdTime: String?,
        val sizeBytes: Long
    )

    sealed interface DriveResult<out T> {
        data class Success<out T>(val data: T) : DriveResult<T>
        data class Error(val message: String, val recoverableIntent: android.content.Intent? = null) : DriveResult<Nothing>
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getGoogleSignInClient(context: Context, accountName: String? = null): GoogleSignInClient =
        GoogleSignIn.getClient(context, signInOptions(context, accountName))

    fun getDriveSignInClient(context: Context, accountName: String): GoogleSignInClient =
        GoogleSignIn.getClient(context, signInOptions(context, accountName, requestDrive = true))

    internal fun signInOptions(
        context: Context,
        accountName: String? = null,
        requestDrive: Boolean = false
    ): GoogleSignInOptions {
        // Each Google Services variant must supply its own web client. A missing
        // resource should fail the build rather than sending login to another project.
        val webClientId = context.getString(com.example.R.string.default_web_client_id)
        return GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .apply {
                accountName?.let { setAccountName(it) }
                if (requestDrive) requestScopes(Scope(DRIVE_SCOPE))
            }
            .build()
    }

    fun getConnectedDriveAccount(context: Context): GoogleSignInAccount? {
        val googleUid = FirebaseSyncHelper.authIfConfigured(context)?.currentUser?.providerData
            ?.firstOrNull { it.providerId == "google.com" }?.uid ?: return null
        return GoogleSignIn.getLastSignedInAccount(context)?.takeIf {
            it.id == googleUid && GoogleSignIn.hasPermissions(it, Scope(DRIVE_SCOPE))
        }
    }

    /**
     * Revoke tokens and sign the user out.
     */
    fun signOut(context: Context, onComplete: () -> Unit) {
        val client = getGoogleSignInClient(context)
        client.signOut().addOnCompleteListener {
            client.revokeAccess().addOnCompleteListener {
                onComplete()
            }
        }
    }

    private class UnauthorizedException(message: String) : Exception(message)

    /**
     * Securely fetches the OAuth2 access token for Google Drive calls.
     * Can trigger UserRecoverableAuthException which needs an activity intent.
     */
    suspend fun fetchAccessToken(context: Context, forceRefresh: Boolean = false, expectedId: String? = null): DriveResult<String> = withContext(Dispatchers.IO) {
        val account = getConnectedDriveAccount(context) ?: return@withContext DriveResult.Error("Hubungkan Google Drive terlebih dahulu.")
        if (expectedId != null && account.id != expectedId) return@withContext DriveResult.Error("Akun Drive berubah.")
        try {
            // GoogleAuthUtil.getToken requires a raw android.accounts.Account.
            // On newer Android/Play Services versions, account.account can be null as a privacy measure,
            // but account.email is available because we requested 'requestEmail()'.
            val sysAccount = account.account ?: if (!account.email.isNullOrEmpty()) {
                android.accounts.Account(account.email!!, "com.google")
            } else {
                null
            } ?: return@withContext DriveResult.Error("Akun Google tidak valid atau email tidak terakses.")
            
            val scopeString = "oauth2:$DRIVE_SCOPE"
            
            if (forceRefresh) {
                try {
                    val existingToken = GoogleAuthUtil.getToken(context, sysAccount, scopeString)
                    GoogleAuthUtil.clearToken(context, existingToken)
                    SecureLog.d(TAG, "Token lama berhasil di-invalidasi karena forceRefresh=true")
                } catch (e: Exception) {
                    SecureLog.w(TAG, "Penyegaran token Drive belum berhasil.")
                }
            }
            
            val token = GoogleAuthUtil.getToken(context, sysAccount, scopeString)
            DriveResult.Success(token)
        } catch (recoverable: UserRecoverableAuthException) {
            SecureLog.w(TAG, "Izin tambahan diperlukan oleh sistem Google: ${recoverable.message}")
            DriveResult.Error("Izin otorisasi tambahan diperlukan.", recoverable.intent)
        } catch (e: Exception) {
            SecureLog.e(TAG, "Gagal mendapatkan token OAuth2: ${e.message}", e)
            DriveResult.Error("Gagal otentikasi Google: ${e.localizedMessage ?: "Kesalahan tidak diketahui."}")
        }
    }

    /**
     * Helper to retrieve or create the dedicated "Backup Nano Money" folder in the user's Google Drive.
     */
    private fun getOrCreateFolderId(token: String, create: Boolean = true): String? {
        try {
            val query = "mimeType = 'application/vnd.google-apps.folder' and (name = '$BACKUP_FOLDER_NAME' or name = '$OLD_FOLDER_NAME') and trashed = false"
            val searchUrl = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(query, "UTF-8")}&fields=files(id)"
            val request = Request.Builder()
                .url(searchUrl)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    throw UnauthorizedException("Token expired")
                }
                if (response.isSuccessful) {
                    val responseBody = response.body?.string() ?: "{}"
                    val json = JSONObject(responseBody)
                    val filesArr = json.optJSONArray("files")
                    if (filesArr != null && filesArr.length() > 0) {
                        return filesArr.getJSONObject(0).getString("id")
                    }
                } else {
                    SecureLog.w(TAG, "Gagal mencari folder cadangan: HTTP ${response.code}")
                }
            }

            if (!create) return null
            // Folder does not exist, let's create it
            val folderMetadata = JSONObject().apply {
                put("name", BACKUP_FOLDER_NAME)
                put("mimeType", "application/vnd.google-apps.folder")
            }.toString()

            val createRequest = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json; charset=UTF-8")
                .post(folderMetadata.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(createRequest).execute().use { createResponse ->
                if (createResponse.code == 401) {
                    throw UnauthorizedException("Token expired")
                }
                if (createResponse.isSuccessful) {
                    val responseBody = createResponse.body?.string() ?: ""
                    val jsonResponse = JSONObject(responseBody)
                    val newFolderId = jsonResponse.optString("id")
                    if (!newFolderId.isNullOrEmpty()) {
                        SecureLog.i(TAG, "Berhasil membuat folder baru di Google Drive: $newFolderId")
                        return newFolderId
                    }
                } else {
                    SecureLog.e(TAG, "Gagal membuat folder di Google Drive: HTTP ${createResponse.code}")
                }
            }
        } catch (unauthorized: UnauthorizedException) {
            throw unauthorized
        } catch (e: Exception) {
            SecureLog.e(TAG, "Kesalahan saat melacak atau membuat folder di Google Drive", e)
        }
        return null
    }

    /**
     * Checks if a file with the given name already exists in the specifies folder.
     */
    private fun findExistingFileId(token: String, name: String, folderId: String?): String? {
        try {
            val query = if (folderId != null) {
                "name = '$name' and '$folderId' in parents and trashed = false"
            } else {
                "name = '$name' and trashed = false"
            }
            val searchUrl = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(query, "UTF-8")}&fields=files(id)"
            val request = Request.Builder()
                .url(searchUrl)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    throw UnauthorizedException("Token expired")
                }
                if (response.isSuccessful) {
                    val responseBody = response.body?.string() ?: "{}"
                    val json = JSONObject(responseBody)
                    val filesArr = json.optJSONArray("files")
                    if (filesArr != null && filesArr.length() > 0) {
                        return filesArr.getJSONObject(0).getString("id")
                    }
                }
            }
        } catch (unauthorized: UnauthorizedException) {
            throw unauthorized
        } catch (e: Exception) {
            SecureLog.e(TAG, "Kesalahan saat melacak berkas duplikat di Google Drive", e)
        }
        return null
    }

    /**
     * @param driveFileName Nama berkas di Drive. Dipisah dari [sourceFile] karena
     *   nama lokal bertanggal sementara nama di cloud sengaja dibuat tetap.
     */
    private fun uploadBackupToDriveInternal(
        token: String,
        sourceFile: File,
        driveFileName: String,
        folderId: String?,
        permitted: () -> Boolean
    ): DriveResult<String> {
        // Check if file already exists with same name to overwrite it
        val existingFileId = findExistingFileId(token, driveFileName, folderId)
        val fileIdToUpload: String

        if (!existingFileId.isNullOrEmpty()) {
            SecureLog.i(TAG, "Ditemukan berkas cadangan dengan nama yang sama: $existingFileId. Menggunakan mode timpa (overwrite).")
            fileIdToUpload = existingFileId
        } else {
            // Step 1: Create the file metadata in Google Drive inside the directory
            val metadataJson = JSONObject().apply {
                put("name", driveFileName)
                put("mimeType", "application/zip")
                if (!folderId.isNullOrEmpty()) {
                    put("parents", JSONArray().apply { put(folderId) })
                }
            }.toString()

            val metadataRequest = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json; charset=UTF-8")
                .post(metadataJson.toRequestBody("application/json".toMediaType()))
                .build()

            check(permitted())
            httpClient.newCall(metadataRequest).execute().use { metadataResponse ->
                if (metadataResponse.code == 401) {
                    throw UnauthorizedException("Token expired")
                }
                if (!metadataResponse.isSuccessful) {
                    val errorBody = metadataResponse.body?.string() ?: ""
                    SecureLog.e(TAG, "Gagal membuat metadata di Drive: Code=${metadataResponse.code}")
                    val detailedMsg = extractErrorMessage(metadataResponse.code, errorBody)
                    return DriveResult.Error("Gagal membuat metadata berkas Google Drive: $detailedMsg")
                }

                val responseBody = metadataResponse.body?.string() ?: ""
                val jsonResponse = JSONObject(responseBody)
                val createdId = jsonResponse.optString("id")
                if (createdId.isNullOrEmpty()) {
                    return DriveResult.Error("Gagal menarik ID berkas dari respons Google Drive.")
                }
                fileIdToUpload = createdId
            }
        }

        // Step 2: Upload the raw SQLite binary data as the file's content (media) via PATCH (overwrites)
        val mediaRequest = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files/$fileIdToUpload?uploadType=media")
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/octet-stream")
            .patch(sourceFile.asRequestBody("application/octet-stream".toMediaType()))
            .build()

        check(permitted())
        httpClient.newCall(mediaRequest).execute().use { mediaResponse ->
            if (mediaResponse.code == 401) {
                throw UnauthorizedException("Token expired")
            }
            if (!mediaResponse.isSuccessful) {
                val errorBody = mediaResponse.body?.string() ?: ""
                SecureLog.e(TAG, "Gagal mengunggah konten berkas ke Drive: Code=${mediaResponse.code}")
                // Clean up the empty metadata file ONLY if it was brand-newly created
                if (existingFileId.isNullOrEmpty()) {
                    tryDeleteDriveFile(token, fileIdToUpload)
                }
                val detailedMsg = extractErrorMessage(mediaResponse.code, errorBody)
                return DriveResult.Error("Gagal mentransfer data berkas cadangan ke Google Drive: $detailedMsg")
            }
        }

        SecureLog.d(TAG, "Berkas berhasil diunggah/diperbarui ke Google Drive: $fileIdToUpload")

        // Jaga riwayat: sisakan 5 cadangan terbaru saja.
        // H11: berkas yang baru saja diunggah tidak boleh ikut terhapus —
        // berkas yang ditimpa (mode overwrite) mempertahankan createdTime lama,
        // sehingga bisa tampak paling tua di daftar.
        if (!driveFileName.startsWith("NanoMoney_backup_safety_") && !driveFileName.startsWith("Catbit_backup_safety_")) {
            if (permitted()) tryCleanOldDriveBackups(token, fileIdToUpload)
        }

        return DriveResult.Success(fileIdToUpload)
    }

    private fun tryCleanOldDriveBackups(token: String, protectedFileId: String?) {
        try {
            val driveFiles = listBackupsFromDriveInternal(token)
            val eligible = BackupCompatibility.rotationCandidates(
                driveFiles.map { it.id to it.name }, protectedFileId
            )
            for (id in eligible) deleteBackupFromDriveInternal(token, id)
        } catch (e: Exception) {
            SecureLog.e(TAG, "Gagal membersihkan cadangan Drive lama.")
        }
    }

    /**
     * Unggah ZIP cadangan ke Google Drive.
     *
     * @param driveFileName nama berkas di Drive; default = nama berkas lokal
     *   (bertanggal) supaya setiap unggahan menjadi versi tersendiri.
     */
    suspend fun uploadBackupToDrive(
        context: Context,
        backupFile: File,
        driveFileName: String = backupFile.name,
        automaticOwner: String? = null
    ): DriveResult<String> = withContext(Dispatchers.IO) {
        val owner = automaticOwner ?: getConnectedDriveAccount(context)?.id
            ?: return@withContext DriveResult.Error("Hubungkan Google Drive terlebih dahulu.")
        val phrase = DriveBackupEncryption.recoveryPhrase(context)
            ?: return@withContext DriveResult.Error("Atur frasa pemulihan di menu Cadangan Google Drive.")
        val encrypted = File.createTempFile("drive-encrypted-", ".nmbackup", context.cacheDir)
        try {
            DriveBackupEncryption.encrypt(backupFile, encrypted, phrase)
            uploadArchiveToDrive(context, encrypted, "$driveFileName.nmbackup", owner) {
                if (automaticOwner == null) getConnectedDriveAccount(context)?.id == owner
                else AutoBackupConsent.permits(context, owner)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            DriveResult.Error("Cadangan tidak dapat dienkripsi atau diunggah.")
        } finally {
            encrypted.delete()
        }
    }

    private suspend fun uploadArchiveToDrive(
        context: Context,
        backupFile: File,
        driveFileName: String,
        owner: String,
        permitted: () -> Boolean
    ): DriveResult<String> = withContext(Dispatchers.IO) {
        if (!backupFile.exists()) {
            return@withContext DriveResult.Error("Berkas cadangan tidak ditemukan lokal.")
        }

        check(permitted())
        var tokenResult = fetchAccessToken(context, expectedId = owner)
        if (tokenResult is DriveResult.Error) {
            return@withContext tokenResult
        }
        var token = (tokenResult as DriveResult.Success).data

        try {
            check(permitted())
            val folderId = getOrCreateFolderId(token)
            uploadBackupToDriveInternal(token, backupFile, driveFileName, folderId, permitted)
        } catch (unauthorized: UnauthorizedException) {
            SecureLog.w(TAG, "Koneksi Google Drive unauthorized (token expired). Mencoba menyegarkan token...")
            check(permitted())
            tokenResult = fetchAccessToken(context, forceRefresh = true, expectedId = owner)
            if (tokenResult is DriveResult.Error) {
                return@withContext tokenResult
            }
            token = (tokenResult as DriveResult.Success).data
            try {
                check(permitted())
                val folderId = getOrCreateFolderId(token)
                uploadBackupToDriveInternal(token, backupFile, driveFileName, folderId, permitted)
            } catch (e: Exception) {
                SecureLog.e(TAG, "Gagal mengunggah cadangan setelah penyeleksian ulang token: ${e.message}", e)
                DriveResult.Error("Gagal mengunggah berkas ke Google Drive: ${e.localizedMessage ?: "Kesalahan tidak diketahui."}")
            }
        } catch (e: Exception) {
            SecureLog.e(TAG, "Kesalahan saat mengunggah cadangan ke Google Drive: ${e.message}", e)
            DriveResult.Error("Gagal mengunggah berkas: ${e.localizedMessage ?: "Kesalahan Jaringan."}")
        }
    }

    /**
     * Lists database backup files (.db) that were uploaded from our app on Google Drive.
     */
    private fun listBackupsFromDriveInternal(token: String): List<DriveBackupFile> {
        val folderId = getOrCreateFolderId(token, create = false)
        
        // Drive 'name contains' matches prefixes only. Filter extensions on-device.
        val nameFilter = "name = '$LEGACY_BACKUP_FILE_NAME' or name contains 'NanoMoney_backup_' or name contains 'Catbit_backup_' or " +
            "name contains 'DataNanoMoney_' or name contains 'backup_'"
        val folderFilter = if (folderId.isNullOrEmpty()) "" else " and '$folderId' in parents"
        val query = "($nameFilter)$folderFilter and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
            "&fields=nextPageToken,files(id,name,createdTime,size)&orderBy=createdTime%20desc&pageSize=100"
        val list = mutableListOf<DriveBackupFile>()
        var page = ""
        val seen = mutableSetOf<String>()
        do {
            check(seen.add(page) && seen.size <= 100) { "Daftar cadangan belum dapat dibaca lengkap." }
            val next = if (page.isBlank()) "" else "&pageToken=${java.net.URLEncoder.encode(page, "UTF-8")}"
            val request = Request.Builder().url(url + next).header("Authorization", "Bearer $token").get().build()
            val json = httpClient.newCall(request).execute().use { response ->
                if (response.code == 401) throw UnauthorizedException("Token expired")
                check(response.isSuccessful) { "Gagal membaca daftar cadangan (HTTP ${response.code})." }
                JSONObject(response.body?.string() ?: "{}")
            }
            val files = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val item = files.getJSONObject(i)
                val name = item.getString("name")
                val size = item.optLong("size", 0L)
                if (!BackupCompatibility.listable(name, size)) continue
                list.add(DriveBackupFile(item.getString("id"), name, item.optString("createdTime", null), size))
            }
            page = json.optString("nextPageToken", "")
        } while (page.isNotBlank())
        return list.distinctBy { it.id }
    }

    suspend fun listBackupsFromDrive(context: Context): DriveResult<List<DriveBackupFile>> = withContext(Dispatchers.IO) {
        var tokenResult = fetchAccessToken(context)
        if (tokenResult is DriveResult.Error) {
            return@withContext tokenResult
        }
        var token = (tokenResult as DriveResult.Success).data

        try {
            DriveResult.Success(listBackupsFromDriveInternal(token))
        } catch (unauthorized: UnauthorizedException) {
            SecureLog.w(TAG, "Daftar Google Drive unauthorized (token expired). Menyegarkan token...")
            tokenResult = fetchAccessToken(context, forceRefresh = true)
            if (tokenResult is DriveResult.Error) {
                return@withContext tokenResult
            }
            token = (tokenResult as DriveResult.Success).data
            try {
                DriveResult.Success(listBackupsFromDriveInternal(token))
            } catch (e: Exception) {
                SecureLog.e(TAG, "Gagal memuat daftar dari Drive setelah penyegaran token: ${e.message}", e)
                DriveResult.Error("Gagal memuat daftar Google Drive: ${e.localizedMessage ?: "Sesi terganggu."}")
            }
        } catch (e: Exception) {
            SecureLog.e(TAG, "Kesalahan saat mencantumkan berkas Google Drive: ${e.message}", e)
            DriveResult.Error("Gagal memuat daftar Google Drive: ${e.localizedMessage ?: "Kesalahan Jaringan."}")
        }
    }

    /**
     * Download a backup from Google Drive and save it locally on the device (usually inside the downloads or backups folder).
     */
    private fun downloadBackupFromDriveInternal(token: String, fileId: String, targetFile: File) {
        // Ensure target parent directory exists
        targetFile.parentFile?.let {
            if (!it.exists()) it.mkdirs()
        }

        // Remove existing target file if any
        if (targetFile.exists()) {
            targetFile.delete()
        }

        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == 401) throw UnauthorizedException("Token expired")
            if (!response.isSuccessful) throw IllegalStateException("Google Drive HTTP ${response.code}")
            val body = requireNotNull(response.body) { "Isi berkas kosong." }
            val maximum = 522L * 1024 * 1024
            require(body.contentLength() <= maximum) { "Cadangan melebihi batas ukuran." }
            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(8192)
                    var size = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        size += count
                        require(size <= maximum) { "Cadangan melebihi batas ukuran." }
                        output.write(buffer, 0, count)
                    }
                }
            }
        }

        SecureLog.d(TAG, "Berkas dari Google Drive berhasil disimpan lokal: ${targetFile.absolutePath}")
    }

    suspend fun downloadBackupFromDrive(context: Context, fileId: String, targetFile: File): DriveResult<File> =
        withContext(Dispatchers.IO) {
            val downloaded = File.createTempFile("drive-download-", ".backup", context.cacheDir)
            try {
                when (val result = downloadArchiveFromDrive(context, fileId, downloaded)) {
                    is DriveResult.Error -> result
                    is DriveResult.Success -> {
                        if (DriveBackupEncryption.isEncrypted(downloaded)) {
                            val phrase = DriveBackupEncryption.recoveryPhrase(context)
                                ?: return@withContext DriveResult.Error("Masukkan frasa pemulihan cadangan sebelum memulihkan.")
                            DriveBackupEncryption.decrypt(downloaded, targetFile, phrase)
                        } else {
                            downloaded.copyTo(targetFile, overwrite = true)
                        }
                        DriveResult.Success(targetFile)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                targetFile.delete()
                throw e
            } catch (_: Exception) {
                targetFile.delete()
                DriveResult.Error("Cadangan tidak bisa dibuka. Periksa frasa pemulihan dan file cadangan.")
            } finally {
                downloaded.delete()
            }
        }

    private suspend fun downloadArchiveFromDrive(context: Context, fileId: String, targetFile: File): DriveResult<File> = withContext(Dispatchers.IO) {
        var tokenResult = fetchAccessToken(context)
        if (tokenResult is DriveResult.Error) {
            return@withContext tokenResult
        }
        var token = (tokenResult as DriveResult.Success).data

        try {
            downloadBackupFromDriveInternal(token, fileId, targetFile)
            DriveResult.Success(targetFile)
        } catch (unauthorized: UnauthorizedException) {
            SecureLog.w(TAG, "Unduhan Google Drive unauthorized (token expired). Menyegarkan token...")
            tokenResult = fetchAccessToken(context, forceRefresh = true)
            if (tokenResult is DriveResult.Error) {
                return@withContext tokenResult
            }
            token = (tokenResult as DriveResult.Success).data
            try {
                downloadBackupFromDriveInternal(token, fileId, targetFile)
                DriveResult.Success(targetFile)
            } catch (e: Exception) {
                SecureLog.e(TAG, "Gagal mengunduh berkas setelah penyegaran token: ${e.message}", e)
                DriveResult.Error("Gagal mengunduh berkas Google Drive: ${e.localizedMessage ?: "Sesi terganggu."}")
            }
        } catch (e: Exception) {
            SecureLog.e(TAG, "Kesalahan saat mengunduh berkas dari Google Drive: ${e.message}", e)
            DriveResult.Error("Gagal mengunduh berkas: ${e.localizedMessage ?: "Kesalahan Jaringan."}")
        }
    }

    /**
     * Deletes a remote backup file from Google Drive.
     */
    private fun deleteBackupFromDriveInternal(token: String, fileId: String) {
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId")
            .header("Authorization", "Bearer $token")
            .delete()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == 401) {
                throw UnauthorizedException("Token expired")
            }
            if (!response.isSuccessful) {
                val errorBody = response.body?.string() ?: ""
                SecureLog.e(TAG, "Gagal menghapus berkas di Drive: Code=${response.code}")
                val detailedMsg = extractErrorMessage(response.code, errorBody)
                throw Exception("Gagal menghapus berkas di Google Drive: $detailedMsg")
            }
        }

        SecureLog.d(TAG, "Berkas di Google Drive berhasil dihapus: $fileId")
    }

    suspend fun deleteBackupFromDrive(context: Context, fileId: String): DriveResult<Boolean> = withContext(Dispatchers.IO) {
        var tokenResult = fetchAccessToken(context)
        if (tokenResult is DriveResult.Error) {
            return@withContext tokenResult
        }
        var token = (tokenResult as DriveResult.Success).data

        try {
            deleteBackupFromDriveInternal(token, fileId)
            DriveResult.Success(true)
        } catch (unauthorized: UnauthorizedException) {
            SecureLog.w(TAG, "Penghapusan Google Drive unauthorized (token expired). Menyegarkan token...")
            tokenResult = fetchAccessToken(context, forceRefresh = true)
            if (tokenResult is DriveResult.Error) {
                return@withContext tokenResult
            }
            token = (tokenResult as DriveResult.Success).data
            try {
                deleteBackupFromDriveInternal(token, fileId)
                DriveResult.Success(true)
            } catch (e: Exception) {
                SecureLog.e(TAG, "Gagal menghapus berkas setelah penyegaran token: ${e.message}", e)
                DriveResult.Error("Gagal menghapus berkas di Google Drive: ${e.localizedMessage ?: "Sesi terganggu."}")
            }
        } catch (e: Exception) {
            SecureLog.e(TAG, "Kesalahan saat menghapus berkas Google Drive: ${e.message}", e)
            DriveResult.Error("Gagal menghapus berkas: ${e.localizedMessage ?: "Kesalahan Jaringan."}")
        }
    }

    /**
     * Helper to silently delete a file on Drive if media upload fails.
     */
    private fun tryDeleteDriveFile(token: String, fileId: String) {
        try {
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            httpClient.newCall(request).execute().close()
        } catch (e: Exception) {
            SecureLog.w(TAG, "Gagal membersinkan metadata yang terlanjur terbuat: ${e.message}")
        }
    }

    /**
     * Extracts more specific, user-actionable error messages from Google REST JSON replies (e.g. API disabled instructions).
     */
    private fun extractErrorMessage(code: Int, errorBody: String): String {
        if (errorBody.isEmpty()) return "HTTP $code"
        return try {
            val json = JSONObject(errorBody)
            val errorObj = json.optJSONObject("error")
            if (errorObj != null) {
                errorObj.optString("message", "HTTP $code")
            } else {
                json.optString("message", "HTTP $code")
            }
        } catch (e: Exception) {
            if (errorBody.length > 200) errorBody.take(200) + "..." else errorBody
        }
    }
}
