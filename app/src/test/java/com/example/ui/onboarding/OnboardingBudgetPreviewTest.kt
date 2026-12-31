package com.example.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import com.example.data.Category
import com.example.ui.common.BudgetOnboardingPreview
import com.example.ui.common.MonthlyBudgetDialogContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tes isi dialog anggaran. Yang diuji adalah [MonthlyBudgetDialogContent], bukan
 * pembungkus [com.example.ui.common.MonthlyBudgetDialog]: di Robolectric, jendela
 * Dialog milik platform yang berukuran wrap-content dan berisi OutlinedTextField/
 * BasicTextField terus meng-invalidate layout sehingga Compose tidak pernah idle
 * (lihat task-C-fix4-report.md). Isi dialog, termasuk overlay tur, tetap diuji di
 * sini; jendela platform hanya membungkus isi yang sama.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class OnboardingBudgetPreviewTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun kontrol_form_dinonaktifkan_saat_preview_dan_lewati_bukan_batal_normal() {
        val preview = mutableStateOf(true)
        val open = mutableStateOf(true)
        val exits = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                Box(Modifier) {
                    if (open.value) {
                        MonthlyBudgetDialogContent(
                            currentBudgetLimit = 2_000_000L,
                            categoryBudgets = mapOf("makanan" to 500_000L),
                            expenseCategories = listOf(Category("makanan", "Makanan", "expense")),
                            onConfirm = { _, _ -> error("Tes tidak menyimpan anggaran") },
                            onDismiss = { exits += "batal"; open.value = false },
                            preview = if (preview.value) BudgetOnboardingPreview(
                                onPrevious = {},
                                onNext = {},
                                onSkip = { exits += "lewati"; open.value = false }
                            ) else null
                        )
                    }
                }
            }
        }

        compose.onNodeWithTag("category_budget_input_makanan", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag("delete_category_budget_button_makanan", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag("cancel_budget_button", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag(OnboardingOverlayTags.SKIP).performClick()
        compose.runOnIdle {
            assertEquals(listOf("lewati"), exits)
            preview.value = false
            open.value = true
        }

        compose.onNodeWithTag("category_budget_input_makanan", useUnmergedTree = true).assertIsEnabled()
        compose.onNodeWithTag("delete_category_budget_button_makanan", useUnmergedTree = true).assertIsEnabled()
        compose.onNodeWithTag("cancel_budget_button").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("lewati", "batal"), exits) }
    }

    @Test
    fun preset_dan_draf_kategori_bertahan_setelah_kembali_dari_kisi() {
        val saved = mutableListOf<Pair<Long, Map<String, Long>>>()
        compose.setContent {
            MaterialTheme {
                MonthlyBudgetDialogContent(
                    currentBudgetLimit = 0L,
                    categoryBudgets = emptyMap(),
                    expenseCategories = listOf(Category("makanan", "Makanan", "expense")),
                    onConfirm = { limit, categories -> saved.add(limit to categories) },
                    onDismiss = {},
                    preview = null,
                    monthLabel = "Desember 2026"
                )
            }
        }

        compose.onNodeWithTag("budget_preset_2000000").performClick()
        compose.onNodeWithTag("budget_category_picker").performScrollTo().performClick()
        compose.onNodeWithText("Makanan").performClick()
        compose.onNodeWithText("Selesai").performClick()
        val amount = compose.onNodeWithTag("category_budget_input_makanan", useUnmergedTree = true)
        amount.performScrollTo().performTextReplacement("15k")
        compose.onNodeWithTag("save_budget_button").assertIsNotEnabled()
        amount.performTextReplacement("500000")
        compose.onNodeWithTag("budget_category_picker").performScrollTo().performClick()
        compose.onNodeWithText("Selesai").performClick()
        compose.onNodeWithTag("save_budget_button").assertIsEnabled().performClick()

        compose.runOnIdle { assertEquals(listOf(2_000_000L to mapOf("makanan" to 500_000L)), saved) }
    }
}
