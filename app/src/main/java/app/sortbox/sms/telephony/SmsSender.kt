package app.sortbox.sms.telephony

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log

/**
 * Sends a text and records it in the system provider, the way every default SMS app must.
 *
 * The message is written to the outbox first, so it shows in the conversation straight away as
 * "Sending…". [SmsStatusReceiver] then moves it to Sent or Failed when the radio reports back,
 * and records the delivery report if the network sends one.
 */
class SmsSender(private val context: Context) {

    /** Returns the provider URI of the new message, or null if it couldn't be stored. */
    /** [subscriptionId] picks the SIM on dual-SIM phones; null uses the default SMS SIM. */
    fun send(address: String, body: String, subscriptionId: Int? = null): Uri? {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
            put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
            if (subscriptionId != null) put(Telephony.Sms.SUBSCRIPTION_ID, subscriptionId)
        }
        val uri = context.contentResolver.insert(Telephony.Sms.Outbox.CONTENT_URI, values) ?: return null

        try {
            val sms = smsManager(subscriptionId)
            val parts = sms.divideMessage(body)
            val sent = ArrayList<PendingIntent>(parts.size)
            val delivered = ArrayList<PendingIntent>(parts.size)
            parts.indices.forEach { part ->
                sent += statusIntent(SmsStatusReceiver.ACTION_SENT, uri, part)
                delivered += statusIntent(SmsStatusReceiver.ACTION_DELIVERED, uri, part)
            }
            if (parts.size == 1) {
                sms.sendTextMessage(address, null, body, sent[0], delivered[0])
            } else {
                sms.sendMultipartTextMessage(address, null, parts, sent, delivered)
            }
        } catch (e: Exception) {
            // No SIM, airplane mode, invalid address and the like: show it as failed so the
            // user can retry, rather than leaving it stuck as "Sending…".
            Log.w(TAG, "Sending SMS failed", e)
            SmsStatusReceiver.markFailed(context, uri)
        }
        return uri
    }

    private fun statusIntent(action: String, messageUri: Uri, part: Int): PendingIntent {
        val intent = Intent(action, messageUri, context, SmsStatusReceiver::class.java)
        val mutability = if (action == SmsStatusReceiver.ACTION_DELIVERED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else if (action == SmsStatusReceiver.ACTION_DELIVERED) {
            0
        } else {
            PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(
            context,
            part,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutability,
        )
    }

    private fun smsManager(subscriptionId: Int?): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subscriptionId != null) base.createForSubscriptionId(subscriptionId) else base
        } else if (subscriptionId != null) {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }

    private companion object {
        const val TAG = "SmsSender"
    }
}
