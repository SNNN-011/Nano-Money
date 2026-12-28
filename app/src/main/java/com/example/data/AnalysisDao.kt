package com.example.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class CategoryAggregation(
    val category: String,
    val totalAmount: Long,
    val transactionCount: Int,
    val averageAmount: Double
)

data class BookTotals(val income: Long, val expense: Long, val activeCount: Int)
data class CategoryCount(val category: String, val total: Int)

@Dao
interface AnalysisDao {
    @Query("""
        SELECT COALESCE(SUM(CASE WHEN type='income' THEN amount ELSE 0 END),0) AS income,
               COALESCE(SUM(CASE WHEN type='expense' THEN amount ELSE 0 END),0) AS expense,
               COUNT(*) AS activeCount FROM financial_records WHERE isDeleted=0
    """)
    fun bookTotals(): Flow<BookTotals>

    @Query("""
        SELECT COALESCE(SUM(CASE WHEN type='income' THEN amount ELSE 0 END),0) AS income,
               COALESCE(SUM(CASE WHEN type='expense' THEN amount ELSE 0 END),0) AS expense,
               COUNT(*) AS activeCount FROM financial_records
        WHERE isDeleted=0 AND date BETWEEN :startMs AND :endMs
    """)
    fun monthTotals(startMs: Long, endMs: Long): Flow<BookTotals>

    @Query("SELECT category, COUNT(*) AS total FROM financial_records WHERE isDeleted=0 GROUP BY category")
    fun categoryCounts(): Flow<List<CategoryCount>>

    @Query("SELECT date FROM financial_records WHERE isDeleted=0 ORDER BY date DESC")
    fun reportDates(): Flow<List<Long>>

    @Query("""
        SELECT COALESCE(c.name, r.category) AS category,
               SUM(r.amount) AS totalAmount, COUNT(r.id) AS transactionCount,
               AVG(r.amount) AS averageAmount
        FROM financial_records r
        LEFT JOIN categories c ON c.id = r.categoryId AND c.isDeleted = 0
        WHERE r.type = 'expense' AND r.date >= :startMs AND r.date <= :endMs AND r.isDeleted = 0
        GROUP BY COALESCE(c.name, r.category)
        ORDER BY totalAmount DESC
    """)
    fun getExpenseAggregation(startMs: Long, endMs: Long): Flow<List<CategoryAggregation>>

    @Query("""
        SELECT category, 
               SUM(amount) as totalAmount, 
               COUNT(id) as transactionCount, 
               AVG(amount) as averageAmount 
        FROM financial_records 
        WHERE type = 'expense' AND isDeleted = 0
        GROUP BY category 
        ORDER BY totalAmount DESC
    """)
    fun getAllTimeExpenseAggregation(): Flow<List<CategoryAggregation>>

    @Query("SELECT SUM(amount) FROM financial_records WHERE type = 'expense' AND date >= :startMs AND date <= :endMs AND isDeleted = 0")
    fun getTotalExpense(startMs: Long, endMs: Long): Flow<Long?>

    @Query("SELECT SUM(amount) FROM financial_records WHERE type = 'expense' AND isDeleted = 0")
    fun getAllTimeTotalExpense(): Flow<Long?>

    @Query("SELECT SUM(amount) FROM financial_records WHERE type = 'income' AND date >= :startMs AND date <= :endMs AND isDeleted = 0")
    fun getTotalIncome(startMs: Long, endMs: Long): Flow<Long?>

    @Query("SELECT SUM(amount) FROM financial_records WHERE type = 'income' AND isDeleted = 0")
    fun getAllTimeTotalIncome(): Flow<Long?>

    @Query("SELECT * FROM financial_records WHERE type = 'expense' AND date >= :startMs AND date <= :endMs AND isDeleted = 0 ORDER BY date ASC")
    fun getExpenseRecords(startMs: Long, endMs: Long): Flow<List<com.example.data.FinancialRecord>>

    @Query("SELECT * FROM financial_records WHERE type = 'expense' AND isDeleted = 0 ORDER BY date ASC")
    fun getAllTimeExpenseRecords(): Flow<List<com.example.data.FinancialRecord>>

    /**
     * Income dan expense sekaligus, tanpa filter tipe.
     *
     * Dipakai untuk menggambar dua garis yang saling menindih. Kalau tiap series
     * diambil lewat query terpisah, keranjang tanggalnya bisa berbeda dan garisnya
     * tidak akan sejajar despite keduanya dari periode yang sama.
     */
    @Query("SELECT * FROM financial_records WHERE date >= :startMs AND date <= :endMs AND isDeleted = 0 ORDER BY date ASC")
    fun getRecordsInRange(startMs: Long, endMs: Long): Flow<List<com.example.data.FinancialRecord>>

    @Query("SELECT * FROM financial_records WHERE isDeleted = 0 ORDER BY date ASC")
    fun getAllRecords(): Flow<List<com.example.data.FinancialRecord>>

    @Query("SELECT MIN(date) FROM financial_records WHERE type = 'expense' AND isDeleted = 0")
    fun getOldestExpenseDate(): Flow<Long?>
}
