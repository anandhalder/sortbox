package app.sortbox.sms.telephony

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage

/** Updates a sent message's row when the radio reports it sent, failed or delivered. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        when (intent.action) {
            ACTION_SENT ->
                if (resultCode == Activity.RESULT_OK) markSent(context, uri) else markFailed(context, uri)
            ACTION_DELIVERED -> markDelivery(context, uri, intent)
        }
    }

    private fun markSent(context: Context, uri: Uri) {
        // A long text is sent in parts; only move it out of the outbox if no part has failed.
        val values = ContentValues().apply { put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT) }
        context.contentResolver.update(
            uri,
            values,
            "${Telephony.Sms.TYPE} = ?",
            arrayOf(Telephony.Sms.MESSAGE_TYPE_OUTBOX.toString()),
        )
    }

    private fun markDelivery(context: Context, uri: Uri, intent: Intent) {
        val pdu = intent.getByteArrayExtra("pdu") ?: return
        val format = intent.getStringExtra("format")
        val tpStatus = SmsMessage.createFromPdu(pdu, format)?.status ?: return
        val status = if (format == "3gpp2") {
            // 3GPP2 error class sits in bits 8..9 (0 = OK, 2 = temporary, 3 = permanent).
            val errorClass = (tpStatus ushr 8) and 0x03
            when (errorClass) {
                0 -> Telephony.Sms.STATUS_COMPLETE
                2 -> Telephony.Sms.STATUS_PENDING
                else -> Telephony.Sms.STATUS_FAILED
            }
        } else {
            // GSM TP-Status: 0x00-0x1F delivered, 0x20-0x3F still trying, 0x40 and up failed.
            when {
                tpStatus < 0x20 -> Telephony.Sms.STATUS_COMPLETE
                tpStatus < 0x40 -> Telephony.Sms.STATUS_PENDING
                else -> Telephony.Sms.STATUS_FAILED
            }
        }
        val values = ContentValues().apply { put(Telephony.Sms.STATUS, status) }
        // Don't let a later part overwrite a STATUS_FAILED result with STATUS_COMPLETE.
        val where = if (status == Telephony.Sms.STATUS_COMPLETE) {
            "${Telephony.Sms.STATUS} != ?"
        } else {
            null
        }
        val args = if (where != null) arrayOf(Telephony.Sms.STATUS_FAILED.toString()) else null
        context.contentResolver.update(uri, values, where, args)
    }

    companion object {
        const val ACTION_SENT = "app.sortbox.sms.action.SMS_SENT"
        const val ACTION_DELIVERED = "app.sortbox.sms.action.SMS_DELIVERED"

        fun markFailed(context: Context, uri: Uri) {
            val values = ContentValues().apply {
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
                put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_FAILED)
            }
            context.contentResolver.update(uri, values, null, null)
        }
    }
}
