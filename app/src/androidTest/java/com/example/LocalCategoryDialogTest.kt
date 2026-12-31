package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.example.ui.common.CategoryManagementDialog
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4


@RunWith(AndroidJUnit4::class)
class LocalCategoryDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun addAndEditKeywordsWithoutRenaming() {
        var added = ""
        var edited = ""
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                CategoryManagementDialog(
                    formType = "expense", currentCategories = listOf("Hobi"),
                    onDismissRequest = {}, keywordsFor = { "buku" },
                    onAddCategory = { name, words, _ -> added = "$name/$words"; true },
                    onDeleteCategory = { false },
                    onRenameCategory = { old, name, words, _ -> edited = "$old/$name/$words"; true }
                )
            }
        }
        compose.onNodeWithTag("new_category_button").performClick()
        compose.onNodeWithTag("toggle_keywords").performClick()
        compose.onNodeWithTag("new_category_input").performTextInput("Kucing")
        compose.onNodeWithTag("new_category_keywords").performTextInput("whiskas, pasir")
        compose.onNodeWithTag("add_category_confirm_button").performClick()
        compose.runOnIdle { assertEquals("Kucing/whiskas, pasir", added) }
        compose.onNodeWithTag("rename_category_button_hobi").performClick()
        compose.onNodeWithTag("edit_category_keywords").performTextReplacement("komik")
        compose.onNodeWithTag("confirm_rename_category_button").performClick()
        compose.runOnIdle { assertEquals("Hobi/Hobi/komik", edited) }
    }
}
