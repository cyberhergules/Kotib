package uz.pat.kotib.util

import android.content.Context
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.DayMark
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * O'zbekiston bayramlari va Prezident farmonlari bilan ko'chirilgan dam olish kunlari.
 * 2026: PF-257 (24.12.2025) farmoni bo'yicha.
 * 2027: Mehnat kodeksidagi bayramlar; hayit sanalari taxminiy — farmon chiqqach yangilanadi.
 * Foydalanuvchi istalgan kunni qo'lda "dam" yoki "ish kuni" deb belgilab, buni o'zgartira oladi.
 */
object Holidays {
    data class H(
        val date: LocalDate,
        val name: String,
        /** true — dam olish kuni, false — ko'chirilgan ish kuni (masalan, shanba ishlanadi) */
        val off: Boolean = true,
        /** faqat 5 kunlik ish haftasidagilar uchun */
        val fiveDayOnly: Boolean = false,
        /** sanasi taxminiy */
        val approx: Boolean = false,
        /** dam olish kuniga to'g'ri kelsa, keyingi ish kuniga o'zi ko'chadi (MK 208-modda) */
        val autoMove: Boolean = false,
    )

    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    val list: List<H> = listOf(
        // ---------- 2026 (PF-257) ----------
        H(d(2026, 1, 1), "Yangi yil"),
        H(d(2026, 1, 2), "Qo'shimcha dam olish kuni"),
        H(d(2026, 3, 8), "Xotin-qizlar kuni"),
        H(d(2026, 3, 9), "Xotin-qizlar kuni (ko'chirilgan)", fiveDayOnly = true),
        H(d(2026, 3, 20), "Ramazon hayiti"),
        H(d(2026, 3, 21), "Navro'z"),
        H(d(2026, 3, 23), "Navro'z (ko'chirilgan)", fiveDayOnly = true),
        H(d(2026, 5, 9), "Xotira va qadrlash kuni"),
        H(d(2026, 5, 11), "Xotira va qadrlash kuni (ko'chirilgan)", fiveDayOnly = true),
        H(d(2026, 5, 27), "Qurbon hayiti"),
        H(d(2026, 5, 28), "Qo'shimcha dam olish kuni"),
        H(d(2026, 5, 29), "Qo'shimcha dam olish kuni"),
        H(d(2026, 8, 31), "Qo'shimcha dam olish kuni"),
        H(d(2026, 9, 1), "Mustaqillik kuni"),
        H(d(2026, 10, 1), "O'qituvchi va murabbiylar kuni"),
        H(d(2026, 12, 8), "Konstitutsiya kuni"),
        H(d(2026, 12, 12), "Ish kuni (dam olish 31-dekabrga ko'chirilgan)", off = false, fiveDayOnly = true),
        H(d(2026, 12, 31), "Yangi yil arafasi (ko'chirilgan dam olish)", fiveDayOnly = true),
        // ---------- 2027 (farmon hali e'lon qilinmagan) ----------
        H(d(2027, 1, 1), "Yangi yil", autoMove = true),
        H(d(2027, 3, 8), "Xotin-qizlar kuni", autoMove = true),
        H(d(2027, 3, 10), "Ramazon hayiti", approx = true),
        H(d(2027, 3, 21), "Navro'z", autoMove = true),
        H(d(2027, 5, 9), "Xotira va qadrlash kuni", autoMove = true),
        H(d(2027, 5, 17), "Qurbon hayiti", approx = true),
        H(d(2027, 9, 1), "Mustaqillik kuni", autoMove = true),
        H(d(2027, 10, 1), "O'qituvchi va murabbiylar kuni", autoMove = true),
        H(d(2027, 12, 8), "Konstitutsiya kuni", autoMove = true),
    )
}

/** Ish / dam olish kunlarini aniqlash uchun bir martalik "surat" */
class WorkCal(
    private val marks: Map<String, DayMark>,
    private val sixDay: Boolean,
) {
    private val weekend: Set<DayOfWeek> =
        if (sixDay) setOf(DayOfWeek.SUNDAY) else setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    private val holidays: Map<LocalDate, Holidays.H> = buildMap {
        Holidays.list.filter { !(it.fiveDayOnly && sixDay) }.forEach { put(it.date, it) }
        // Dam olish kuniga to'g'ri kelgan bayramni keyingi ish kuniga ko'chirish
        Holidays.list.filter { it.autoMove && it.date.dayOfWeek in weekend }.forEach { h ->
            var n = h.date.plusDays(1)
            while (n.dayOfWeek in weekend || containsKey(n)) n = n.plusDays(1)
            put(n, Holidays.H(n, h.name + " (ko'chirilgan)", approx = true))
        }
    }

    fun holiday(d: LocalDate): Holidays.H? = holidays[d]
    fun mark(d: LocalDate): DayMark? = marks[d.toString()]

    fun isOff(d: LocalDate): Boolean {
        marks[d.toString()]?.let { return it.type == DayMark.OFF }
        holidays[d]?.let { return it.off }
        return d.dayOfWeek in weekend
    }

    /** Kun holatining qisqa izohi */
    fun describe(d: LocalDate): String {
        val m = marks[d.toString()]
        if (m != null) {
            val base = if (m.type == DayMark.OFF) "Dam olish kuni (o'zingiz belgilagansiz)" else "Ish kuni (o'zingiz belgilagansiz)"
            return if (m.note.isNotBlank()) "$base — ${m.note}" else base
        }
        val h = holidays[d]
        if (h != null) return (if (h.off) "🎉 " else "💼 ") + h.name + (if (h.approx) " (taxminiy)" else "")
        return if (d.dayOfWeek in weekend) "Dam olish kuni" else "Ish kuni"
    }

    companion object {
        suspend fun load(ctx: Context): WorkCal {
            val marks = AppDb.get(ctx).dao().dayMarksNow().associateBy { it.date }
            return WorkCal(marks, Prefs(ctx).sixDayWeek)
        }
    }
}
