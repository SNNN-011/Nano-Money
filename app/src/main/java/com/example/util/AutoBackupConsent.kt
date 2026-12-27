package com.example.util

import android.content.Context
import android.content.SharedPreferences

/** The Drive provider ID must match Firebase's linked Google identity. Never export this grant. */
internal object AutoBackupConsent {
    private const val ENABLED = "auto_backup_enabled"
    private const val OWNER = "auto_backup_google_id"

    @Synchronized
    fun set(prefs: SharedPreferences, id: String?) {
        val owner = id?.takeIf { it.isNotBlank() }
        val edit = prefs.edit().putBoolean(ENABLED, owner != null)
        if (owner == null) edit.remove(OWNER) else edit.putString(OWNER, owner)
        edit.commit()
    }

    @Synchronized
    fun active(prefs: SharedPreferences, id: String?): String? {
        if (!prefs.getBoolean(ENABLED, false)) return null
        if (!id.isNullOrBlank() && prefs.getString(OWNER, null) == id) return id
        set(prefs, null)
        return null
    }

    fun owner(context: Context, prefs: SharedPreferences): String? =
        active(prefs, GoogleDriveHelper.getConnectedDriveAccount(context)?.id)

    fun permits(context: Context, expected: String): Boolean =
        owner(context, SecurePrefsHelper.getEncryptedPrefs(context, "app_security_prefs")) == expected
}
