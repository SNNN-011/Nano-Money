package com.example

import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.*
import com.example.util.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class RedmiBookTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun requireIsolatedPackage() {
        assumeTrue(app.packageName == "com.aistudio.pencatatkeuangan.nnomny.staging.categorycheck")
    }
    private val db by lazy { AppDatabase.getDatabase(app) }
    private val prefs by lazy { SecurePrefsHelper.getEncryptedPrefs(app, "financial_tracker_prefs") }
    private val dao get() = db.financialRecordDao()
    private val expected get() = File(app.filesDir, "qa.digest")
    private suspend fun digest() = AccountArchive.snapshot(db, prefs, File(app.cacheDir, "qa.compare"))

    @Test fun prepare() = runBlocking {
        check(dao.getRecordCount() == 0)
        val categories = CategoryRepository(db.categoryDao(), prefs)
        val cat = checkNotNull(categories.add("expense", "QA Kopi"))
        val old = categories.findByName("expense", "QA Lama") ?: checkNotNull(categories.add("expense", "QA Lama"))
        check(categories.softDelete(old.id))
        check(categories.rename(cat.id, "QA Kafe"))
        check(categories.findById(cat.id)?.name == "QA Kafe")
        val budgets = db.categoryBudgetDao()
        val budget = CategoryBudget(cat.id, 20000, syncKey = cat.id)
        budgets.writePending(budget)
        budgets.writePending(budget.copy(isDeleted = true))
        check(budgets.reportBudgets().none { it.categoryId == cat.id })
        budgets.writePending(budget.copy(budgetLimit = 55000))
        val schedules = RecurringTransactionRepository(db.recurringTransactionDao())
        schedules.insert(RecurringTransaction(description="QA Roti", amount=5000, type="expense",
            category="QA Kafe", dayOfMonth=31, syncKey="qa:rec"))
        val first = checkNotNull(schedules.findBySyncKey("qa:rec"))
        schedules.update(first.copy(amount=7000))
        check(runCatching { schedules.softDelete(first) }.isFailure)
        val edited = checkNotNull(schedules.findBySyncKey("qa:rec"))
        check(edited.amount == 7000L && !edited.isDeleted)
        schedules.softDelete(edited)
        check(schedules.findBySyncKey("qa:rec")!!.isDeleted)
        schedules.insert(first.copy(id=0, syncKey="qa:active", isActive=false))
        val records = FinancialRecordRepository.create(db)
        val ids = (1..3).map {
            records.insert(FinancialRecord(description="QA Kopi", amount=15000, type="expense",
                category="QA Kafe", date=100, notes="uji\n$it", categoryId=cat.id)).toInt()
        }
        records.update(dao.findById(ids.first())!!.copy(amount=17000))
        check(records.delete(dao.findById(ids.last())!!))
        val rows = ids.map { dao.findById(it)!! }
        check(rows.last().isDeleted && rows.map { it.syncKey }.distinct().size == 3)
        check(dao.reportRows(0,101).sumOf { it.amount } == 32000L)
        expected.writeBytes(digest())
        for (locked in listOf(false,true)) {
            fun password() = if (locked) "synthetic-qa".toCharArray() else null
            val uri = android.net.Uri.fromFile(File(app.cacheDir, "qa-$locked.book"))
            val write = LocalBackup.write(app, uri, password())
            check(write.success) { write.message }
            records.restore(rows.last())
            check(dao.getRecordCount() == 3)
            budgets.writePending(budget)
            val staged = LocalBackup.stage(app, uri)
            if (locked) {
                val changed = digest()
                check(!LocalBackup.restore(app, staged.staged, "wrong-test".toCharArray()).success)
                check(changed.contentEquals(digest()))
            }
            val restore = LocalBackup.restore(app, staged.staged, password())
            check(restore.success) { restore.message }
            check(expected.readBytes().contentEquals(digest()))
            check(rows == ids.map { dao.findById(it)!! })
            check(budgets.findByCategoryId(cat.id)!!.budgetLimit == 55000L)
            android.util.Log.i("RedmiBook", "PASS locked=$locked rows=3 active=2 total=32000 budget=55000")
        }
    }

    @Test fun restart() = runBlocking {
        check(expected.readBytes().contentEquals(digest()))
        check(dao.getRecordCount() == 2)
        check(dao.reportRows(0,101).sumOf { it.amount } == 32000L)
    }

    @Test fun snapshotAfterPickerRestore() = runBlocking {
        check(dao.getRecordCount() == 2)
        check(dao.reportRows(0,101).sumOf { it.amount } == 32000L)
        // Compare the resulting archive with banding-buku.py after startup bumps revisions.
        digest()
        Unit
    }
}
