package uz.pat.kotib.sms

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import uz.pat.kotib.util.Prefs

/**
 * Tanlangan bank ilovalarining (Uzum, Kapitalbank, Click, Payme...) bildirishnomalarini o'qib,
 * to'lov bo'lsa harajat sifatida yozadi. Boshqa ilovalarning bildirishnomalariga tegmaydi.
 */
class BankNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val prefs = Prefs(this)
        if (pkg !in prefs.bankApps) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        val lines = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n").orEmpty()
        val body = listOf(title, text, lines).filter { it.isNotBlank() }.distinct().joinToString("\n")
        if (body.isBlank()) return

        val app = applicationContext
        scope.launch {
            val recognized = SmsParser.parse(body) != null
            try {
                ExpenseRecorder.handleText(app, "app:$pkg", body, System.currentTimeMillis(), notify = true, fromSms = false)
            } catch (_: Exception) {
            }
            prefs.logNotif(pkg, body, recognized)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
