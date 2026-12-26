package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.BuildConfig
import java.net.URI

object ReleasePrivacy {
    private val privacyPolicy = publicPage(BuildConfig.PRIVACY_POLICY_URL)
    private val accountDeletion = publicPage(BuildConfig.ACCOUNT_DELETION_URL)

    val hasPrivacyPolicy: Boolean get() = privacyPolicy != null
    val hasAccountDeletionPage: Boolean get() = accountDeletion != null

    fun openPrivacyPolicy(context: Context) = open(context, privacyPolicy)

    fun openAccountDeletionPage(context: Context) = open(context, accountDeletion)

    private fun publicPage(value: String): Uri? {
        val url = runCatching { URI(value.trim()) }.getOrNull() ?: return null
        if (url.scheme != "https" || url.host.isNullOrBlank() || url.userInfo != null) return null
        return Uri.parse(url.toASCIIString())
    }

    private fun open(context: Context, page: Uri?) {
        if (page == null) return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Tidak ada browser untuk membuka tautan.", Toast.LENGTH_LONG).show()
        }
    }
}
