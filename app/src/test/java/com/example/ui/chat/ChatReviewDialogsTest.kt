package com.example.ui.chat

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.example.data.FinancialRecord
import com.example.data.local.ModelState
import com.example.ui.common.DeleteTransactionDialog
import com.example.ui.config.LocalAiConfig
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
class ChatReviewDialogsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun contoh_hilang_setelah_pengguna_mengirim_pesan() {
        val messages = mutableStateOf<List<ChatMessage>>(emptyList())
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                ChatMessageList(
                    messages = messages.value,
                    isAiProcessing = false,
                    listState = rememberLazyListState(),
                    onCancelProcessing = {},
                    onRetryMessage = {},
                    onChooseReceiptPhoto = {},
                    modifier = Modifier.height(220.dp)
                )
            }
        }

        val greeting = compose.onNodeWithText("Ada yang mau dicatat?")
        greeting.assertIsDisplayed()
        compose.runOnIdle {
            messages.value = List(10) { ChatMessage.UserMessage("Transaksi ${it + 1}") }
        }
        compose.onNodeWithText("Transaksi 10").assertIsDisplayed()
        compose.onNodeWithTag("chat_messages_list").performScrollToIndex(0)
        greeting.assertDoesNotExist()
        compose.onNodeWithText("Beli bakso 15k", substring = true).assertDoesNotExist()
    }

    @Test
    fun panel_bawah_periksa_transaksi_menyediakan_aksi_simpan() {
        var saved = false
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                TransactionReviewBottomSheet(onCancel = {}, onConfirm = { saved = true }) {
                    Text("Rincian transaksi")
                }
            }
        }

        compose.onNodeWithTag("transaction_review_sheet").assertIsDisplayed()
        compose.onNodeWithText("Periksa transaksi").assertIsDisplayed()
        compose.onNodeWithTag("confirm_yes_button").performClick()
        compose.runOnIdle { assertEquals(true, saved) }
    }

    @Test
    fun pemilih_kategori_menandai_pilihan_dan_menutup_setelah_memilih() {
        val picked = mutableListOf<String>()
        compose.setContent {
            MyApplicationTheme(darkTheme = true) {
                ChatReviewCategoryField("Makan", listOf("Makan", "Transportasi"), "review_category") {
                    picked.add(it)
                }
            }
        }

        compose.onNodeWithTag("review_category").performClick()
        compose.onNodeWithText("Pilih kategori").assertIsDisplayed()
        compose.onNode(hasText("Makan") and isSelected()).assertIsDisplayed()
        compose.onNodeWithText("Transportasi").performClick()
        compose.onNodeWithText("Pilih kategori").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("Transportasi"), picked) }
    }

    @Test
    fun pembaruan_perlu_tindakan_pengguna_dan_tidak_meminta_pilihan_mesin() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                ChatUpdateDialog(ModelState.Ready(1), { actions.add("periksa") }, {}, { actions.add("tutup") })
            }
        }
        compose.onNodeWithText("AI Cloud").assertDoesNotExist()
        compose.onNodeWithText("AI Lokal").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
        compose.onNodeWithText("Cek pembaruan Chat").performClick()
        compose.onNodeWithText("Tutup").performClick()
        compose.runOnIdle { assertEquals(listOf("periksa", "tutup"), actions) }
    }

    @Test
    fun dialog_hapus_memisahkan_batal_dari_konfirmasi() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                DeleteTransactionDialog(
                    record = FinancialRecord(description = "Es krim", amount = 5_000L, type = "expense",
                        category = "Jajan", date = 0L, notes = ""),
                    onConfirm = { actions.add("hapus") },
                    onDismiss = { actions.add("batal") }
                )
            }
        }

        compose.onNodeWithTag("cancel_delete_button").performClick()
        compose.onNodeWithTag("confirm_delete_button").performClick()
        compose.runOnIdle { assertEquals(listOf("batal", "hapus"), actions) }
    }
}
