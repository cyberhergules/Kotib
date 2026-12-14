package uz.pat.kotib.data

import androidx.room.ColumnInfo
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
    /** Notion sahifasi (kompyuter bilan sinxronlash) */
    val notionId: String? = null,
    /** Oxirgi o'zgarish (SQLite trigger o'zi qo'yadi) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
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
    /** Jami soat (to'liq kun + soatbay) */
    val hours: Double,
    /** Faqat o'zingiz uchun (buxgalterga yuborilmaydi) */
    val amount: Long = 0,
    val note: String = "",
    /** Полный день (masalan 9:00–18:00) */
    @ColumnInfo(defaultValue = "0") val fullDay: Boolean = false,
    /** По часу: boshlanish va tugash, "HH:mm" (tugash ertasi kunga o'tishi mumkin) */
    val startTime: String? = null,
    val endTime: String? = null,
    /** Notion sahifasi (kompyuter bilan sinxronlash) */
    val notionId: String? = null,
    /** Oxirgi o'zgarish (SQLite trigger o'zi qo'yadi) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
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
    /** Dam olish va bayram kunlari chalinmaydi */
    @ColumnInfo(defaultValue = "1") val skipOffDays: Boolean = true,
)

data class CatSum(val category: String?, val total: Long)

/**
 * Qarz yozuvi. kind: LENT (qarz berdim), BORROWED (qarz oldim),
 * GOT_BACK (menga qaytardi), PAID_BACK (men qaytardim)
 */
@Entity(tableName = "debts")
data class Debt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val amount: Long,
    val kind: String,
    val timestamp: Long = System.currentTimeMillis(),
    val note: String = "",
    /** Notion sahifasi (kompyuter bilan sinxronlash) */
    val notionId: String? = null,
    /** Oxirgi o'zgarish (SQLite trigger o'zi qo'yadi) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

object DebtKind {
    const val LENT = "LENT"
    const val BORROWED = "BORROWED"
    const val GOT_BACK = "GOT_BACK"
    const val PAID_BACK = "PAID_BACK"

    fun title(kind: String): String = when (kind) {
        LENT -> "Qarz berdim"
        BORROWED -> "Qarz oldim"
        GOT_BACK -> "Qaytarib berdi"
        PAID_BACK -> "Qaytarib berdim"
        else -> kind
    }
}

/** Musbat — u menga qarzdor, manfiy — men unga qarzdorman */
fun Debt.signed(): Long = when (kind) {
    DebtKind.LENT -> amount
    DebtKind.GOT_BACK -> -amount
    DebtKind.BORROWED -> -amount
    DebtKind.PAID_BACK -> amount
    else -> 0L
}

/** Ish vaqtidagi yo'l harajati (taksi), kompensatsiya uchun */
@Entity(tableName = "work_trips")
data class WorkTrip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val amount: Long,
    val route: String = "",
    val note: String = "",
    /** Skrinshot fayllari yo'llari, har biri yangi qatorda */
    val images: String = "",
    val compensated: Boolean = false,
    val compensatedAt: Long? = null,
    /** Harajatlar ro'yxatidagi bog'langan yozuv */
    val expenseId: Long? = null,
    /** Notion sahifasi (kompyuter bilan sinxronlash) */
    val notionId: String? = null,
    /** Oxirgi o'zgarish (SQLite trigger o'zi qo'yadi) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /** Notion'ga yuklangan rasmlar ro'yxati (images bilan bir xil bo'lsa — qayta yuklanmaydi) */
    @ColumnInfo(defaultValue = "''") val imagesSynced: String = "",
)

fun WorkTrip.imageList(): List<String> = images.split('\n').filter { it.isNotBlank() }


/** Oddiy vazifa. date = "yyyy-MM-dd" (null — sanasiz), time = "HH:mm" (eslatma uchun) */
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String? = null,
    val time: String? = null,
    val title: String,
    val note: String = "",
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Kelajakda Notion bilan sinxronlash uchun */
    val notionId: String? = null,
    /** 0 — oddiy, 1 — o'rta, 2 — muhim */
    @ColumnInfo(defaultValue = "0") val priority: Int = 0,
    /** Teg: "Ish", "Oila", "Shaxsiy"... */
    @ColumnInfo(defaultValue = "''") val project: String = "",
    /** "", DAILY, WEEKLY, MONTHLY, WORKDAYS */
    @ColumnInfo(defaultValue = "''") val repeat: String = "",
    /** Oxirgi o'zgarish vaqti (Notion sinxronlash uchun) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /** Biriktirilgan rasm/video/ovoz fayllari (ilova papkasida), har biri yangi qatorda */
    @ColumnInfo(defaultValue = "''") val files: String = "",
    /** Notion'ga yuklangan fayllar ro'yxati (files bilan bir xil bo'lsa — qayta yuklanmaydi) */
    @ColumnInfo(defaultValue = "''") val filesSynced: String = "",
    /** Alohida eslatma vaqti "HH:mm" (masalan uchrashuv 10:00, eslatma 9:00). null — time'da eslatiladi */
    val remind: String? = null,
)

