package uz.pat.kotib.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Expense
import uz.pat.kotib.data.MerchantRule
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.widget.KotibWidget

object ExpenseRecorder {

    /** SMS'ni tekshiradi va harajat bo'lsa bazaga yozadi. Yozilgan bo'lsa true. */
    suspend fun handleSms(ctx: Context, sender: String, body: String, timestamp: Long, notify: Boolean): Boolean =
        handleText(ctx, sender, body, timestamp, notify, fromSms = true)

    /** SMS yoki bank ilovasi bildirishnomasi matnini qayta ishlaydi */
    suspend fun handleText(
        ctx: Context,
        sender: String,
        body: String,
        timestamp: Long,
        notify: Boolean,
        fromSms: Boolean,
    ): Boolean {
        val prefs = Prefs(ctx)
        if (fromSms && !prefs.senderAllowed(sender)) return false
        val parsed = SmsParser.parse(body) ?: return false
        if (!prefs.cardAllowed(parsed.card)) return false
        // Chet el valyutasi (Visa / Mastercard) — so'mga o'giramiz
        var fxNote = ""
        val p = if (parsed.foreign != null && parsed.currency != "UZS") {
            val rate = uz.pat.kotib.util.Fx.rate(ctx, parsed.currency)
            if (rate <= 0) return false
            fxNote = uz.pat.kotib.util.Fx.symbol(parsed.currency) + String.format(java.util.Locale.US, "%.2f", parsed.foreign) +
                " · kurs " + String.format(java.util.Locale.US, "%,.0f", rate).replace(',', ' ')
            parsed.copy(amount = Math.round(parsed.foreign * rate))
        } else {
            parsed
        }

        val dao = AppDb.get(ctx).dao()
        val source = if (fromSms) "SMS" else "APP"
        // Shu to'lov boshqa manbadan (SMS <-> bank ilovasi) allaqachon yozilganmi?
        val similar = dao.findSimilar(p.amount, p.isIncome, timestamp - 5 * 60_000L, timestamp + 5 * 60_000L)
        if (similar != null && similar.source in setOf("SMS", "APP") && similar.source != source) return false

        val rule = if (!p.isIncome) {
            dao.ruleFor(p.merchant) ?: Categorizer.guess(p.merchant)?.let { g ->
                Categorizer.ensure(ctx, g)
                MerchantRule(p.merchant, g)
            }
        } else {
            null
        }
        val key = "$sender|${body.trim().hashCode()}|${body.length}"
        val id = dao.insertExpense(
            Expense(
                amount = p.amount,
                isIncome = p.isIncome,
                category = rule?.category,
                merchant = p.merchant,
                card = p.card,
                source = source,
                rawText = body,
                timestamp = timestamp,
                smsKey = key,
                note = fxNote,
            ),
        )
        if (id <= 0) return false // bu SMS allaqachon yozilgan
        KotibWidget.refresh(ctx)
        if (notify) {
            val quick = dao.categoriesNow()
            Notifier.expense(ctx, id, p, rule?.category, quick, prefs.cardLabel(p.card))
        }
        return true
    }

    /** Kategoriya tanlash. remember=true bo'lsa, shu do'kon keyingi safar o'zi shu kategoriyaga tushadi. */
    suspend fun assignCategory(ctx: Context, expenseId: Long, category: String, remember: Boolean) {
        val dao = AppDb.get(ctx).dao()
        val e = dao.expense(expenseId) ?: return
        dao.setCategory(expenseId, category)
        if (remember && e.merchant.isNotBlank() && !Categorizer.isGeneric(e.merchant) && !e.isIncome) {
            dao.upsertRule(MerchantRule(e.merchant, category))
            dao.categorizeMerchant(e.merchant, category)
        }
        KotibWidget.refresh(ctx)
    }

    /** Telefondagi eski SMS'lardan oxirgi [days] kunlik harajatlarni import qiladi. */
    suspend fun importInbox(ctx: Context, days: Int): Int {
        if (!Perms.sms(ctx)) return 0
        val since = System.currentTimeMillis() - days * 86_400_000L
        var count = 0
        val cursor = ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(since.toString()),
            "${Telephony.Sms.DATE} ASC",
        ) ?: return 0
        cursor.use { c ->
            while (c.moveToNext()) {
                val sender = c.getString(0) ?: ""
                val body = c.getString(1) ?: ""
                val date = c.getLong(2)
                if (handleSms(ctx, sender, body, date, notify = false)) count++
            }
        }
        return count
    }
}

/** Yangi SMS kelganda ishga tushadi */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (msgs.isNullOrEmpty()) return
        val sender = msgs[0].originatingAddress ?: ""
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val ts = System.currentTimeMillis()
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ExpenseRecorder.handleSms(app, sender, body, ts, notify = true)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Bildirishnomadagi tezkor kategoriya tugmasi */
class CategoryActionReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_ID = "expense_id"
        const val EXTRA_CAT = "category"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val cat = intent.getStringExtra(EXTRA_CAT) ?: return
        if (id <= 0) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ExpenseRecorder.assignCategory(app, id, cat, remember = true)
                Notifier.cancel(app, Notifier.expenseNotifId(id))
            } finally {
                pending.finish()
            }
        }
    }
}
