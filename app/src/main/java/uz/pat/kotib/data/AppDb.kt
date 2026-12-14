package uz.pat.kotib.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val DEFAULT_CATEGORIES = listOf(
    "Oziq-ovqat" to "🛒",
    "Yo'l haqqi" to "🚕",
    "Oila uchun" to "👨‍👩‍👧",
    "Game club" to "🎮",
    "Kafe/restoran" to "🍽",
    "Uy-joy va kommunal" to "🏠",
    "Aloqa va internet" to "📱",
    "Kiyim" to "👕",
    "Sog'liq" to "💊",
    "Ko'ngilochar" to "🎬",
    "Obunalar" to "🔁",
    "Ish/biznes" to "💼",
    "O'tkazma" to "↔",
    "Boshqa" to "📦",
)

@Database(
    entities = [
        Expense::class, Category::class, MerchantRule::class, AppLimit::class,
        PlaceReminder::class, WorkDay::class, Alarm::class, Debt::class, WorkTrip::class,
        Task::class, DayMark::class, Habit::class, HabitCheck::class, SyncDeleted::class, VoiceNote::class, SavedPlace::class, Visit::class,
    ],
    version = 13,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): KotibDao

    companion object {
        @Volatile
        private var instance: AppDb? = null

        private const val NOW_MS = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"

        /** Sinxronlash uchun: o'zgargan qatorga vaqt qo'yish, o'chirilganini navbatga yozish */
        fun createSyncTriggers(db: SupportSQLiteDatabase) {
            val tables = listOf(
                "expenses" to "id = NEW.id",
                "debts" to "id = NEW.id",
                "work_days" to "date = NEW.date",
                "habits" to "id = NEW.id",
                "habit_checks" to "habitId = NEW.habitId AND date = NEW.date",
                "work_trips" to "id = NEW.id",
            )
            for ((t, pk) in tables) {
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS kt_${t}_ins AFTER INSERT ON `$t` WHEN NEW.updatedAt = 0 " +
                        "BEGIN UPDATE `$t` SET updatedAt = $NOW_MS WHERE $pk; END",
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS kt_${t}_upd AFTER UPDATE ON `$t` WHEN NEW.updatedAt = OLD.updatedAt " +
                        "BEGIN UPDATE `$t` SET updatedAt = $NOW_MS, notionId = COALESCE(NEW.notionId, OLD.notionId) WHERE $pk; END",
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS kt_${t}_del AFTER DELETE ON `$t` WHEN OLD.notionId IS NOT NULL " +
                        "BEGIN INSERT OR IGNORE INTO sync_deleted(notionId) VALUES (OLD.notionId); END",
                )
            }
        }

        private val seed = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createSyncTriggers(db)
                DEFAULT_CATEGORIES.forEachIndexed { i, (name, emoji) ->
                    db.execSQL(
                        "INSERT INTO categories(name, emoji, sortOrder) VALUES(?, ?, ?)",
                        arrayOf<Any>(name, emoji, i),
                    )
                }
            }
        }

        /** v1 -> v2: qarzlar, ish yo'li jadvallari va "Oila uchun" kategoriyasi */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `debts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`person` TEXT NOT NULL, `amount` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, `note` TEXT NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `work_trips` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, `amount` INTEGER NOT NULL, `route` TEXT NOT NULL, " +
                        "`note` TEXT NOT NULL, `images` TEXT NOT NULL, `compensated` INTEGER NOT NULL, " +
                        "`compensatedAt` INTEGER, `expenseId` INTEGER)",
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO categories(name, emoji, sortOrder) VALUES(?, ?, ?)",
                    arrayOf<Any>("Oila uchun", "👨‍👩‍👧", 2),
                )
            }
        }

        /** v2 -> v3: vazifalar, dam olish belgilari, budilnikda "bayramda jim" */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT, `time` TEXT, `title` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                        "`done` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `notionId` TEXT)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `day_marks` (`date` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                        "`note` TEXT NOT NULL, PRIMARY KEY(`date`))",
                )
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `skipOffDays` INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** v3 -> v4: vazifalarga muhimlik, teg va takrorlash */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `priority` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `project` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `repeat` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v4 -> v5: qo'shimcha ish — to'liq kun va soatbay oraliq */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `work_days` ADD COLUMN `fullDay` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `work_days` ADD COLUMN `startTime` TEXT")
                db.execSQL("ALTER TABLE `work_days` ADD COLUMN `endTime` TEXT")
                db.execSQL("UPDATE `work_days` SET `fullDay` = 1 WHERE `hours` >= 8")
            }
        }

        /** v5 -> v6: vazifalarda o'zgarish vaqti (Notion) */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v6 -> v7: har kungi odatlar */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `habits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `repeat` TEXT NOT NULL, `time` TEXT, `startDate` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `archived` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `habit_checks` (`habitId` INTEGER NOT NULL, `date` TEXT NOT NULL, " +
                        "`at` INTEGER NOT NULL, PRIMARY KEY(`habitId`, `date`))",
                )
            }
        }

        /** v7 -> v8: harajat, qarz, qo'shimcha ish va odatlar ham Notion orqali kompyuter bilan */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (t in listOf("expenses", "debts", "work_days", "habits", "habit_checks")) {
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `notionId` TEXT")
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL("CREATE TABLE IF NOT EXISTS `sync_deleted` (`notionId` TEXT NOT NULL, PRIMARY KEY(`notionId`))")
                createSyncTriggers(db)
            }
        }

        /** v8 -> v9: ish yo'li (taksi) skrinshotlari ham kompyuterga */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `work_trips` ADD COLUMN `notionId` TEXT")
                db.execSQL("ALTER TABLE `work_trips` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `work_trips` ADD COLUMN `imagesSynced` TEXT NOT NULL DEFAULT ''")
                createSyncTriggers(db)
            }
        }

        /** v9 -> v10: vazifaga rasm/video/ovoz biriktirish */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `files` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `filesSynced` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v10 -> v11: ovozli buyruqlar navbati, vazifaning alohida eslatma vaqti */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `voice_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`path` TEXT NOT NULL, `mode` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                        "`transcript` TEXT NOT NULL DEFAULT '', `result` TEXT NOT NULL DEFAULT '', " +
                        "`error` TEXT NOT NULL DEFAULT '', `attempts` INTEGER NOT NULL DEFAULT 0)",
                )
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `remind` TEXT")
            }
        }

        /** v11 -> v12: manzillar va yurgan joylar tarixi */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_places` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `lat` REAL NOT NULL, `lng` REAL NOT NULL, `radius` INTEGER NOT NULL DEFAULT 150, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `visits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `placeId` INTEGER, `label` TEXT NOT NULL, " +
                        "`lat` REAL NOT NULL, `lng` REAL NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_visits_start` ON `visits` (`start`)")
            }
        }

        /** v12 -> v13: manzilda oxirgi bo'lgan vaqt; radius 1 km */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `saved_places` ADD COLUMN `lastSeen` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `saved_places` SET `radius` = 1000")
                // Mavjud tarixdan to'ldiramiz (~1 km atrofi)
                db.execSQL(
                    "UPDATE `saved_places` SET `lastSeen` = COALESCE((SELECT MAX(v.`end`) FROM `visits` v " +
                        "WHERE ABS(v.`lat` - `saved_places`.`lat`) < 0.009 AND ABS(v.`lng` - `saved_places`.`lng`) < 0.012), 0)",
                )
            }
        }

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "kotib.db")
                .addCallback(seed)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                .build()
                .also { instance = it }
        }
    }
}