/** Kunni qo'lda belgilash: type = OFF (dam) yoki WORK (ish kuni) */
@Entity(tableName = "day_marks")
data class DayMark(
    @PrimaryKey val date: String,
    val type: String,
    val note: String = "",
) {
    companion object {
        const val OFF = "OFF"
        const val WORK = "WORK"
    }
}


/** Har kungi odat (masalan: "onamga tel"). Har kuni alohida belgilanadi. */
@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** "DAILY" — har kuni, "WORKDAYS" — faqat ish kunlari */
    val repeat: String = "DAILY",
    /** Eslatma vaqti "HH:mm" yoki null */
    val time: String? = null,
    /** Shu sanadan boshlab hisoblanadi (yyyy-MM-dd) */
    val startDate: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** O'chirilgan (tarixi saqlanadi) */
    val archived: Boolean = false,
    /** Notion sahifasi (kompyuter bilan sinxronlash) */
    val notionId: String? = null,
    /** Oxirgi o'zgarish (SQLite trigger o'zi qo'yadi) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

/** Odat shu kuni bajarilgan (yozuv bo'lsa — bajarilgan) */
@Entity(tableName = "habit_checks", primaryKeys = ["habitId", "date"])
data class HabitCheck(
    val habitId: Long,
    val date: String,
    val at: Long = System.currentTimeMillis(),
    /** Notion sahifasi (kompyuter bilan sinxronlash) */
    val notionId: String? = null,
    /** Oxirgi o'zgarish (SQLite trigger o'zi qo'yadi) */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

/**
 * Ovozli buyruq: "ertaga 10:00 da uchrashuv", "yo'l haqqi 35 ming".
 * Avval yozib olinadi, internet bo'lganda tushunib vazifa yoki harajatga aylantiriladi.
 */
@Entity(tableName = "voice_notes")
data class VoiceNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    /** "task" yoki "money" — qaysi oynadan aytilgani */
    val mode: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** PENDING — kutmoqda, DONE — qo'shildi, FAILED — tushunilmadi */
    val status: String = PENDING,
    @ColumnInfo(defaultValue = "''") val transcript: String = "",
    /** Nima qo'shilgani: "Vazifa: Uchrashuv · ertaga 10:00" */
    @ColumnInfo(defaultValue = "''") val result: String = "",
    @ColumnInfo(defaultValue = "''") val error: String = "",
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
) {
    companion object {
        const val PENDING = "PENDING"
        const val DONE = "DONE"
        const val FAILED = "FAILED"
    }
}

/** Manzillarim: uy, ish, obyektlar */
@Entity(tableName = "saved_places")
data class SavedPlace(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** HOME, WORK, SITE, OTHER */
    val kind: String = "SITE",
    val lat: Double,
    val lng: Double,
    /** Shu radius ichida bo'lsam — "shu yerda bo'ldim" (1 km) */
    @ColumnInfo(defaultValue = "150") val radius: Int = 1000,
    val createdAt: Long = System.currentTimeMillis(),
    /** Oxirgi marta shu atrofda bo'lgan vaqtim (ms), 0 — hali bo'lmaganman */
    @ColumnInfo(defaultValue = "0") val lastSeen: Long = 0,
)

/** Qayerda bo'lganim: bir joyda turgan vaqt bitta yozuv (kelgan — ketgan) */
@Entity(tableName = "visits", indices = [Index(value = ["start"])])
data class Visit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val placeId: Long? = null,
    /** Manzil nomi yoki tuman/shahar */
    val label: String,
    val lat: Double,
    val lng: Double,
    val start: Long,
    val end: Long,
)

/** Telefonda o'chirilgan, Notion'da ham arxivlanishi kerak bo'lgan sahifalar (trigger to'ldiradi) */
@Entity(tableName = "sync_deleted")
data class SyncDeleted(@PrimaryKey val notionId: String)
