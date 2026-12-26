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
import com.example.ui.config.Qwen3Config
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
    fun sapaan_tetap_ada_setelah_pengguna_mengirim_pesan() {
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

        val greeting = compose.onNodeWithText("Halo!", substring = true)
        greeting.assertIsDisplayed()
        compose.runOnIdle {
            messages.value = List(10) { ChatMessage.UserMessage("Transaksi ${it + 1}") }
        }
        compose.onNodeWithText("Transaksi 10").assertIsDisplayed()
        compose.onNodeWithTag("chat_messages_list").performScrollToIndex(0)
        greeting.assertIsDisplayed()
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
    fun tanpa_cloud_hanya_mode_lokal_yang_ditawarkan_dan_model_tidak_diunduh_otomatis() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                NanoAiModeDialog(
                    engineMode = Qwen3Config.ENGINE_QWEN3,
                    modelState = ModelState.NotDownloaded,
                    cloudAvailable = false,
                    onSelect = { actions.add(it) },
                    onDownload = { actions.add("unduh") },
                    onCancelDownload = {},
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("AI Cloud").assertDoesNotExist()
        compose.onNodeWithText("AI Lokal").assertIsSelected()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
    }

    @Test
    fun tombol_info_memisahkan_pemilihan_mode_dari_unduhan() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                NanoAiModeDialog(
                    engineMode = Qwen3Config.ENGINE_GEMINI,
                    modelState = ModelState.NotDownloaded,
                    onSelect = { actions.add(it) },
                    onDownload = { actions.add("unduh") },
                    onCancelDownload = {},
                    onDismiss = { actions.add("tutup") }
                )
            }
        }

        compose.onNodeWithText("AI Cloud").assertIsSelected()
        compose.onNodeWithText("AI Lokal").performClick()
        compose.onNodeWithTag("model_info_understand_button").performClick()
        compose.runOnIdle { assertEquals(listOf(Qwen3Config.ENGINE_QWEN3, "tutup"), actions) }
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
