package com.example.ui.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class DashboardBudgetDetailsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rincian_anggaran_menampilkan_progres_kategori_dan_aksi_edit() {
        var editCount = 0
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                DashboardStatsSection(
                    totalIncome = 268_000L,
                    totalExpense = 106_200L,
                    currentBalance = 536_941L,
                    monthlySpendingTotal = 106_200L,
                    monthlyBudgetLimit = 4_000_000L,
                    categoryBudgets = mapOf("game" to 150_000L),
                    categoryNameById = mapOf("game" to "Game"),
                    categorySpending = mapOf("Game" to 50_000L),
                    onSetBudgetClick = { editCount++ },
                    onDeleteBudgetClick = {},
                    onRecurringClick = {},
                    balanceVisible = true,
                    onToggleBalanceVisible = {}
                )
            }
        }

        compose.onNodeWithTag("budget_progress_bar_fill").assertDoesNotExist()
        compose.onNodeWithTag("edit_budget_button").performClick()
        compose.onNodeWithTag("budget_progress_bar_fill").assertExists()
        compose.onNodeWithTag("category_budget_progress_fill_game").assertExists()
        compose.onNodeWithContentDescription("Edit anggaran Game").performClick()
        compose.runOnIdle { assertEquals(1, editCount) }
    }
}
