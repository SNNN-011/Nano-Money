package com.example.util

import android.content.Context
import android.content.SharedPreferences
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.AppDatabase
import com.example.data.FinancialRecordRepository
import com.example.data.SyncableSettings
import com.example.data.sync.SyncCursors
import java.io.*
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only typed business fields cross devices. Never serialize a database, preferences map or SQL. */
internal object AccountArchive {
    const val MAX_BYTES = 128L * 1024 * 1024
    private const val MAGIC = "Catbit.book/1"
    private const val keywords = "local_category_keywords:"
    private const val choices = "local_category_choices:"
    private data class Table(val name: String, val fields: String, val types: String, val where: String = "")
    private val tables = listOf(
        Table("categories", "id,name,type,isDeleted,updatedAt,syncKey", "sstbns"),
        Table("category_budgets", "categoryId,budgetLimit,isDeleted,updatedAt,syncKey", "smbns"),
        Table("recurring_transactions", "id,description,amount,type,category,dayOfMonth,notes,isDeleted,lastRunDate,isActive,updatedAt,syncKey", "isatsdsblbns"),
        Table("financial_records", "id,description,amount,type,category,date,notes,isDeleted,categoryId,updatedAt,syncKey", "isatsnsbsns", " WHERE syncStatus != 2"),
        Table("app_settings", "key,valueLong,updatedAt,syncKey", "smns",
            " WHERE key='monthly_budget_limit'")
    )

    private fun prefs(context: Context) = SecurePrefsHelper.getEncryptedPrefs(context, "financial_tracker_prefs")

    // Keep a replayable journal inside the encrypted transaction until preference commit succeeds.
    private fun hasJournal(sql: SupportSQLiteDatabase) =
        sql.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='drive_restore_rules'").use { it.moveToFirst() }

    fun finish(context: Context, sql: SupportSQLiteDatabase) {
        if (!hasJournal(sql)) return
        val store = prefs(context)
        val edit = store.edit()
        store.all.keys.filter { it.startsWith(keywords) || it.startsWith(choices) }.forEach { edit.remove(it) }
        val learned = mutableMapOf<String, MutableSet<String>>()
        sql.query("SELECT k,v FROM drive_restore_rules").use { cursor ->
            while (cursor.moveToNext()) {
                val key = cursor.getString(0)
                if (key.startsWith(keywords)) edit.putString(key, cursor.getString(1))
                else if (key.startsWith(choices)) learned.getOrPut(key) { mutableSetOf() }.add(cursor.getString(1))
            }
        }
        learned.forEach { (k,v) -> edit.putStringSet(k,v) }
        check(edit.commit())
        SyncCursors.resetCursorsAndTombstones(context)
        sql.execSQL("DROP TABLE drive_restore_rules")
    }

    suspend fun snapshot(db: AppDatabase, store: SharedPreferences, target: File): ByteArray =
        db.withTransaction { encode(db.openHelper.writableDatabase, store, target.outputStream().buffered()) }

    private fun encode(sql: SupportSQLiteDatabase, store: SharedPreferences, stream: OutputStream): ByteArray {
        check(sql.version == 9 && !hasJournal(sql))
        val hash = MessageDigest.getInstance("SHA-256")
        DataOutputStream(DigestOutputStream(stream, hash)).use { out ->
            out.writeUTF(MAGIC)
            for (table in tables) {
                sql.query("SELECT ${table.fields} FROM ${table.name}${table.where} ORDER BY 1").use { c ->
                    while (c.moveToNext()) {
                        out.writeBoolean(true)
                        table.types.forEachIndexed { i, kind ->
                            when (kind) {
                                's','t' -> out.writeUTF(c.getString(i))
                                'l' -> { out.writeBoolean(!c.isNull(i)); if (!c.isNull(i)) out.writeLong(c.getLong(i)) }
                                else -> { check(!c.isNull(i)); out.writeLong(c.getLong(i)) }
                            }
                        }
                        if (table.name == "categories") {
                            val id = c.getString(0)
                            out.writeUTF(store.getString(keywords + id, "").orEmpty())
                            val set = store.getStringSet(choices + id, emptySet()).orEmpty().sorted()
                            out.writeInt(set.size)
                            set.forEach(out::writeUTF)
                        }
                        check(out.size() < MAX_BYTES - 64)
                    }
                }
                out.writeBoolean(false)
            }
            val digest = hash.digest()
            out.write(digest)
            return digest
        }
    }

