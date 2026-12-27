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
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import com.example.data.sync.SyncCursors
import com.example.data.AppDatabase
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
    private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

    private const val API = "https://www.googleapis.com/drive/v3/files"
    internal suspend fun cleanInterruptedFiles(context: Context) = operations.withLock {
        context.cacheDir.listFiles()?.filter {
            it.isFile && it.name.startsWith("catbit-drive-") && it.name.endsWith(".book")
        }?.forEach { it.delete() }
        File(context.cacheDir, "receipts").listFiles()?.filter {
            it.isFile && it.name.startsWith("scan-") && it.lastModified() < System.currentTimeMillis() - 86400000L
        }?.forEach { it.delete() }
    }

    private val operations = kotlinx.coroutines.sync.Mutex()
    private val generation = java.util.concurrent.atomic.AtomicLong()

    data class DriveBackupFile(
        val id: String,
        val name: String,
        val createdTime: String?,
        val sizeBytes: Long, val owner: String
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
        val user = FirebaseSyncHelper.authIfConfigured(context)?.currentUser ?: return null
        if (!SyncCursors.isAccountAllowed(context, user.uid)) return null
        val googleUid = user.providerData
            ?.firstOrNull { it.providerId == "google.com" }?.uid ?: return null
        return GoogleSignIn.getLastSignedInAccount(context)?.takeIf {
            it.id == googleUid && GoogleSignIn.hasPermissions(it, Scope(DRIVE_SCOPE))
        }
    }

    /**
     * Revoke tokens and sign the user out.
     */
    fun signOut(context: Context, onComplete: () -> Unit) {
        invalidate(context)
        val client = getGoogleSignInClient(context)
        client.signOut().addOnCompleteListener {
            client.revokeAccess().addOnCompleteListener {
                onComplete()
            }
        }
    }

    internal class UnauthorizedException(message: String) : Exception(message)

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
            DriveResult.Error("Hubungkan ulang Google Drive dan periksa koneksi.")
        }
    }

    internal fun invalidate(context: Context) {
        generation.incrementAndGet()
        httpClient.dispatcher.cancelAll()
        BackupScheduler.schedulePeriodicBackup(context, false, "daily")
    }

    internal suspend fun <T> retryAuthorized(valid: () -> Boolean, run: suspend (Boolean) -> T): T {
        for (retry in listOf(false, true)) {
            check(valid())
            try {
                val value = run(retry)
                check(valid())
                return value
            } catch (e: UnauthorizedException) {
                if (retry) throw e
            }
        }
        error("Drive")
    }

    private class Grant(val error: DriveResult.Error) : Exception()
    internal class Session(
        private val context: Context,
        val owner: String,
        private val authorized: () -> Boolean,
        private val grant: suspend (Boolean) -> DriveResult<String>,
        private val execute: (Request) -> okhttp3.Response
    ) {
        fun valid() = authorized()
        private var token: String? = null
        suspend fun <T> call(request: Request.Builder, read: (okhttp3.Response) -> T): T =
            retryAuthorized(::valid) { refresh ->
                if (token == null || refresh) {
                    token = when (val result = grant(refresh)) {
                        is DriveResult.Error -> throw Grant(result)
                        is DriveResult.Success -> result.data
                    }
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                check(valid())
                execute(request.header("Authorization", "Bearer $token").build()).use {
                    if (it.code == 401) throw UnauthorizedException("Drive")
                    check(it.isSuccessful)
                    read(it)
                }
            }

        suspend fun list(): List<DriveBackupFile> {
            val files = mutableListOf<DriveBackupFile>()
            val seen = hashSetOf<String>()
            var page = ""
            do {
                val url = API.toHttpUrl().newBuilder()
                    .addQueryParameter("spaces", "appDataFolder")
                    .addQueryParameter("orderBy", "createdTime desc")
                    .addQueryParameter("pageSize", "100")
                    .addQueryParameter("fields", "nextPageToken,incompleteSearch,files(id,name,createdTime,size)")
                    .apply { if (page.isNotEmpty()) addQueryParameter("pageToken", page) }.build()
                val result = call(Request.Builder().url(url)) { JSONObject(it.body!!.string()) }
                check(!result.optBoolean("incompleteSearch"))
                val rows = result.getJSONArray("files")
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val name = row.getString("name")
                    val bytes = row.optLong("size")
                    if (BackupCompatibility.listable(name, bytes)) files.add(DriveBackupFile(
                        row.getString("id"), name, row.optString("createdTime"), bytes, owner))
                }
                page = result.optString("nextPageToken")
                check(seen.add(page))
            } while (page.isNotEmpty())
            return files.distinctBy { it.id }
        }

        suspend fun download(id: String, file: File) {
            require(id.matches(Regex("[a-zA-Z0-9_-]+")))
            call(Request.Builder().url("$API/$id?alt=media")) { response ->
                response.body!!.byteStream().use { source ->
                    file.outputStream().buffered().use { out ->
                        val buffer = ByteArray(65536)
                        var size = 0L
                        while (true) {
                            val n = source.read(buffer)
                            if (n < 0) break
                            size += n
                            require(size <= AccountArchive.MAX_BYTES)
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }
            AccountArchive.verify(file)
        }

        suspend fun delete(id: String) {
            require(id.matches(Regex("[a-zA-Z0-9_-]+")))
            call(Request.Builder().url("$API/$id").delete()) { Unit }
        }

        suspend fun save(safety: Boolean): ByteArray {
            val file = File.createTempFile("catbit-drive-", ".book", context.cacheDir)
            try {
                val db = AppDatabase.getDatabase(context)
                val store = SecurePrefsHelper.getEncryptedPrefs(context, "financial_tracker_prefs")
                val before = AccountArchive.snapshot(db, store, file)
                check(AccountArchive.verify(file).contentEquals(before))
                val kind = if (safety) "safety" else "book"
                val name = "Catbit_1_${kind}_${java.util.UUID.randomUUID()}.book"
                val metadata = JSONObject().put("name", name).put("parents", JSONArray().put("appDataFolder"))
                val body = okhttp3.MultipartBody.Builder().setType("multipart/related".toMediaType())
                    .addPart(metadata.toString().toRequestBody("application/json".toMediaType()))
                    .addPart(file.asRequestBody("application/octet-stream".toMediaType())).build()
                val id = call(Request.Builder().url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id").post(body)) {
                    JSONObject(it.body!!.string()).getString("id")
                }
                download(id, file)
                check(AccountArchive.verify(file).contentEquals(before))
                if (!safety) {
                    try {
                        BackupCompatibility.rotationCandidates(list().map { it.id to it.name }, id).forEach { delete(it) }
                    } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (_: Exception) { SecureLog.w(TAG, "Rotasi cadangan ditunda.") }
                }
                return before
            } finally { file.delete() }
        }
    }

    private suspend fun <T> operate(context: Context, owner: String?, automatic: Boolean = false,
        action: suspend Session.() -> T): DriveResult<T> {
        if (owner.isNullOrBlank()) return DriveResult.Error("Hubungkan ulang Google Drive.")
        val epoch = generation.get()
        val session = Session(context, owner,
            authorized = {
                generation.get() == epoch && getConnectedDriveAccount(context)?.id == owner &&
                    (!automatic || AutoBackupConsent.permits(context, owner))
            },
            grant = { refresh -> fetchAccessToken(context, refresh, owner) },
            execute = { request -> httpClient.newCall(request).execute() })
        return withContext(Dispatchers.IO) {
            operations.withLock {
                try {
                    check(session.valid())
                    val result = session.action()
                    check(session.valid())
                    DriveResult.Success(result)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Grant) { e.error }
                catch (_: UnauthorizedException) { DriveResult.Error("Hubungkan ulang Google Drive.") }
                catch (_: Exception) { DriveResult.Error("Proses terhenti. Periksa akun, koneksi, ruang Drive dan kondisi cadangan.") }
            }
        }
    }

    suspend fun listBackupsFromDrive(context: Context) =
        operate(context, getConnectedDriveAccount(context)?.id) { list() }

    suspend fun backup(context: Context, owner: String?, automatic: Boolean = false) =
        operate(context, owner, automatic) { save(false); Unit }

    suspend fun deleteBackupFromDrive(context: Context, file: DriveBackupFile) = operate(context, file.owner) {
        check(file in list())
        delete(file.id)
    }

    suspend fun restore(context: Context, file: DriveBackupFile): BackupHelper.RestoreResult {
        if (SyncCursors.isSyncEnabled(context)) return BackupHelper.RestoreResult(false, "Matikan sinkronisasi sebelum memulihkan buku.")
        val result = operate(context, file.owner) {
            check(file in list())
            val target = File.createTempFile("catbit-drive-", ".book", context.cacheDir)
            try {
                download(file.id, target)
                val db = AppDatabase.getDatabase(context)
                val store = SecurePrefsHelper.getEncryptedPrefs(context, "financial_tracker_prefs")
                var before = byteArrayOf()
                BackupCompatibility.withSafetyCopy(
                    upload = { before = save(true); true },
                    restore = {
                        com.example.data.sync.SyncManager.withBookRestore {
                            AccountArchive.replace(db, store, target, before) { valid() && !SyncCursors.isSyncEnabled(context) }
                            AccountArchive.finish(context, db.openHelper.writableDatabase)
                        }
                        BackupHelper.RestoreResult(true, "Buku berhasil dipulihkan.")
                    })
            } finally { target.delete() }
        }
        return when (result) {
            is DriveResult.Error -> BackupHelper.RestoreResult(false, result.message)
            is DriveResult.Success -> result.data
        }
    }
}
