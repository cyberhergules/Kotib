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
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): KotibDao

    companion object {
        @Volatile
        private var instance: AppDb? = null

        private val seed = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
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

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "kotib.db")
                .addCallback(seed)
                .addMigrations(MIGRATION_1_2)
                .build()
                .also { instance = it }
        }
    }
}
