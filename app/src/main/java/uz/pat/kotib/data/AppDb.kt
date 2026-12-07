package uz.pat.kotib.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

val DEFAULT_CATEGORIES = listOf(
    "Oziq-ovqat" to "🛒",
    "Yo'l haqqi" to "🚕",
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
        PlaceReminder::class, WorkDay::class, Alarm::class,
    ],
    version = 1,
    exportSchema = false,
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

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "kotib.db")
                .addCallback(seed)
                .build()
                .also { instance = it }
        }
    }
}
