package com.example.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
class ReceiptPhotoDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun pilihan_kamera_galeri_dan_batal_memanggil_aksi_yang_tepat() {
        val selected = mutableListOf<String>()
        compose.setContent {
            MyApplicationTheme(darkTheme = true) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.5f)) {
                    ReceiptPhotoDialog(
                        onDismiss = { selected.add("batal") },
                        onTakePhoto = { selected.add("kamera") },
                        onChoosePhoto = { selected.add("galeri") }
                    )
                }
            }
        }

        compose.onNodeWithText("Tambahkan foto struk").assertIsDisplayed()
        compose.onNodeWithTag("camera_button").assertIsDisplayed().performClick()
        compose.onNodeWithTag("gallery_button").assertIsDisplayed().performClick()
        compose.onNodeWithTag("cancel_source_selector_button").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("kamera", "galeri", "batal"), selected) }
    }
}
