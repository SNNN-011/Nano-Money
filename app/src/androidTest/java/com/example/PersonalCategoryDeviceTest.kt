package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.AppDatabase
import com.example.data.CategoryRepository
import com.example.data.FinancialRecordRepository
import com.example.domain.LocalCategoryPreferences
import com.example.ui.chat.ChatViewModel
import com.example.ui.config.LocalAiConfig
import com.example.util.PrefsBackupCodec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Test

class PersonalCategoryDeviceTest {
    @Test fun personalizedLocalChat() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val name = "catbit_test_" + java.util.UUID.randomUUID()
        val prefs = app.getSharedPreferences(name, 0)
        val repo = CategoryRepository(db.categoryDao(), prefs)
        val choices = LocalCategoryPreferences(prefs)
        val records = FinancialRecordRepository.create(db)
        val vm = withContext(Dispatchers.Main) { ChatViewModel(app, records, prefs, repo) {} }
        try {
            val food = "Makanan & Minuman"
            repo.add("expense", food)
            repo.add("expense", "Lainnya")
            val pet = checkNotNull(repo.add("expense", "Kucing"))
            val hobby = checkNotNull(repo.add("expense", "Hobi"))
            choices.setKeywords(hobby.id, "bakso, roti")
            withContext(Dispatchers.Main) { vm.setEngine(LocalAiConfig.ENGINE_LOCAL) }
            suspend fun ask(text: String, expected: String, edit: String? = null, save: Boolean = false) {
                delay(700)
                withContext(Dispatchers.Main) { vm.sendMessage(text) }
                val tx = withTimeout(12000) { vm.pendingConfirmation.filterNotNull().first() }
                check(tx.category == expected) { "$text expected $expected, got ${tx.category}" }
                withContext(Dispatchers.Main) {
                    if (edit != null) vm.updatePendingTransaction(tx.copy(category = edit))
                    if (save) vm.confirmPendingTransaction() else vm.cancelPendingTransaction()
                }
                android.util.Log.i("CatbitPersonalTest", "PASS $text -> $expected")
            }
            ask("beli bakso 15k", "Hobi")
            ask("beli makanan kucing 50rb", "Kucing")
            ask("beli kopi 18rb", food, "Hobi")
            ask("beli kopi 20rb", food, "Hobi", true)
            withTimeout(5000) {
                while (choices.suggest(repo.getByType("expense"), "expense", "kopi", "kopi") != "Hobi") delay(50)
            }
            ask("beli kopi 25rb", "Hobi")
            check(repo.rename(hobby.id, "Santai"))
            ask("beli bakso 20rb", "Santai")
            ask("beli kopi 30rb", "Santai")
            choices.setKeywords(pet.id,"kopi")
            ask("beli kopi 22rb","Kucing")
            check(repo.softDelete(pet.id))
            ask("beli kopi 23rb","Santai")
            check(repo.softDelete(hobby.id))
            ask("beli kopi 24rb",food)
            check(db.financialRecordDao().getRecordCount() == 1)
        } finally {
            app.deleteSharedPreferences(name)
            db.close()
        }
    }
}
