package app.sortbox.sms.telephony

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import app.sortbox.core.SenderId
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** A row of Android's system SMS conversation list, read straight from the Telephony provider. */
data class ConversationRow(
    val threadId: Long,
    val address: String,
    val snippet: String,
    val date: Long,
    val messageCount: Int,
    val unreadCount: Int,
)

/** One SMS in a conversation, as stored by the system provider. */
data class MessageRow(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val date: Long,
    /** One of the `Telephony.Sms.MESSAGE_TYPE_*` constants. */
    val type: Int,
    /** One of the `Telephony.Sms.STATUS_*` constants (delivery report). */
    val status: Int,
    val read: Boolean,
    /** Pictures and other files, for MMS. */
    val attachments: List<Attachment> = emptyList(),
) {
    val isMms: Boolean get() = id < 0
    val isIncoming: Boolean get() = type == Telephony.Sms.MESSAGE_TYPE_INBOX
}

/** A phone number from the address book, for the new-message recipient search. */
data class ContactMatch(val name: String, val number: String)

/**
 * Reads the system SMS/MMS provider. We never copy message bodies into our own database: the
 * provider is always the source of truth, and we only store category state alongside it.
 */
class SmsProviderReader(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    private val mms by lazy { MmsStore(context) }

    /** Every conversation with at least one message, SMS or MMS. Group threads have their
     *  recipients in [ConversationRow.address], separated by commas. */
    fun loadConversations(): List<ConversationRow> {
        val rows = mutableListOf<ConversationRow>()
        val uri = Telephony.Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        resolver.query(
            uri,
            arrayOf(
                Telephony.Threads._ID, Telephony.Threads.DATE, Telephony.Threads.MESSAGE_COUNT,
                Telephony.Threads.RECIPIENT_IDS, Telephony.Threads.SNIPPET,
            ),
            "${Telephony.Threads.MESSAGE_COUNT} > 0",
            null,
            "${Telephony.Threads.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val threadId = c.getLong(0)
                val recipients = mms.threadRecipients(c.getString(3).orEmpty())
                if (recipients.isEmpty()) continue
                val snippet = c.getString(4).orEmpty().ifBlank { lastMmsSnippet(threadId) }
                rows += ConversationRow(
                    threadId = threadId,
                    address = recipients.joinToString(","),
                    snippet = snippet,
                    date = c.getLong(1),
                    messageCount = c.getInt(2),
                    unreadCount = unreadCountForThread(threadId) + mms.unreadCount(threadId),
                )
            }
        }
        return rows
    }

    private fun lastMmsSnippet(threadId: Long): String =
        mms.loadMessages(threadId).lastOrNull()?.let { m ->
            m.body.ifBlank { if (m.attachments.isNotEmpty()) "Picture" else "" }
        }.orEmpty()

    /** All message bodies in a thread, oldest first, concatenated — enough context for
     *  classification without needing a full conversation view. */
    fun bodyForThread(threadId: Long): String {
        val builder = StringBuilder()
        resolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.BODY),
            "${Telephony.Sms.THREAD_ID} = ?",
            arrayOf(threadId.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { cursor ->
            val bodyCol = cursor.getColumnIndex(Telephony.Sms.BODY)
            while (cursor.moveToNext()) {
                builder.append(cursor.getString(bodyCol).orEmpty()).append('\n')
            }
        }
        return builder.toString()
    }

    /** Every SMS in a thread, oldest first. */
    fun loadMessages(threadId: Long): List<MessageRow> =
        (queryMessages("${Telephony.Sms.THREAD_ID} = ?", arrayOf(threadId.toString()), "${Telephony.Sms.DATE} ASC") +
            mms.loadMessages(threadId)).sortedBy { it.date }

    /** The newest unread incoming messages in a thread, oldest first, for a notification. */
    fun loadUnreadIncoming(threadId: Long, limit: Int = 6): List<MessageRow> =
        queryMessages(
            "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0 AND " +
                "${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}",
            arrayOf(threadId.toString()),
            "${Telephony.Sms.DATE} DESC",
            limit,
        ).plus(mms.loadMessages(threadId, unreadIncomingOnly = true)).sortedBy { it.date }.takeLast(limit)

    /** Incoming texts received since [sinceMillis], newest first, for bill and trip cards. */
    fun loadIncomingSince(sinceMillis: Long, limit: Int = 2_000): List<MessageRow> =
        queryMessages(
            "${Telephony.Sms.DATE} >= ? AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}",
            arrayOf(sinceMillis.toString()),
            "${Telephony.Sms.DATE} DESC",
            limit,
        )

    private fun queryMessages(
        selection: String,
        args: Array<String>,
        sortOrder: String,
        limit: Int = Int.MAX_VALUE,
    ): List<MessageRow> {
        val rows = mutableListOf<MessageRow>()
        resolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(
                Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY,
                Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.STATUS, Telephony.Sms.READ,
            ),
            selection,
            args,
            sortOrder,
        )?.use { c ->
            while (c.moveToNext() && rows.size < limit) {
                rows += MessageRow(
                    id = c.getLong(0),
                    threadId = c.getLong(1),
                    address = c.getString(2).orEmpty(),
                    body = c.getString(3).orEmpty(),
                    date = c.getLong(4),
                    type = c.getInt(5),
                    status = if (c.isNull(6)) Telephony.Sms.STATUS_NONE else c.getInt(6),
                    read = c.getInt(7) != 0,
                )
            }
        }
        return rows
    }

    /** The thread id of a message we just inserted, so we can notify and open the right thread. */
    fun threadIdOf(messageUri: Uri): Long? {
        resolver.query(messageUri, arrayOf(Telephony.Sms.THREAD_ID), null, null, null)
            ?.use { c -> if (c.moveToFirst()) return c.getLong(0) }
        return null
    }

    /** Finds or creates the system thread for one recipient, or a group ("a,b,c"). */
    fun threadIdFor(address: String): Long =
        if (',' in address) {
            Telephony.Threads.getOrCreateThreadId(context, address.split(',').map(String::trim).filter(String::isNotEmpty).toSet())
        } else {
            Telephony.Threads.getOrCreateThreadId(context, address)
        }

    fun markThreadRead(threadId: Long) {
        mms.markThreadRead(threadId)
        val values = android.content.ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        resolver.update(
            Telephony.Sms.CONTENT_URI,
            values,
            "${Telephony.Sms.THREAD_ID} = ? AND (${Telephony.Sms.READ} = 0 OR ${Telephony.Sms.SEEN} = 0)",
            arrayOf(threadId.toString()),
        )
    }

    /** Deletes a whole conversation, SMS and MMS, from the system provider. */
    fun deleteThread(threadId: Long) {
        resolver.delete(android.content.ContentUris.withAppendedId(Telephony.Threads.CONTENT_URI, threadId), null, null)
    }

    /** Messages whose text contains [query], newest first. */
    fun search(query: String, limit: Int = 100): List<MessageRow> {
        val escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return queryMessages(
            "${Telephony.Sms.BODY} LIKE ? ESCAPE '\\'",
            arrayOf("%$escaped%"),
            "${Telephony.Sms.DATE} DESC",
            limit,
        )
    }

    fun deleteMessage(id: Long) {
        if (id < 0) { mms.delete(-id); return }
        resolver.delete(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null)
    }

    private fun unreadCountForThread(threadId: Long): Int {
        resolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0 AND " +
                "${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}",
            arrayOf(threadId.toString()),
            null,
        )?.use { return it.count }
        return 0
    }

    /**
     * The saved contact name for a phone number, or null when there is none. Business headers
     * like `VM-HDFCBK` are skipped without a lookup. Returns null rather than failing if the
     * user has revoked the contacts permission.
     */
    fun contactName(address: String): String? {
        if (',' in address) {
            return address.split(',').map(String::trim).joinToString(", ") { contactName(it) ?: it }
        }
        if (!SenderId.parse(address).isPhoneNumber) return null
        val uri: Uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(address),
        )
        return try {
            resolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: SecurityException) {
            null
        }
    }

    /** Contacts whose name or number matches [query], for picking a new message's recipient. */
    fun searchContacts(query: String, limit: Int = 30): List<ContactMatch> {
        if (query.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(query))
        val matches = mutableListOf<ContactMatch>()
        try {
            resolver.query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                null,
                null,
                null,
            )?.use { c ->
                while (c.moveToNext() && matches.size < limit) {
                    val number = c.getString(1) ?: continue
                    matches += ContactMatch(name = c.getString(0) ?: number, number = number)
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        return matches.distinctBy { it.number.filter { ch -> ch.isDigit() || ch == '+' } }
    }

    /** Notifies on any change to the SMS table, so the UI can re-sort as new messages arrive. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
        resolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }
}
