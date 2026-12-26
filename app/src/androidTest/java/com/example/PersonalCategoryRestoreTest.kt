package com.example

import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.*
import com.example.domain.LocalCategoryPreferences
import com.example.util.BackupHelper
import com.example.util.DriveBackupEncryption
import com.example.util.SecurePrefsHelper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Run prepare and verify in separate processes on a disposable test package only. */
class PersonalCategoryRestoreTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun isolated() {
        assumeTrue(app.packageName == "com.aistudio.pencatatkeuangan.nnomny.staging.categorycheck")
    }

    @Test fun prepare() = runBlocking {
        isolated()
        val db = AppDatabase.getDatabase(app)
        val prefs = SecurePrefsHelper.getEncryptedPrefs(app, "financial_tracker_prefs")
        val categories = CategoryRepository(db.categoryDao(), prefs)
        val local = LocalCategoryPreferences(prefs)
        val records = FinancialRecordRepository.create(db)
        val pet = checkNotNull(categories.add("expense", "Kucing Uji"))
        val coffee = checkNotNull(categories.add("expense", "Kafe Uji"))
        local.setKeywords(pet.id, "whiskas, pasir kucing")
        local.learn(categories.getByType("expense"), coffee, "kopi")
        val transaction = FinancialRecord(description = "kopi", amount = 18000L, type = "expense",
            category = coffee.name, date = System.currentTimeMillis(), notes = "")
        records.insert(transaction)
        val result = BackupHelper.performBackup(app)
        check(result is BackupHelper.BackupResult.Success) { result.toString() }
        val encrypted = File(app.cacheDir, "personal.enc")
        val restored = File(app.cacheDir, "personal.zip")
        val phrase = java.util.UUID.randomUUID().toString()
        DriveBackupEncryption.encrypt(result.file, encrypted, phrase)
        DriveBackupEncryption.decrypt(encrypted, restored, phrase)
        check(result.file.readBytes().contentEquals(restored.readBytes()))
        local.forget(pet.id)
        local.forget(coffee.id)
        local.setKeywords(coffee.id, "stale")
        check(categories.rename(pet.id, "Penanda Uji"))
        records.insert(transaction.copy(description = "penanda"))
        check(db.financialRecordDao().getRecordCount() == 2)
        check(local.suggest(categories.getByType("expense"), "expense", "kopi", "kopi") == null)
        android.util.Log.i("CatbitRestoreTest", "Archive encrypted round trip OK, marker inserted, rules cleared")
        val response = BackupHelper.restoreBackup(app, restored)
        check(response.success) { response.message }
    }

    @Test fun verify() = runBlocking {
        isolated()
        val db = AppDatabase.getDatabase(app)
        val prefs = SecurePrefsHelper.getEncryptedPrefs(app, "financial_tracker_prefs")
        val categories = CategoryRepository(db.categoryDao(), prefs).getByType("expense")
        val local = LocalCategoryPreferences(prefs)
        check(db.financialRecordDao().getRecordCount() == 1)
        check(categories.none { it.name == "Penanda Uji" })
        check(local.suggest(categories,"expense","pakan","beli whiskas 30rb") == "Kucing Uji")
        check(local.suggest(categories,"expense","kopi","kopi 30rb") == "Kafe Uji")
        check(local.suggest(categories,"expense","stale","stale") == null)
    }
}
