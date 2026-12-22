package app.sortbox.sms.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import app.sortbox.sms.SortboxApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Required of every default SMS app: the system delivers incoming texts here instead of to the
 * stock app, and we must write them into the system SMS provider ourselves (Android does this
 * for us automatically only for the previous default; once we are default, it is on us).
 */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val address = messages[0].originatingAddress ?: return
        val body = messages.joinToString("") { it.messageBody ?: "" }
        val timestamp = messages[0].timestampMillis

        val pendingResult = goAsync()
        val app = context.applicationContext as SortboxApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.messageRepository().recordIncomingSms(address, body, timestamp)
            } catch (e: Exception) {
                Log.w("SmsDeliverReceiver", "Failed to record incoming SMS", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
