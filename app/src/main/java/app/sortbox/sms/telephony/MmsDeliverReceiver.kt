package app.sortbox.sms.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.sortbox.core.mms.MmsPdu
import app.sortbox.core.mms.MmsType

/**
 * Receives the carrier's "you have an MMS" WAP push. As the default SMS app we have to fetch
 * the message ourselves; [MmsTransport] downloads it and stores it in the system provider.
 */
class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val data = intent.getByteArrayExtra("data") ?: return
        val sub = intent.getIntExtra("subscription", -1).takeIf { it >= 0 }
        val appContext = context.applicationContext
        val pending = goAsync()
        MmsTransport.launch {
            try {
                val pdu = MmsPdu.parse(data)
                if (pdu.type == MmsType.NOTIFICATION_IND) {
                    MmsTransport.download(appContext, pdu, sub)
                }
            } catch (e: Exception) {
                Log.w("MmsDeliver", "Bad WAP push", e)
            } finally {
                pending.finish()
            }
        }
    }
}
