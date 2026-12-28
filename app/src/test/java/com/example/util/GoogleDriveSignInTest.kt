package com.example.util

import com.google.android.gms.common.api.Scope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleDriveSignInTest {
    @Test
    fun drive_scope_is_only_requested_for_drive_authorization() {
        val context = RuntimeEnvironment.getApplication()
        org.junit.Assert.assertEquals(context.getString(com.example.R.string.default_web_client_id),
            GoogleDriveHelper.signInOptions(context).serverClientId)
        val driveScope = Scope("https://www.googleapis.com/auth/drive.appdata")

        assertFalse(GoogleDriveHelper.signInOptions(context).scopes.contains(driveScope))
        assertFalse(GoogleDriveHelper.signInOptions(context, "user@example.com").scopes.contains(driveScope))
        assertTrue(GoogleDriveHelper.signInOptions(context, "user@example.com", requestDrive = true).scopes.contains(driveScope))
    }
}
