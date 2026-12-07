package uz.pat.kotib.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Bitta harajat yoki kirim. amount — so'mda (tiyinsiz). */
@Entity(tableName = "expenses", indices = [Index(value = ["smsKey"], unique = true)])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Long,
    val isIncome: Boolean = false,
    val category: String? = null,
    val merchant: String = "",
    /** Karta oxirgi 4 raqami, yoki "NAQD" */
    val card: String? = null,
    /** "SMS" yoki "MANUAL" */
    val source: String = "MANUAL",
    val rawText: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val note: String = "",
    /** Bir SMS ikki marta yozilmasligi uchun */
    val smsKey: String? = null,
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey val name: String,
    val emoji: String,
    val sortOrder: Int = 100,
)

/** "Shu do'kon -> shu kategoriya" qoidasi: keyingi safar o'zi tanlanadi */
@Entity(tableName = "merchant_rules")
data class MerchantRule(
    @PrimaryKey val merchant: String,
    val category: String,
)

@Entity(tableName = "app_limits")
data class AppLimit(
    @PrimaryKey val packageName: String,
    val label: String,
    val minutesPerDay: Int,
    /** true — bloklaydi, false — faqat ogohlantiradi */
    val block: Boolean,
)

@Entity(tableName = "place_reminders")
data class PlaceReminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val lat: Double,
    val lng: Double,
    val radius: Float = 150f,
    val active: Boolean = true,
)

/** Qo'shimcha ishlangan kun. date = "yyyy-MM-dd" */
@Entity(tableName = "work_days")
data class WorkDay(
    @PrimaryKey val date: String,
    val hours: Double,
    val amount: Long = 0,
    val note: String = "",
)

/** days — bitmask: Du=1, Se=2, Ch=4, Pa=8, Ju=16, Sh=32, Ya=64. 0 = bir martalik */
@Entity(tableName = "alarms")
data class Alarm(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hour: Int,
    val minute: Int,
    val days: Int = 0,
    val label: String = "",
    val enabled: Boolean = true,
)

data class CatSum(val category: String?, val total: Long)