    fun verify(file: File, sql: SupportSQLiteDatabase? = null): ByteArray {
        require(file.length() in 40..MAX_BYTES)
        val hash = MessageDigest.getInstance("SHA-256")
        val categories = hashSetOf<String>()
        DataInputStream(DigestInputStream(file.inputStream().buffered(), hash)).use { input ->
            require(input.readUTF() == MAGIC)
            if (sql != null) {
                sql.execSQL("CREATE TABLE drive_restore_rules(k TEXT NOT NULL,v TEXT NOT NULL)")
                check(!sql.query("SELECT 1 FROM financial_records WHERE syncStatus=2 LIMIT 1").use { it.moveToFirst() })
                for (table in tables.asReversed()) sql.execSQL("DELETE FROM ${table.name}${table.where}")
            }
            for (table in tables) {
                val placeholders = List(table.types.length) { "?" }.joinToString()
                val insert = sql?.compileStatement("INSERT INTO ${table.name} (${table.fields},syncStatus) VALUES ($placeholders,1)")
                var lastId = 0L
                val ids = hashSetOf<String>()
                val keys = hashSetOf<String>()
                try {
                    while (input.readUnsignedByte().also { require(it <= 1) } == 1) {
                        var id = ""
                        table.types.forEachIndexed { i, kind ->
                            if (kind == 's' || kind == 't') {
                                val value = input.readUTF()
                                if (i == 0) {
                                    id = value
                                    require(id.isNotBlank() && ids.add(id))
                                    when (table.name) {
                                        "categories" -> categories.add(id)
                                        "category_budgets" -> require(id in categories)
                                        "app_settings" -> require(id == SyncableSettings.MONTHLY_BUDGET_LIMIT)
                                    }
                                }
                                if (i == table.types.lastIndex) require(value.isNotBlank() && keys.add(value))
                                if (i == 1 || i == 4 && table.types[0] == 'i') require(value.isNotBlank())
                                // SQL totals and category lookup use canonical types only.
                                val stored = if (kind == 't') {
                                    FinancialRecordRepository.normalizeType(value).also {
                                        require(it == "expense" || it == "income")
                                    }
                                } else value
                                if (table.name == "financial_records" && i == 8 && value.isNotEmpty()) require(value in categories)
                                insert?.bindString(i+1, stored)
                            } else if (kind == 'l' && !input.readBoolean()) insert?.bindNull(i+1)
                            else {
                                val v = input.readLong()
                                when (kind) {
                                    'i' -> { require(v > lastId && v <= Int.MAX_VALUE); lastId = v }
                                    'b' -> require(v in 0..1)
                                    'd' -> require(v in 1..31)
                                    'a','m' -> require(v in (if (kind == 'a') 1L else 0L)..FinancialRecordRepository.MAX_AMOUNT)
                                    else -> require(v >= 0)
                                }
                                insert?.bindLong(i+1, v)
                            }
                        }
                        insert?.executeInsert()
                        if (table.name == "categories") {
                            val words = input.readUTF()
                            if (words.isNotEmpty()) sql?.execSQL("INSERT INTO drive_restore_rules VALUES (?,?)", arrayOf(keywords+id,words))
                            repeat(input.readInt().also { require(it in 0..100000) }) {
                                val word = input.readUTF()
                                sql?.execSQL("INSERT INTO drive_restore_rules VALUES (?,?)", arrayOf(choices+id,word))
                            }
                        }
                    }
                } finally { insert?.close() }
            }
            val digest = hash.digest()
            require(digest.contentEquals(ByteArray(32).also(input::readFully)) && input.read() == -1)
            return digest
        }
    }

    suspend fun replace(db: AppDatabase, store: SharedPreferences, file: File, before: ByteArray, allowed: () -> Boolean) {
        val expected = verify(file)
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            val sink = object : OutputStream() {
                override fun write(b: Int) {}
                override fun write(b: ByteArray, off: Int, len: Int) {}
            }
            check(allowed() && encode(sql, store, sink).contentEquals(before))
            check(verify(file, sql).contentEquals(expected))
            currentCoroutineContext().ensureActive()
            check(allowed())
        }
    }
}
