package com.example.ui.export

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.example.data.FinancialRecord
import com.example.ui.theme.MyApplicationTheme
import com.example.util.SecurePrefsHelper
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w320dp-h680dp-xhdpi",
    shadows = [SimpanTestPrefs::class],
    instrumentedPackages = ["com.example.util"]
)
class SimpanScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun perubahan_periode_dibatalkan_saat_kembali_dan_dipakai_setelah_diterapkan() {
        val october = YearMonth.of(2026, 10)
        val december = YearMonth.of(2026, 12)
        val exports = mutableListOf<List<YearMonth>>()
        compose.setContent {
            var page by remember { mutableStateOf(SimpanPage.OVERVIEW) }
            MyApplicationTheme(darkTheme = false) {
                EksporImporTabContent(
                    page = page,
                    onPageChanged = { page = it },
                    isWideScreen = false,
                    availableMonths = listOf(october, december),
                    onImportCsvFile = {},
                    onExportCsvFile = {},
                    onExportPdfFile = { exports.add(it) }
                )
            }
        }

        compose.onNodeWithTag("month_picker_field").performClick()
        compose.onNodeWithTag("month_chip_2026_10").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("Simpan").performClick()
        compose.onNodeWithTag("export_pdf_button").performClick()

        compose.onNodeWithTag("month_picker_field").performClick()
        compose.onNodeWithTag("month_chip_2026_10").assertIsOn().performClick()
        compose.onNodeWithTag("month_picker_done").performScrollTo().performClick()
        compose.onNodeWithTag("export_pdf_button").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(october, december), listOf(december)), exports)
        }
    }

    @Test
    fun detail_drive_dan_sampah_bisa_dibuka_pada_tema_gelap_dengan_teks_besar() {
        val record = FinancialRecord(
            id = 5,
            description = "Bakso",
            amount = 5000,
            type = "expense",
            category = "Makanan",
            date = 0,
            notes = "",
            isDeleted = true
        )
        val restored = mutableListOf<FinancialRecord>()
        compose.setContent {
            var page by remember { mutableStateOf(SimpanPage.OVERVIEW) }
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.5f)) {
                MyApplicationTheme(darkTheme = true) {
                    EksporImporTabContent(
                        page = page,
                        onPageChanged = { page = it },
                        isWideScreen = false,
                        availableMonths = emptyList(),
                        onImportCsvFile = {},
                        onExportCsvFile = {},
                        onExportPdfFile = {},
                        deletedRecords = listOf(record),
                        onRestoreRecord = { restored.add(it) }
                    )
                }
            }
        }

        compose.onNodeWithTag("drive_section_toggle").performScrollTo().performClick()
        compose.onNodeWithText("Hubungkan akun Google").assertExists()
        compose.onNodeWithText("Simpan").performClick()
        compose.onNodeWithTag("trash_detail_row").performScrollTo().performClick()
        compose.onNodeWithTag("restore_record_button_5").performClick()
        compose.runOnIdle { assertEquals(listOf(record), restored) }
    }
}

@Implements(SecurePrefsHelper::class)
class SimpanTestPrefs {
    // Robolectric tidak menyediakan AndroidKeyStore. Tes ini memakai prefs lokal sandbox.
    @Implementation
    fun getEncryptedPrefs(context: Context, name: String): SharedPreferences =
        context.getSharedPreferences(name, Context.MODE_PRIVATE)
}
