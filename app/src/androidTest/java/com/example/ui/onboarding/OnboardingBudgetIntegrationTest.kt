package com.example.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.common.BudgetOnboardingPreview
import com.example.ui.common.MonthlyBudgetDialog
import com.example.ui.home.DashboardStatsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingBudgetIntegrationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun dialog_asli_memblokir_picker_dan_simpan_saat_preview_lalu_simpan_normal() {
        val open = mutableStateOf(true)
        val preview = mutableStateOf(true)
        val saves = mutableListOf<Long>()
        compose.setContent {
            MaterialTheme {
                if (open.value) {
                    MonthlyBudgetDialog(
                        currentBudgetLimit = 2_000_000L,
                        categoryBudgets = emptyMap(),
                        expenseCategories = emptyList(),
                        onConfirm = { amount, _ -> saves += amount },
                        onDismiss = { open.value = false },
                        preview = if (preview.value) BudgetOnboardingPreview(
                            onPrevious = { open.value = false },
                            onNext = { open.value = false },
                            onSkip = { open.value = false }
                        ) else null
                    )
                }
            }
        }
        compose.onNodeWithTag(OnboardingOverlayTags.PROGRESS).assertIsDisplayed()
        compose.onNodeWithText("Pilih Kategori Anggaran", useUnmergedTree = true)
            .assertIsDisplayed().assertHasNoClickAction().performTouchInput { click() }
        compose.onNodeWithTag("budget_limit_input", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag("save_budget_button", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).performClick()
        compose.onNodeWithTag(OnboardingOverlayTags.ROOT).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(emptyList<Long>(), saves)
            preview.value = false
            open.value = true
        }
        compose.onNodeWithTag("save_budget_button").performClick()
        compose.runOnIdle { assertEquals(listOf(2_000_000L), saves) }
    }

    @Test
    fun anchor_anggaran_mengikuti_tombol_atur_lalu_edit() {
        val limit = mutableStateOf(0L)
        val anchor = OnboardingAnchor()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(360.dp).heightIn(min = 420.dp)) {
                    DashboardStatsSection(
                        totalIncome = 0L,
                        totalExpense = 0L,
                        currentBalance = 0L,
                        monthlySpendingTotal = 0L,
                        monthlyBudgetLimit = limit.value,
                        categoryNameById = emptyMap(),
                        onSetBudgetClick = {},
                        onDeleteBudgetClick = {},
                        onRecurringClick = {},
                        balanceVisible = true,
                        onToggleBalanceVisible = {},
                        budgetTourAnchor = anchor.modifier()
                    )
                }
            }
        }
        compose.onNodeWithTag("set_budget_cta_button").assertIsDisplayed()
        compose.onNodeWithTag("edit_budget_button").assertDoesNotExist()
        compose.runOnIdle {
            assertNotNull(anchor.bounds)
            limit.value = 500_000L
        }
        compose.onNodeWithTag("edit_budget_button").assertIsDisplayed()
        compose.onNodeWithTag("set_budget_cta_button").assertDoesNotExist()
        compose.runOnIdle { assertNotNull(anchor.bounds) }
    }
}
