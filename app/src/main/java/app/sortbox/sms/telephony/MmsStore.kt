package app.sortbox.sms.telephony

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import app.sortbox.core.mms.MmsMessage
import app.sortbox.core.mms.MmsPart

/** A picture or other file in an MMS, readable through the system provider. */
data class Attachment(val uri: Uri, val mimeType: String)

/**
 * Reads and writes MMS in the system provider. As the default SMS app we must store every
 * MMS we download or send ourselves; the system does not.
 */
class MmsStore(private val context: Context) {
    private val resolver get() = context.contentResolver

    /** Stores a downloaded message in the inbox. Returns its thread id, or null on failure. */
    fun insertIncoming(message: MmsMessage, ownNumbers: Set<String>, subscriptionId: Int?): Long? {
        val from = message.from ?: return null
        val others = (message.to + message.cc).filterNot { isOwn(it, ownNumbers) }
        val recipients = (listOf(from) + if (message.to.size + message.cc.size > 1) others else emptyList()).distinct()
        val threadId = Telephony.Threads.getOrCreateThreadId(context, recipients.toSet())
        val nowSeconds = System.currentTimeMillis() / 1000
        val values = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, nowSeconds)
            put(Telephony.Mms.DATE_SENT, message.date ?: nowSeconds)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
            put(Telephony.Mms.READ, 0)
            put(Telephony.Mms.SEEN, 0)
            put(Telephony.Mms.MESSAGE_TYPE, MESSAGE_TYPE_RETRIEVE_CONF)
            put(Telephony.Mms.MMS_VERSION, MMS_VERSION_1_2)
            put(Telephony.Mms.CONTENT_TYPE, message.contentType)
            message.subject?.let { put(Telephony.Mms.SUBJECT, it); put(Telephony.Mms.SUBJECT_CHARSET, UTF8) }
            message.transactionId?.let { put(Telephony.Mms.TRANSACTION_ID, it) }
            message.messageId?.let { put(Telephony.Mms.MESSAGE_ID, it) }
            put(Telephony.Mms.TEXT_ONLY, if (message.parts.all { it.isText }) 1 else 0)
            if (subscriptionId != null) put(Telephony.Mms.SUBSCRIPTION_ID, subscriptionId)
        }
        val uri = resolver.insert(Telephony.Mms.Inbox.CONTENT_URI, values) ?: return null
        val id = uri.lastPathSegment ?: run { resolver.delete(uri, null, null); return null }
        try {
            insertParts(id, message.parts)
            insertAddress(id, from, ADDR_FROM)
            message.to.forEach { insertAddress(id, it, ADDR_TO) }
            message.cc.forEach { insertAddress(id, it, ADDR_CC) }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return threadId
    }

    /** Stores a message we're about to send, in the outbox. */
    fun insertOutgoing(threadId: Long, recipients: List<String>, parts: List<MmsPart>, subscriptionId: Int?): Uri? {
        val values = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, System.currentTimeMillis() / 1000)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_OUTBOX)
            put(Telephony.Mms.READ, 1)
            put(Telephony.Mms.SEEN, 1)
            put(Telephony.Mms.MESSAGE_TYPE, MESSAGE_TYPE_SEND_REQ)
            put(Telephony.Mms.MMS_VERSION, MMS_VERSION_1_2)
            put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.mixed")
            put(Telephony.Mms.TEXT_ONLY, if (parts.all { it.isText }) 1 else 0)
            if (subscriptionId != null) put(Telephony.Mms.SUBSCRIPTION_ID, subscriptionId)
        }
        val uri = resolver.insert(Telephony.Mms.Outbox.CONTENT_URI, values) ?: return null
        val id = uri.lastPathSegment ?: run { resolver.delete(uri, null, null); return null }
        try {
            insertParts(id, parts)
            insertAddress(id, INSERT_ADDRESS_TOKEN, ADDR_FROM)
            recipients.forEach { insertAddress(id, it, ADDR_TO) }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    fun moveToBox(messageUri: Uri, box: Int) {
        resolver.update(messageUri, ContentValues().apply { put(Telephony.Mms.MESSAGE_BOX, box) }, null, null)
    }

    /** Every MMS in a thread, as rows the conversation screen can show next to SMS. */
    fun loadMessages(threadId: Long, unreadIncomingOnly: Boolean = false): List<MessageRow> {
        val rows = mutableListOf<MessageRow>()
        val selection = buildString {
            append("${Telephony.Mms.THREAD_ID} = ?")
            if (unreadIncomingOnly) append(" AND ${Telephony.Mms.READ} = 0 AND ${Telephony.Mms.MESSAGE_BOX} = ${Telephony.Mms.MESSAGE_BOX_INBOX}")
        }
        resolver.query(
            Telephony.Mms.CONTENT_URI,
            arrayOf(Telephony.Mms._ID, Telephony.Mms.DATE, Telephony.Mms.MESSAGE_BOX, Telephony.Mms.READ, Telephony.Mms.SUBJECT),
            selection,
            arrayOf(threadId.toString()),
            "${Telephony.Mms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val box = c.getInt(2)
                val (text, attachments) = loadParts(id)
                val body = listOfNotNull(c.getString(4)?.takeIf { it.isNotBlank() }, text.takeIf { it.isNotBlank() })
                    .joinToString("\n")
                rows += MessageRow(
                    id = -id, // negative ids keep MMS rows apart from SMS rows
                    threadId = threadId,
                    address = if (box == Telephony.Mms.MESSAGE_BOX_INBOX) senderOf(id).orEmpty() else "",
                    body = body,
                    date = c.getLong(1) * 1000,
                    type = when (box) {
                        Telephony.Mms.MESSAGE_BOX_INBOX -> Telephony.Sms.MESSAGE_TYPE_INBOX
                        Telephony.Mms.MESSAGE_BOX_OUTBOX -> Telephony.Sms.MESSAGE_TYPE_OUTBOX
                        Telephony.Mms.MESSAGE_BOX_FAILED -> Telephony.Sms.MESSAGE_TYPE_FAILED
                        else -> Telephony.Sms.MESSAGE_TYPE_SENT
                    },
                    status = Telephony.Sms.STATUS_NONE,
                    read = c.getInt(3) != 0,
                    attachments = attachments,
                )
            }
        }
        return rows
    }

    fun unreadCount(threadId: Long): Int {
        resolver.query(
            Telephony.Mms.CONTENT_URI,
            arrayOf(Telephony.Mms._ID),
            "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0 AND " +
                "${Telephony.Mms.MESSAGE_BOX} = ${Telephony.Mms.MESSAGE_BOX_INBOX}",
            arrayOf(threadId.toString()),
            null,
        )?.use { return it.count }
        return 0
    }

    fun markThreadRead(threadId: Long) {
        val values = ContentValues().apply { put(Telephony.Mms.READ, 1); put(Telephony.Mms.SEEN, 1) }
        resolver.update(Telephony.Mms.CONTENT_URI, values, "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0", arrayOf(threadId.toString()))
    }

    fun delete(mmsId: Long) {
        resolver.delete(Uri.withAppendedPath(Telephony.Mms.CONTENT_URI, mmsId.toString()), null, null)
    }

    /** The recipients of a thread, from the system's canonical address table. */
    fun threadRecipients(recipientIds: String): List<String> =
        recipientIds.split(' ').mapNotNull { it.toLongOrNull() }.mapNotNull { id ->
            resolver.query(
                Uri.parse("content://mms-sms/canonical-address/$id"),
                arrayOf("address"), null, null, null,
            )?.use { c ->
                val idx = c.getColumnIndex("address")
                if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
            }
        }

    private fun loadParts(mmsId: Long): Pair<String, List<Attachment>> {
        val text = StringBuilder()
        val attachments = mutableListOf<Attachment>()
        resolver.query(
            Uri.parse("content://mms/part"),
            arrayOf(Telephony.Mms.Part._ID, Telephony.Mms.Part.CONTENT_TYPE, Telephony.Mms.Part.TEXT),
            "${Telephony.Mms.Part.MSG_ID} = ?",
            arrayOf(mmsId.toString()),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val type = c.getString(1).orEmpty()
                when {
                    type == "text/plain" -> c.getString(2)?.let { if (text.isNotEmpty()) text.append('\n'); text.append(it) }
                    type.startsWith("image/") || type.startsWith("video/") || type.startsWith("audio/") ->
                        attachments += Attachment(Uri.parse("content://mms/part/${c.getLong(0)}"), type)
                }
            }
        }
        return text.toString() to attachments
    }

    private fun senderOf(mmsId: Long): String? {
        resolver.query(
            Uri.parse("content://mms/$mmsId/addr"),
            arrayOf(Telephony.Mms.Addr.ADDRESS),
            "${Telephony.Mms.Addr.TYPE} = $ADDR_FROM",
            null,
            null,
        )?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    private fun insertParts(mmsId: String, parts: List<MmsPart>) {
        val partsUri = Uri.parse("content://mms/$mmsId/part")
        parts.forEachIndexed { i, part ->
            val values = ContentValues().apply {
                put(Telephony.Mms.Part.MSG_ID, mmsId)
                put(Telephony.Mms.Part.SEQ, i)
                put(Telephony.Mms.Part.CONTENT_TYPE, part.contentType)
                val name = part.name ?: "part$i"
                put(Telephony.Mms.Part.NAME, name)
                put(Telephony.Mms.Part.CONTENT_LOCATION, name)
                put(Telephony.Mms.Part.CONTENT_ID, "<$name>")
                if (part.isText) {
                    put(Telephony.Mms.Part.CHARSET, UTF8)
                    put(Telephony.Mms.Part.TEXT, part.text)
                }
            }
            val partUri = resolver.insert(partsUri, values) ?: return@forEachIndexed
            if (!part.isText) resolver.openOutputStream(partUri)?.use { it.write(part.data) }
        }
    }

    private fun insertAddress(mmsId: String, address: String, type: Int) {
        val values = ContentValues().apply {
            put(Telephony.Mms.Addr.ADDRESS, address)
            put(Telephony.Mms.Addr.TYPE, type)
            put(Telephony.Mms.Addr.CHARSET, UTF8)
        }
        resolver.insert(Uri.parse("content://mms/$mmsId/addr"), values)
    }

    private fun isOwn(address: String, own: Set<String>): Boolean {
        val digits = address.filter(Char::isDigit).takeLast(10)
        return digits.isNotEmpty() && own.any { it.filter(Char::isDigit).takeLast(10) == digits }
    }

    companion object {
        const val MESSAGE_TYPE_SEND_REQ = 128
        const val MESSAGE_TYPE_RETRIEVE_CONF = 132
        const val MMS_VERSION_1_2 = 18
        const val UTF8 = 106
        const val ADDR_FROM = 137
        const val ADDR_TO = 151
        const val ADDR_CC = 130
        const val INSERT_ADDRESS_TOKEN = "insert-address-token"
    }
}
