package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import net.zetetic.database.sqlcipher.SQLiteDatabase
import com.example.util.DatabaseKeyManager

@Database(
    entities = [
        FinancialRecord::class,
        RecurringTransaction::class,
        Category::class,
        CategoryBudget::class,
        AppSetting::class
    ],
    version = 9,
    exportSchema = true
)
@TypeConverters(AppDatabase.Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun financialRecordDao(): FinancialRecordDao
    abstract fun analysisDao(): AnalysisDao
    abstract fun recurringTransactionDao(): RecurringTransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun categoryBudgetDao(): CategoryBudgetDao
    abstract fun appSettingDao(): AppSettingDao

    class Converters {
        @TypeConverter
        fun fromSyncStatus(value: SyncStatus): Int = value.ordinal

        @TypeConverter
        fun toSyncStatus(value: Int): SyncStatus =
            SyncStatus.values().getOrElse(value) { SyncStatus.PENDING }
    }

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null
        @Volatile
        private var restoreInProgress = false

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Tambahkan kolom 'notes' jika schema v1 belum memilikinya
                try {
                    database.execSQL("ALTER TABLE financial_records ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
                } catch (e: Exception) {
                    // Abaikan jika kolom sudah ada
                }
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `description` TEXT NOT NULL, 
                        `amount` REAL NOT NULL, 
                        `type` TEXT NOT NULL, 
                        `category` TEXT NOT NULL, 
                        `dayOfMonth` INTEGER NOT NULL, 
                        `notes` TEXT NOT NULL DEFAULT '', 
                        `lastRunDate` INTEGER, 
                        `isActive` INTEGER NOT NULL DEFAULT 1
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                try {
                    database.execSQL("ALTER TABLE financial_records ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                } catch (e: Exception) {
                    // Abaikan jika kolom sudah ada
                }
            }
        }

        // v4 -> v5: kolom `amount` berubah dari REAL (Double) menjadi INTEGER (Long)
        // pada financial_records dan recurring_transactions. Tanpa migrasi ini Room
        // jatuh ke fallbackToDestructiveMigration() dan MENGHAPUS seluruh data.
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `financial_records_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `description` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `date` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isDeleted` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    INSERT INTO `financial_records_new`
                        (`id`, `description`, `amount`, `type`, `category`, `date`, `notes`, `isDeleted`)
                    SELECT `id`, `description`, CAST(`amount` AS INTEGER), `type`, `category`, `date`, `notes`, `isDeleted`
                    FROM `financial_records`
                    """.trimIndent()
                )
                database.execSQL("DROP TABLE `financial_records`")
                database.execSQL("ALTER TABLE `financial_records_new` RENAME TO `financial_records`")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_transactions_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `description` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `dayOfMonth` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `lastRunDate` INTEGER,
                        `isActive` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    INSERT INTO `recurring_transactions_new`
                        (`id`, `description`, `amount`, `type`, `category`, `dayOfMonth`, `notes`, `lastRunDate`, `isActive`)
                    SELECT `id`, `description`, CAST(`amount` AS INTEGER), `type`, `category`, `dayOfMonth`, `notes`, `lastRunDate`, `isActive`
                    FROM `recurring_transactions`
                    """.trimIndent()
                )
                database.execSQL("DROP TABLE `recurring_transactions`")
                database.execSQL("ALTER TABLE `recurring_transactions_new` RENAME TO `recurring_transactions`")
            }
        }

        /**
         * v6 -> v7: memperbaiki transaksi yang terduplikasi.
         *
         * Versi 6 sempat memberi baris lama syncKey baru berawalan "t:legacy:<id>",
         * padahal dokumen cloud-nya sudah ada dengan id angka yang sama. Akibatnya
         * setiap transaksi lama punya dua dokumen (185 dan t:legacy:185) dan muncul
         * dobel di aplikasi. Migrasi ini mengembalikan kunci aslinya: "t:legacy:<id>"
         * menjadi "<id>".
         *
         * M3: kalau baris "<id>" sudah ada (diambil dari cloud), pemenangnya dipilih
         * lewat updatedAt terbesar, bukan buta-buta membuang baris tujuan. Data
         * duplikat murni (syncKey identik) dibersihkan lebih dulu supaya pembuatan
         * UNIQUE INDEX di akhir migrasi tidak pernah gagal karena data kotor.
         */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                repairLegacyKeys(database, "financial_records", "t:legacy:")
                repairLegacyKeys(database, "recurring_transactions", "t:legacy:")
            }
        }

        /**
         * v7 -> v8: indeks kolom panas (audit M1). Nama indeks harus persis sama
         * dengan default Room untuk @Index di [FinancialRecord], karena Room
         * memvalidasi skema hasil migrasi terhadap anotasi entity.
         */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_financial_records_isDeleted_date` " +
                        "ON `financial_records` (`isDeleted`, `date`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_financial_records_categoryId` " +
                        "ON `financial_records` (`categoryId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_financial_records_syncStatus` " +
                        "ON `financial_records` (`syncStatus`)"
                )
            }
        }

        /**
         * v8 -> v9: daftar kategori bawaan baru (21 kategori).
         *
         * Bukan migrasi skema, tapi data: baris bawaan lama yang masih utuh
         * diganti namanya (ID tetap, jadi transaksi/budget ikut), lalu kategori
         * bawaan yang belum ada ditambahkan. Baris yang sudah dihapus user tidak
         * dihidupkan lagi dan nama yang sudah ada tidak diduplikasi; aturannya
         * ada di [CategoryMigration.planDefaultUpgrade] supaya bisa diuji tanpa Room.
         */
        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                if (!tableExists(database, "categories")) return
                val now = System.currentTimeMillis()

                val existing = mutableListOf<Category>()
                database.query(
                    "SELECT `id`, `name`, `type`, `isDeleted`, `updatedAt`, `syncKey`, `syncStatus` FROM `categories`"
                ).use { c ->
                    while (c.moveToNext()) {
                        existing += Category(
                            id = c.getString(0),
                            name = c.getString(1),
                            type = c.getString(2),
                            isDeleted = c.getInt(3) != 0,
                            updatedAt = c.getLong(4),
                            syncKey = c.getString(5),
                            syncStatus = if (c.getInt(6) == 1) SyncStatus.PENDING else SyncStatus.SYNCED
                        )
                    }
                }

                val plan = CategoryMigration.planDefaultUpgrade(existing, now)
                plan.renames.forEach { category ->
                    database.execSQL(
                        "UPDATE `categories` SET `name` = ?, `updatedAt` = ?, `syncStatus` = 1 WHERE `id` = ?",
                        arrayOf<Any>(category.name, category.updatedAt, category.id)
                    )
                }
                plan.inserts.forEach { category ->
                    database.execSQL(
                        "INSERT OR IGNORE INTO `categories` " +
                            "(`id`, `name`, `type`, `isDeleted`, `updatedAt`, `syncKey`, `syncStatus`) " +
                            "VALUES (?, ?, ?, 0, ?, ?, 1)",
                        arrayOf<Any>(
                            category.id, category.name, category.type,
                            category.updatedAt, category.syncKey
                        )
                    )
                }
            }
        }

        /** Satu baris ringkas untuk keputusan dedupe saat migrasi. */
        private data class KeyRow(
            val id: Long,
            val key: String,
            val updatedAt: Long,
            val isDeleted: Long
        )

        private fun readKeyRows(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            table: String,
            where: String,
            args: Array<out Any?>
        ): List<KeyRow> {
            val rows = mutableListOf<KeyRow>()
            db.query("SELECT `id`, `syncKey`, `updatedAt`, `isDeleted` FROM `$table` $where", args).use { c ->
                while (c.moveToNext()) {
                    rows += KeyRow(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3))
                }
            }
            return rows
        }

        /** Pemenang: updatedAt terbesar; seri -> baris tidak terhapus; seri -> id terbesar. */
        private fun winnerOf(rows: List<KeyRow>): KeyRow? =
            rows.maxWithOrNull(compareBy({ it.updatedAt }, { if (it.isDeleted == 0L) 1 else 0 }, { it.id }))

        private fun deleteKeyRows(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String, ids: List<Long>) {
            if (ids.isEmpty()) return
            db.execSQL("DELETE FROM `$table` WHERE `id` IN (${ids.joinToString(",")})")
        }

        /**
         * Menamai ulang syncKey berawalan [prefix] menjadi bagian setelah prefix.
         *
         * Urutannya: (1) buang duplikat syncKey murni (kalau ada, dari lineage
         * yang indeks uniknya hilang), (2) selesaikan konflik "t:legacy:<id>" vs
         * "<id>" dengan membandingkan updatedAt — baris terbaru menang, seri penuh
         * dimenangkan baris lokal lama seperti perilaku migrasi sebelumnya,
         * (3) baru rename sisanya, (4) pastikan UNIQUE INDEX ada.
         */
        private fun repairLegacyKeys(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            table: String,
            prefix: String
        ) {
            if (!tableExists(db, table)) return
            val cols = columnsOf(db, table)
            if ("syncKey" !in cols || "updatedAt" !in cols || "isDeleted" !in cols) return

            // 1) syncKey identik: sisakan satu baris terbaik dulu supaya rename di
            //    langkah 3 dan UNIQUE INDEX di langkah 4 tidak pernah menabrak.
            val duplicateKeys = mutableListOf<String>()
            db.query("SELECT `syncKey` FROM `$table` GROUP BY `syncKey` HAVING COUNT(*) > 1").use { c ->
                while (c.moveToNext()) duplicateKeys += c.getString(0)
            }
            for (key in duplicateKeys) {
                val rows = readKeyRows(db, table, "WHERE `syncKey` = ?", arrayOf(key))
                val winner = winnerOf(rows) ?: continue
                deleteKeyRows(db, table, rows.filter { it.id != winner.id }.map { it.id })
            }

            // 2) Konflik kunci lama vs kunci tujuan: SIMPAN yang updatedAt-nya
            //    terbesar, jangan buang baris tujuan tanpa perbandingan.
            val legacyRows = readKeyRows(db, table, "WHERE `syncKey` LIKE ?", arrayOf("$prefix%"))
            for (legacy in legacyRows) {
                val destination = readKeyRows(
                    db, table, "WHERE `syncKey` = ?", arrayOf(legacy.key.removePrefix(prefix))
                ).firstOrNull { !it.key.startsWith(prefix) } ?: continue

                val destinationWins = destination.updatedAt > legacy.updatedAt ||
                    (destination.updatedAt == legacy.updatedAt && destination.isDeleted < legacy.isDeleted)
                if (destinationWins) {
                    deleteKeyRows(db, table, listOf(legacy.id))
                } else {
                    deleteKeyRows(db, table, listOf(destination.id))
                }
            }

            // 3) Sisa kunci lama memakai kunci aslinya. Kunci kosong dilewati karena
            //    bukan id dokumen yang sah.
            db.execSQL(
                """
                UPDATE `$table`
                SET `syncKey` = substr(`syncKey`, ${prefix.length + 1}),
                    `syncStatus` = 1
                WHERE `syncKey` LIKE '${prefix}%' AND length(`syncKey`) > ${prefix.length}
                """.trimIndent()
            )

            // 4) Unique index dipastikan ada setelah data bersih (M3).
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_${table}_syncKey` ON `$table` (`syncKey`)"
            )
        }

        /**
         * v5 -> v6: metadata sinkronisasi (syncKey unik, updatedAt, syncStatus),
         * soft delete untuk recurring, referensi kategori, dan tabel pendukung
         * (categories, category_budgets, app_settings).
         *
         * PENTING: ada dua lineage DB berbeda yang sama-sama versi 5. Yang di branch
         * main nominalnya sudah INTEGER (Long), sedangkan DB dari percobaan lama masih
         * REAL (Double) dan sudah punya sebagian kolom sync. Karena itu migrasi ini
         * bukan sekadar ALTER: bentuk tabelnya dibaca dulu lewat PRAGMA table_info,
         * lalu tabel dibangun ulang ke bentuk v6 dengan pemetaan kolom terbaik.
         * Nilai nominal dikonversi dengan CAST (1 sen, bukan pembulatan bebas), dan
         * baris lama diberi syncKey unik ('t:legacy:'||id), updatedAt = sekarang,
         * syncStatus = PENDING supaya terkirim sekali saat sinkronisasi pertama.
         */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()

                rebuildRecords(database, now)
                rebuildRecurring(database, now)
                rebuildCategories(database, now)
                rebuildBudgets(database, now)
                rebuildSettings(database, now)
            }
        }

        /** Nama kolom yang ada di sebuah tabel. */
        private fun columnsOf(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Set<String> {
            val names = mutableSetOf<String>()
            db.query("PRAGMA table_info(`$table`)").use { c ->
                val nameIndex = c.getColumnIndex("name")
                if (nameIndex >= 0) {
                    while (c.moveToNext()) names += c.getString(nameIndex)
                }
            }
            return names
        }

        private fun tableExists(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Boolean {
            var exists = false
            db.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf(table)
            ).use { c -> exists = c.moveToFirst() }
            return exists
        }

        private fun rebuildRecords(db: androidx.sqlite.db.SupportSQLiteDatabase, now: Long) {
            if (!tableExists(db, "financial_records")) return
            val cols = columnsOf(db, "financial_records")

            db.execSQL("DROP TABLE IF EXISTS `financial_records_new`")
            db.execSQL(
                """
                CREATE TABLE `financial_records_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `description` TEXT NOT NULL,
                    `amount` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `date` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `isDeleted` INTEGER NOT NULL,
                    `categoryId` TEXT NOT NULL DEFAULT '',
                    `updatedAt` INTEGER NOT NULL DEFAULT 0,
                    `syncKey` TEXT NOT NULL DEFAULT '',
                    `syncStatus` INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )

            val notes = if ("notes" in cols) "COALESCE(`notes`, '')" else "''"
            val isDeleted = if ("isDeleted" in cols) "COALESCE(`isDeleted`, 0)" else "0"
            val categoryId = if ("categoryId" in cols) "COALESCE(`categoryId`, '')" else "''"
            val updatedAt = if ("updatedAt" in cols) "CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE $now END" else "$now"
            // syncKey = nomor baris, yaitu identitas yang sudah dipakai dokumen cloud lama.
            // Kalau di sini diberi prefix baru, setiap transaksi lama akan ter-push
            // menjadi dokumen kedua (185 DAN t:legacy:185) sehingga muncul dobel di
            // aplikasi. Nomor baris memang dipakai sebagai kunci sinkron hanya untuk
            // data yang sudah ada sebelum v6; transaksi baru tetap memakai UUID
            // (SyncKeys.newTransactionKey).
            val syncKey = if ("syncKey" in cols) {
                "CASE WHEN `syncKey` <> '' THEN `syncKey` ELSE CAST(`id` AS TEXT) END"
            } else {
                "CAST(`id` AS TEXT)"
            }
            val syncStatus = if ("syncStatus" in cols) "CASE WHEN `syncStatus` IS NULL THEN 1 ELSE `syncStatus` END" else "1"

            db.execSQL(
                """
                INSERT INTO `financial_records_new`
                    (`id`, `description`, `amount`, `type`, `category`, `date`, `notes`, `isDeleted`, `categoryId`, `updatedAt`, `syncKey`, `syncStatus`)
                SELECT `id`,
                       COALESCE(`description`, ''),
                       CAST(`amount` AS INTEGER),
                       COALESCE(`type`, ''),
                       COALESCE(`category`, ''),
                       CAST(`date` AS INTEGER),
                       $notes,
                       $isDeleted,
                       $categoryId,
                       $updatedAt,
                       $syncKey,
                       $syncStatus
                FROM `financial_records`
                """.trimIndent()
            )

            db.execSQL("DROP TABLE `financial_records`")
            db.execSQL("ALTER TABLE `financial_records_new` RENAME TO `financial_records`")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_financial_records_syncKey` ON `financial_records` (`syncKey`)"
            )
        }

        private fun rebuildRecurring(db: androidx.sqlite.db.SupportSQLiteDatabase, now: Long) {
            if (!tableExists(db, "recurring_transactions")) return
            val cols = columnsOf(db, "recurring_transactions")

            db.execSQL("DROP TABLE IF EXISTS `recurring_transactions_new`")
            db.execSQL(
                """
                CREATE TABLE `recurring_transactions_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `description` TEXT NOT NULL,
                    `amount` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `dayOfMonth` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `isDeleted` INTEGER NOT NULL DEFAULT 0,
                    `lastRunDate` INTEGER,
                    `isActive` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL DEFAULT 0,
                    `syncKey` TEXT NOT NULL DEFAULT '',
                    `syncStatus` INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )

            val notes = if ("notes" in cols) "COALESCE(`notes`, '')" else "''"
            val isDeleted = if ("isDeleted" in cols) "COALESCE(`isDeleted`, 0)" else "0"
            val lastRunDate = if ("lastRunDate" in cols) "`lastRunDate`" else "NULL"
            val isActive = if ("isActive" in cols) "COALESCE(`isActive`, 1)" else "1"
            val updatedAt = if ("updatedAt" in cols) "CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE $now END" else "$now"
            val syncKey = if ("syncKey" in cols) {
                "CASE WHEN `syncKey` <> '' THEN `syncKey` ELSE CAST(`id` AS TEXT) END"
            } else {
                "CAST(`id` AS TEXT)"
            }
            val syncStatus = if ("syncStatus" in cols) "CASE WHEN `syncStatus` IS NULL THEN 1 ELSE `syncStatus` END" else "1"

            db.execSQL(
                """
                INSERT INTO `recurring_transactions_new`
                    (`id`, `description`, `amount`, `type`, `category`, `dayOfMonth`, `notes`, `isDeleted`, `lastRunDate`, `isActive`, `updatedAt`, `syncKey`, `syncStatus`)
                SELECT `id`,
                       COALESCE(`description`, ''),
                       CAST(`amount` AS INTEGER),
                       COALESCE(`type`, ''),
                       COALESCE(`category`, ''),
                       COALESCE(`dayOfMonth`, 1),
                       $notes,
                       $isDeleted,
                       $lastRunDate,
                       $isActive,
                       $updatedAt,
                       $syncKey,
                       $syncStatus
                FROM `recurring_transactions`
                """.trimIndent()
            )

            db.execSQL("DROP TABLE `recurring_transactions`")
            db.execSQL("ALTER TABLE `recurring_transactions_new` RENAME TO `recurring_transactions`")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_recurring_transactions_syncKey` ON `recurring_transactions` (`syncKey`)"
            )
        }

        /**
         * Tabel categories. Kalau sudah ada dari lineage lama, tetap dibangun ulang:
         * baris dengan syncKey kosong akan ditolak Firestore karena documentId kosong.
         */
        private fun rebuildCategories(db: androidx.sqlite.db.SupportSQLiteDatabase, now: Long) {
            if (!tableExists(db, "categories")) {
                db.execSQL(CREATE_CATEGORIES)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_type` ON `categories` (`type`)")
                return
            }
            val cols = columnsOf(db, "categories")

            db.execSQL("DROP TABLE IF EXISTS `categories_new`")
            db.execSQL(CREATE_CATEGORIES_NEW)
            val name = if ("name" in cols) "COALESCE(`name`, '')" else "''"
            val type = if ("type" in cols) "COALESCE(`type`, '')" else "''"
            val isDeleted = if ("isDeleted" in cols) "COALESCE(`isDeleted`, 0)" else "0"
            val updatedAt = if ("updatedAt" in cols) "CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE $now END" else "$now"
            val syncKey = if ("syncKey" in cols) "CASE WHEN `syncKey` <> '' THEN `syncKey` ELSE `id` END" else "`id`"
            val syncStatus = if ("syncStatus" in cols) "COALESCE(`syncStatus`, 1)" else "1"

            db.execSQL(
                """
                INSERT INTO `categories_new` (`id`, `name`, `type`, `isDeleted`, `updatedAt`, `syncKey`, `syncStatus`)
                SELECT `id`, $name, $type, $isDeleted, $updatedAt, $syncKey, $syncStatus FROM `categories`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `categories`")
            db.execSQL("ALTER TABLE `categories_new` RENAME TO `categories`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_type` ON `categories` (`type`)")
        }

        private fun rebuildBudgets(db: androidx.sqlite.db.SupportSQLiteDatabase, now: Long) {
            if (!tableExists(db, "category_budgets")) {
                db.execSQL(CREATE_BUDGETS)
                return
            }
            val cols = columnsOf(db, "category_budgets")

            db.execSQL("DROP TABLE IF EXISTS `category_budgets_new`")
            db.execSQL(CREATE_BUDGETS_NEW)
            val limit = if ("budgetLimit" in cols) "CAST(COALESCE(`budgetLimit`, 0) AS INTEGER)" else "0"
            val isDeleted = if ("isDeleted" in cols) "COALESCE(`isDeleted`, 0)" else "0"
            val updatedAt = if ("updatedAt" in cols) "CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE $now END" else "$now"
            val syncKey = if ("syncKey" in cols) "CASE WHEN `syncKey` <> '' THEN `syncKey` ELSE `categoryId` END" else "`categoryId`"
            val syncStatus = if ("syncStatus" in cols) "COALESCE(`syncStatus`, 1)" else "1"

            db.execSQL(
                """
                INSERT INTO `category_budgets_new` (`categoryId`, `budgetLimit`, `isDeleted`, `updatedAt`, `syncKey`, `syncStatus`)
                SELECT `categoryId`, $limit, $isDeleted, $updatedAt, $syncKey, $syncStatus FROM `category_budgets`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `category_budgets`")
            db.execSQL("ALTER TABLE `category_budgets_new` RENAME TO `category_budgets`")
        }

        private fun rebuildSettings(db: androidx.sqlite.db.SupportSQLiteDatabase, now: Long) {
            if (!tableExists(db, "app_settings")) {
                db.execSQL(CREATE_SETTINGS)
                return
            }
            val cols = columnsOf(db, "app_settings")

            db.execSQL("DROP TABLE IF EXISTS `app_settings_new`")
            db.execSQL(CREATE_SETTINGS_NEW)
            val valueText = if ("valueText" in cols) "`valueText`" else "NULL"
            // Lineage lama menyimpan angka Long di kolom bernama valueReal.
            val valueLong = when {
                "valueLong" in cols -> "`valueLong`"
                "valueReal" in cols -> "CAST(`valueReal` AS INTEGER)"
                else -> "NULL"
            }
            val valueBool = if ("valueBool" in cols) "`valueBool`" else "NULL"
            val updatedAt = if ("updatedAt" in cols) "CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE $now END" else "$now"
            val syncKey = if ("syncKey" in cols) "CASE WHEN `syncKey` <> '' THEN `syncKey` ELSE `key` END" else "`key`"
            val syncStatus = if ("syncStatus" in cols) "COALESCE(`syncStatus`, 1)" else "1"

            db.execSQL(
                """
                INSERT INTO `app_settings_new` (`key`, `valueText`, `valueLong`, `valueBool`, `updatedAt`, `syncKey`, `syncStatus`)
                SELECT `key`, $valueText, $valueLong, $valueBool, $updatedAt, $syncKey, $syncStatus FROM `app_settings`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `app_settings`")
            db.execSQL("ALTER TABLE `app_settings_new` RENAME TO `app_settings`")

            // Baris di luar allow-list dibuang di sini: kolom ini ikut dikirim apa adanya
            // ke Firestore, dan versi lama pernah menyimpan nilai non-angka di sini.
            SyncableSettings.LOCAL_ONLY_KEYS.forEach { key ->
                runCatching { db.execSQL("DELETE FROM `app_settings` WHERE `key` = ?", arrayOf<Any>(key)) }
            }
        }

        private const val CREATE_CATEGORIES =
            """
            CREATE TABLE IF NOT EXISTS `categories` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `isDeleted` INTEGER NOT NULL DEFAULT 0,
                `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `syncKey` TEXT NOT NULL DEFAULT '',
                `syncStatus` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`id`)
            )
            """

        private const val CREATE_CATEGORIES_NEW =
            """
            CREATE TABLE `categories_new` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `isDeleted` INTEGER NOT NULL DEFAULT 0,
                `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `syncKey` TEXT NOT NULL DEFAULT '',
                `syncStatus` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`id`)
            )
            """

        private const val CREATE_BUDGETS =
            """
            CREATE TABLE IF NOT EXISTS `category_budgets` (
                `categoryId` TEXT NOT NULL,
                `budgetLimit` INTEGER NOT NULL DEFAULT 0,
                `isDeleted` INTEGER NOT NULL DEFAULT 0,
                `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `syncKey` TEXT NOT NULL DEFAULT '',
                `syncStatus` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`categoryId`)
            )
            """

        private const val CREATE_BUDGETS_NEW =
            """
            CREATE TABLE `category_budgets_new` (
                `categoryId` TEXT NOT NULL,
                `budgetLimit` INTEGER NOT NULL DEFAULT 0,
                `isDeleted` INTEGER NOT NULL DEFAULT 0,
                `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `syncKey` TEXT NOT NULL DEFAULT '',
                `syncStatus` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`categoryId`)
            )
            """

        private const val CREATE_SETTINGS =
            """
            CREATE TABLE IF NOT EXISTS `app_settings` (
                `key` TEXT NOT NULL,
                `valueText` TEXT,
                `valueLong` INTEGER,
                `valueBool` INTEGER,
                `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `syncKey` TEXT NOT NULL DEFAULT '',
                `syncStatus` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`key`)
            )
            """

        private const val CREATE_SETTINGS_NEW =
            """
            CREATE TABLE `app_settings_new` (
                `key` TEXT NOT NULL,
                `valueText` TEXT,
                `valueLong` INTEGER,
                `valueBool` INTEGER,
                `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `syncKey` TEXT NOT NULL DEFAULT '',
                `syncStatus` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`key`)
            )
            """

        internal fun upgradePath() = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9
        )

        /** Open and migrate the staged copy before touching the active book. */
        internal fun verifyStagedRestore(context: Context, candidate: java.io.File, key: ByteArray) {
            require(candidate.isFile && candidate.parentFile?.canonicalFile ==
                java.io.File(context.cacheDir, "restore_unpack").canonicalFile)
            val copy = key.copyOf()
            try {
                val checkDb = Room.databaseBuilder(context.applicationContext,
                    AppDatabase::class.java, candidate.absolutePath)
                    .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(copy))
                    .addMigrations(*upgradePath())
                    .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
                    .build()
                try {
                    check(checkDb.openHelper.writableDatabase.version == 9) {
                        "Versi database hasil migrasi tidak sesuai."
                    }
                } finally {
                    checkDb.close()
                }
            } finally {
                copy.fill(0)
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return synchronized(this) {
                check(!restoreInProgress) { "Database sedang dipulihkan. Coba lagi setelah aplikasi dimulai ulang." }
                com.example.util.BackupHelper.recoverPendingRestore(context)
                INSTANCE?.let { return it }
                val passphraseBytes = com.example.util.DatabaseKeyManager.getOrCreatePassphrase(context)
                migratePlaintextToEncryptedIfNeeded(context, passphraseBytes)

                System.loadLibrary("sqlcipher")
                val factory = net.zetetic.database.sqlcipher.SupportOpenHelperFactory(passphraseBytes)

                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "financial_tracker_database"
                )
                // Single connection: avoid repeating SQLCipher startup for WAL readers.
                // Keep the full rollback journal and standard Room transaction executor.
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .openHelperFactory(factory)
                .addMigrations(*upgradePath())
                // Sengaja TIDAK memakai fallbackToDestructiveMigration(): kalau ada
                // versi DB tanpa migrasi, aplikasi harus error dengan jelas, bukan
                // diam-diam menghapus seluruh data keuangan pengguna.
                .build()
                INSTANCE = instance
                instance
            }
        }

        fun beginRestore() {
            synchronized(this) {
                check(!restoreInProgress) { "Pemulihan database lain sedang berlangsung." }
                restoreInProgress = true
                try {
                    INSTANCE?.close()
                    INSTANCE = null
                } catch (e: Exception) {
                    restoreInProgress = false
                    throw e
                }
            }
        }

        fun endRestore() {
            synchronized(this) {
                restoreInProgress = false
            }
        }

        internal fun migratePlaintextToEncryptedIfNeeded(
            context: Context,
            passphraseBytes: ByteArray,
            dbFile: java.io.File = context.getDatabasePath("financial_tracker_database")
        ) {
            val dbName = dbFile.name
            if (!dbFile.exists()) return

            val bytes = ByteArray(15)
            var isPlaintext = false
            try {
                java.io.FileInputStream(dbFile).use { fis ->
                    fis.read(bytes)
                }
                val header = String(bytes, Charsets.US_ASCII)
                if (header.startsWith("SQLite format 3")) {
                    isPlaintext = true
                }
            } catch (e: Exception) {
                // Diabaikan jika gagal membaca
            }

            if (!isPlaintext) {
                return
            }

            // File sementara diletakkan di direktori database (bukan cache) supaya
            // renameTo dijamin satu filesystem dan tidak bergantung izin direktori cache.
            val tempFile = java.io.File(dbFile.parentFile, "$dbName.pre_encrypt.tmp")
            if (tempFile.exists()) tempFile.delete()

            // Cadangan diletakkan di direktori yang sama dengan database asli supaya
            // renameTo dijamin satu filesystem. File asli TIDAK PERNAH dihapus langsung;
            // ia hanya dipindahkan, dan dikembalikan ke posisi semula bila penggantian gagal.
            val backupFile = java.io.File(dbFile.parentFile, "$dbName.pre_encrypt.bak")
            if (backupFile.exists()) backupFile.delete()

            try {
                System.loadLibrary("sqlcipher")

                // Konversi WAJIB memakai API buka yang sama dengan jalur runtime
                // (byte[] passphrase). Ekspor lewat ATTACH ... KEY x'<hex>' tidak dipakai:
                // SQLCipher memperlakukan bentuk itu sebagai raw key tanpa KDF, berbeda
                // dengan SupportOpenHelperFactory(byte[]) yang melewati PBKDF2, sehingga file hasil
                // ekspor tidak akan pernah bisa dibuka aplikasi.
                val encryptedDatabase = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                    tempFile.absolutePath,
                    passphraseBytes,
                    null,
                    net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE or
                        net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY,
                    null,
                    null
                )

                // Jumlah tabel & versi skema database asli, pembanding verifikasi di bawah.
                var originalTableCount = 0
                try {
                    // DB lama (masih plaintext) dibuka sebagai database terpasang.
                    encryptedDatabase.rawExecSQL(
                        "ATTACH DATABASE '${dbFile.absolutePath}' AS plain KEY ''"
                    )

                    val tabel = mutableListOf<Pair<String, String>>()
                    encryptedDatabase.rawQuery(
                        "SELECT name, sql FROM plain.sqlite_master " +
                            "WHERE type='table' AND name NOT LIKE 'sqlite_%' AND sql IS NOT NULL",
                        null
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            tabel += cursor.getString(0) to cursor.getString(1)
                        }
                    }
                    originalTableCount = tabel.size

                    val originalVersion = encryptedDatabase.rawQuery(
                        "PRAGMA plain.user_version",
                        null
                    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }

                    // Salin skema dan isi tabel apa adanya (kolom identik karena CREATE
                    // diambil dari database asli), lalu samakan versi skema supaya Room
                    // menjalankan migrasi 3->8 seperti biasa.
                    encryptedDatabase.beginTransaction()
                    try {
                        for ((nama, sql) in tabel) {
                            encryptedDatabase.execSQL(sql)
                            encryptedDatabase.execSQL(
                                "INSERT INTO main.\"$nama\" SELECT * FROM plain.\"$nama\""
                            )
                        }
                        encryptedDatabase.rawExecSQL("PRAGMA main.user_version = $originalVersion")
                        encryptedDatabase.setTransactionSuccessful()
                    } finally {
                        encryptedDatabase.endTransaction()
                    }

                    encryptedDatabase.rawExecSQL("DETACH DATABASE plain")
                } finally {
                    encryptedDatabase.close()
                }

                // Verifikasi file hasil ekspor lewat API yang sama seperti jalur runtime
                // (byte[] passphrase). Gagal membuka/membaca dianggap verifikasi gagal.
                val tempTableCount = try {
                    val verifyDatabase = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                        tempFile.absolutePath,
                        passphraseBytes,
                        null,
                        net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY,
                        null,
                        null
                    )
                    try {
                        countTables(verifyDatabase)
                    } finally {
                        verifyDatabase.close()
                    }
                } catch (e: Exception) {
                    com.example.util.SecureLog.e("AppDatabase", "Verifikasi file hasil konversi gagal dibuka: ${e.message}", e)
                    -1
                }

                if (tempTableCount < originalTableCount || tempTableCount <= 0) {
                    throw IllegalStateException(
                        "Konversi database ke bentuk terenkripsi gagal diverifikasi; database lama dipertahankan."
                    )
                }

                // Ganti file secara aman: asli -> .bak, temp -> asli, lalu .bak dihapus.
                if (!dbFile.renameTo(backupFile)) {
                    throw IllegalStateException(
                        "Gagal memindahkan database lama ke file cadangan; database lama dipertahankan."
                    )
                }
                if (!tempFile.renameTo(dbFile)) {
                    if (!backupFile.renameTo(dbFile)) {
                        throw IllegalStateException(
                            "Gagal memindahkan file database terenkripsi dan gagal memulihkan database lama " +
                                "dari cadangan (${backupFile.absolutePath})."
                        )
                    }
                    throw IllegalStateException("Gagal memindahkan file database terenkripsi; database lama dipulihkan.")
                }
                if (!backupFile.delete()) {
                    com.example.util.SecureLog.e(
                        "AppDatabase",
                        "Gagal menghapus salinan plaintext ${backupFile.absolutePath} setelah konversi."
                    )
                }

                // WAL/SHM milik database plaintext tidak boleh tertinggal: isinya tidak
                // cocok dengan file terenkripsi dan bisa membuat Room gagal membuka DB.
                listOf("-wal", "-shm").forEach { akhiran ->
                    val sisa = java.io.File(dbFile.absolutePath + akhiran)
                    if (sisa.exists() && !sisa.delete()) {
                        com.example.util.SecureLog.e(
                            "AppDatabase",
                            "Gagal menghapus berkas sisa ${sisa.absolutePath} setelah konversi."
                        )
                    }
                }
            } catch (e: Exception) {
                // Sengaja TIDAK ditelan: kalau konversi gagal, jalur buka Room berikutnya pasti
                // ikut gagal; lebih baik error terlihat daripada database kosong secara senyap.
                com.example.util.SecureLog.e("AppDatabase", "Gagal memigrasi database menjadi terenkripsi: ${e.message}", e)
                throw e
            } finally {
                // Hanya file temp yang boleh dihapus di sini. File asli maupun .bak tidak boleh
                // disentuh di jalur gagal agar data pengguna tetap utuh.
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
        }

        private fun countTables(database: net.zetetic.database.sqlcipher.SQLiteDatabase): Int {
            database.rawQuery("SELECT count(*) FROM sqlite_master WHERE type='table'", null).use { cursor ->
                return if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
        }

        fun resetDatabaseInstance() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }
    }
}
