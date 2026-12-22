package app.sortbox.sms.data

import android.content.ContentValues
import android.content.Context
import android.provider.Telephony
import app.sortbox.core.Category
import app.sortbox.core.Classification
import app.sortbox.core.MessageClassifier
import app.sortbox.core.SenderId
import app.sortbox.core.SenderKeys
import app.sortbox.core.SpamFilter
import app.sortbox.sms.notify.MessageNotifier
import app.sortbox.sms.telephony.ContactMatch
import app.sortbox.sms.telephony.ConversationRow
import app.sortbox.sms.telephony.MessageRow
import app.sortbox.sms.telephony.SmsProviderReader
import app.sortbox.sms.telephony.SmsSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SortedConversation(
    val threadId: Long,
    val address: String,
    /** The saved contact name, when the sender is in the address book. */
    val displayName: String?,
    val snippet: String,
    val date: Long,
    val unreadCount: Int,
    val category: Category,
    val isArchived: Boolean = false,
    /** From a blocked sender, or containing a blocked word. Hidden from the inbox tabs. */
    val isSpam: Boolean = false,
    /** Unsent text left in this conversation, shown in the inbox as "Draft: …". */
    val draft: String? = null,
    /** Kept out of every list except Hidden chats, which needs the screen lock. */
    val isHidden: Boolean = false,
    val isMuted: Boolean = false,
    /** Kept at the top of its tab. */
    val isPinned: Boolean = false,
    /** A clean name for a known business sender, e.g. "HDFC Bank" for VM-HDFCBK. */
    val brandName: String? = null,
    /** The custom tab this chat sits in, or null for the built-in tabs. */
    val folderId: Long? = null,
    /** Every thread shown as this one chat, when a business texts from several sender IDs. */
    val mergedThreadIds: List<Long> = emptyList(),
) {
    val title: String get() = displayName ?: brandName ?: address
}

/**
 * Joins Android's own SMS provider (the message text) with our Room tables (category state and
 * user rules) through the pure-Kotlin [MessageClassifier]. This is the only place that decides
 * what tab a conversation lands in, and the one way the UI and receivers read or send messages.
 */
class MessageRepository(
    private val context: Context,
    private val reader: SmsProviderReader,
    private val sender: SmsSender,
    private val notifier: MessageNotifier,
    private val db: SortboxDatabase,
) {
    private val flagsMutex = Mutex()
    /** A live, sorted view of every conversation. Recomputes when messages or rules change. */
    fun observeSortedInbox(): Flow<List<SortedConversation>> {
        val spamFilter = combine(db.blockDao().observeSenders(), db.blockDao().observeKeywords()) { s, k ->
            SpamFilter(s.mapTo(HashSet()) { it.senderKey }, k.mapTo(HashSet()) { it.keyword })
        }
        val local = combine(db.archiveDao().observeAll(), db.draftDao().observeAll(), db.threadFlagsDao().observeAll()) { a, d, f ->
            Triple(a.mapTo(HashSet()) { it.threadId }, d.associate { it.threadId to it.body }, f.associateBy { it.threadId })
        }
        val folders = combine(db.folderDao().observeFolders(), db.folderDao().observeRules()) { f, r ->
            val byFolder = r.groupBy { it.folderId }
            f.map { folder ->
                app.sortbox.core.Folder(
                    folder.id,
                    folder.name,
                    byFolder[folder.id].orEmpty().mapNotNull { rule ->
                        runCatching { app.sortbox.core.FolderRule(app.sortbox.core.RuleType.valueOf(rule.type), rule.pattern) }.getOrNull()
                    },
                )
            }
        }
        return combine(
            reader.observeChanges(),
            db.senderRuleDao().observeAll(),
            spamFilter,
            local,
            folders,
        ) { _, rules, spam, (archived, drafts, flags), customFolders ->
            val classifier = MessageClassifier(rules.associate { it.senderKey to it.category })
            mergeBusinessSenders(reader.loadConversations().map { row ->
                sort(row, classifier).copy(
                    isArchived = row.threadId in archived,
                    isSpam = spam.isSpam(row.address, row.snippet),
                    draft = drafts[row.threadId]?.takeIf { it.isNotBlank() },
                    isHidden = flags[row.threadId]?.hidden == true,
                    isMuted = flags[row.threadId]?.muted == true,
                    isPinned = flags[row.threadId]?.pinned == true,
                    folderId = app.sortbox.core.FolderMatcher.folderFor(customFolders, row.address, row.snippet)?.id,
                )
            })
        }.flowOn(Dispatchers.IO)
    }

    fun observeBlockedSenders(): Flow<List<BlockedSenderEntity>> = db.blockDao().observeSenders()

    fun observeBlockedKeywords(): Flow<List<BlockedKeywordEntity>> = db.blockDao().observeKeywords()

    suspend fun block(address: String, label: String) {
        db.blockDao().block(BlockedSenderEntity(SenderKeys.of(address), label))
    }

    suspend fun unblock(senderKey: String) = db.blockDao().unblock(senderKey)

    suspend fun unblockAddress(address: String) = db.blockDao().unblock(SenderKeys.of(address))

    suspend fun addBlockedKeyword(keyword: String) {
        val k = keyword.trim()
        if (k.isNotEmpty()) db.blockDao().addKeyword(BlockedKeywordEntity(k))
    }

    suspend fun removeBlockedKeyword(keyword: String) = db.blockDao().removeKeyword(keyword)

    suspend fun archive(threadId: Long) = db.archiveDao().archive(ArchivedThreadEntity(threadId))

    suspend fun flags(threadId: Long): ThreadFlagsEntity = db.threadFlagsDao().get(threadId) ?: ThreadFlagsEntity(threadId)

    suspend fun setHidden(threadId: Long, hidden: Boolean) {
        flagsMutex.withLock { db.threadFlagsDao().upsert(flags(threadId).copy(hidden = hidden)) }
        if (hidden) notifier.cancel(threadId)
    }

    suspend fun setMuted(threadId: Long, muted: Boolean) {
        flagsMutex.withLock { db.threadFlagsDao().upsert(flags(threadId).copy(muted = muted)) }
    }

    suspend fun setPinned(threadId: Long, pinned: Boolean) {
        flagsMutex.withLock { db.threadFlagsDao().upsert(flags(threadId).copy(pinned = pinned)) }
    }

    suspend fun unarchive(threadId: Long) = db.archiveDao().unarchive(threadId)

    suspend fun deleteThread(threadId: Long) = withContext(Dispatchers.IO) {
        reader.deleteThread(threadId)
        notifier.forget(threadId)
        db.draftDao().clear(threadId)
        db.archiveDao().unarchive(threadId)
        db.threadFlagsDao().delete(threadId)
        db.starredDao().deleteThread(threadId)
        db.scheduledDao().getThread(threadId).forEach {
            app.sortbox.sms.schedule.ScheduledSender.disarm(context, it.id)
        }
        db.scheduledDao().deleteThread(threadId)
        notifier.cancel(threadId)
    }

    suspend fun search(query: String): List<MessageRow> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList() else reader.search(query.trim())
    }

    suspend fun draft(threadId: Long): String? = db.draftDao().get(threadId)?.body

    suspend fun saveDraft(threadId: Long, body: String) {
        if (body.isBlank()) {
            db.draftDao().clear(threadId)
        } else {
            db.draftDao().save(DraftEntity(threadId, body, System.currentTimeMillis()))
        }
    }

    /** Every message in a thread, oldest first, updated live as messages arrive or change state. */
    fun observeThread(threadId: Long): Flow<List<MessageRow>> =
        reader.observeChanges().map { reader.loadMessages(threadId) }.flowOn(Dispatchers.IO)

    suspend fun send(address: String, body: String, subscriptionId: Int? = null) = withContext(Dispatchers.IO) {
        if (',' in address) {
            sendMms(address, body, emptyList(), subscriptionId)
        } else {
            sender.send(address, body, subscriptionId)
        }
    }

    /** Sends pictures, or any text to a group, as one MMS. [address] may hold several numbers. */
    suspend fun sendMms(address: String, body: String, images: List<android.net.Uri>, subscriptionId: Int? = null) =
        withContext(Dispatchers.IO) {
            val recipients = address.split(',').map(String::trim).filter(String::isNotEmpty)
            app.sortbox.sms.telephony.MmsTransport.send(
                context, reader.threadIdFor(address), recipients, body, images, subscriptionId,
            )
        }

    /** Shows a notification for a picture or group message we just downloaded. */
    suspend fun notifyIncomingMms(threadId: Long) = withContext(Dispatchers.IO) {
        val unread = reader.loadUnreadIncoming(threadId)
        val last = unread.lastOrNull() ?: return@withContext
        val threadFlags = flags(threadId)
        if (threadFlags.muted) return@withContext
        if (threadFlags.hidden) {
            notifier.notifyDiscreet(threadId)
            return@withContext
        }
        val name = reader.contactName(last.address)
        notifier.notifyConversation(
            threadId = threadId,
            address = last.address,
            title = name ?: last.address,
            messages = unread.map { if (it.body.isBlank() && it.attachments.isNotEmpty()) it.copy(body = "Picture") else it },
            category = Category.PERSONAL,
            otp = null,
        )
    }

    fun simCards(): List<app.sortbox.sms.telephony.SimCard> = app.sortbox.sms.telephony.SimCards.active(context)

    /** Sends a failed message again, replacing the failed copy. */
    suspend fun retry(message: MessageRow) = withContext(Dispatchers.IO) {
        if (message.isMms) {
            // MMS rows keep the thread's recipients rather than one address. Send before
            // deleting, since the pictures are read from the failed copy.
            val address = reader.loadConversations().firstOrNull { it.threadId == message.threadId }?.address
                ?: return@withContext
            sendMms(address, message.body, message.attachments.map { it.uri })
            reader.deleteMessage(message.id)
        } else {
            sender.send(message.address, message.body)
            reader.deleteMessage(message.id)
        }
    }

    suspend fun markRead(threadId: Long) = withContext(Dispatchers.IO) {
        reader.markThreadRead(threadId)
        notifier.cancel(threadId)
        app.sortbox.sms.widget.InboxWidget.refresh(context)
    }

    suspend fun threadIdFor(address: String): Long = withContext(Dispatchers.IO) {
        reader.threadIdFor(address)
    }

    suspend fun contactName(address: String): String? = withContext(Dispatchers.IO) {
        reader.contactName(address)
    }

    suspend fun searchContacts(query: String): List<ContactMatch> = withContext(Dispatchers.IO) {
        reader.searchContacts(query)
    }

    /** Moves every message from this sender to [category], creating a rule so future messages
     *  from the same sender (or the same bank/shop header) follow along. */
    suspend fun moveToCategory(row: SortedConversation, category: Category) {
        val key = SenderId.parse(row.address).header ?: row.address
        db.senderRuleDao().upsert(SenderRuleEntity(senderKey = key, category = category))
    }

    /**
     * Called by [app.sortbox.sms.telephony.SmsDeliverReceiver] for each incoming text. As the
     * default SMS app we must store it in the system provider ourselves, then notify the user.
     */
    suspend fun recordIncomingSms(address: String, body: String, timestampMillis: Long) =
        withContext(Dispatchers.IO) {
            val spam = SpamFilter(
                db.blockDao().senders().mapTo(HashSet()) { it.senderKey },
                db.blockDao().keywords().mapTo(HashSet()) { it.keyword },
            ).isSpam(address, body)
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMillis)
                // Spam is stored (so nothing is lost) but arrives silently, already read.
                put(Telephony.Sms.READ, if (spam) 1 else 0)
                put(Telephony.Sms.SEEN, if (spam) 1 else 0)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            }
            val uri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
                ?: return@withContext
            val threadId = reader.threadIdOf(uri) ?: return@withContext
            app.sortbox.sms.widget.InboxWidget.refresh(context)
            if (spam) return@withContext

            val name = reader.contactName(address)
            val classification = classify(address, body, isContact = name != null)
            val threadFlags = flags(threadId)
            if (threadFlags.muted) return@withContext
            val settings = (context.applicationContext as? app.sortbox.sms.SortboxApp)?.container?.settings
            if (classification.category == Category.PROMOTIONS && settings?.promoNotifications?.value == false) return@withContext
            if (threadFlags.hidden) {
                notifier.notifyDiscreet(threadId)
                return@withContext
            }
            // Parcel updates get one live notification per order instead of a message alert.
            app.sortbox.core.Deliveries.find(address, body, java.time.LocalDate.now())
                ?.takeIf { classification.category != Category.PERSONAL }
                ?.let { shipment ->
                    notifier.notifyDelivery(threadId, address, shipment)
                    return@withContext
                }
            notifier.notifyConversation(
                threadId = threadId,
                address = address,
                title = name ?: address,
                messages = reader.loadUnreadIncoming(threadId),
                category = classification.category,
                otp = classification.otp,
            )
            // A new bill or booking may already be due soon; check without waiting for the timer.
            val day = java.time.LocalDate.now()
            if (app.sortbox.core.Insights.findBill(address, body, day) != null ||
                app.sortbox.core.Insights.findTrip(body, day) != null ||
                app.sortbox.core.Subscriptions.findMandate(address, body, day) != null
            ) {
                app.sortbox.sms.insights.InsightWorker.runNow(context)
            }
        }

    fun observeStarred(): Flow<List<StarredMessageEntity>> = db.starredDao().observeAll()

    fun observeStarredIds(): Flow<Set<Long>> = db.starredDao().observeAll().map { list -> list.mapTo(HashSet()) { it.messageId } }

    suspend fun star(message: MessageRow) =
        db.starredDao().star(StarredMessageEntity(message.id, message.threadId, message.address, message.body, message.date))

    suspend fun unstar(messageId: Long) = db.starredDao().unstar(messageId)

    suspend fun deleteMessage(message: MessageRow) = withContext(Dispatchers.IO) {
        reader.deleteMessage(message.id)
        db.starredDao().unstar(message.id)
    }

    fun observeScheduled(threadId: Long): Flow<List<ScheduledMessageEntity>> = db.scheduledDao().observeThread(threadId)

    /** Queues [body] to go to [address] at [sendAt] (epoch millis). */
    suspend fun schedule(threadId: Long, address: String, body: String, sendAt: Long, subscriptionId: Int? = null): Long {
        val entity = ScheduledMessageEntity(threadId = threadId, address = address, body = body, sendAt = sendAt, subscriptionId = subscriptionId)
        val id = db.scheduledDao().insert(entity)
        app.sortbox.sms.schedule.ScheduledSender.arm(context, entity.copy(id = id))
        return id
    }

    suspend fun cancelScheduled(id: Long) {
        app.sortbox.sms.schedule.ScheduledSender.disarm(context, id)
        db.scheduledDao().delete(id)
    }

    /** The tab a single message belongs in, using the user's rules. */
    suspend fun categoryOf(address: String, body: String): Category =
        classify(address, body, isContact = reader.contactName(address) != null).category

    private suspend fun classify(address: String, body: String, isContact: Boolean): Classification {
        val rules = db.senderRuleDao().getAll().associate { it.senderKey to it.category }
        return MessageClassifier(rules).classify(address, body, isContact)
    }

    /**
     * Banks and shops text from several IDs (VM-HDFCBK, AD-HDFCBK-S, JM-HDFCBK-T), which Android
     * files as separate threads. Shows them as one chat, keyed on the newest thread.
     */
    private fun mergeBusinessSenders(list: List<SortedConversation>): List<SortedConversation> {
        val groups = list.groupBy { if (it.displayName == null) app.sortbox.core.Brands.mergeKey(it.address) else null }
        val merged = ArrayList<SortedConversation>(list.size)
        groups.forEach { (key, members) ->
            if (key == null || members.size == 1) {
                merged += members
            } else {
                val newest = members.maxBy { it.date }
                merged += newest.copy(
                    unreadCount = members.sumOf { it.unreadCount },
                    mergedThreadIds = members.map { it.threadId },
                    isArchived = members.all { it.isArchived },
                    isSpam = members.any { it.isSpam },
                    isHidden = members.any { it.isHidden },
                    isMuted = members.any { it.isMuted },
                    isPinned = members.any { it.isPinned },
                )
            }
        }
        return merged.sortedByDescending { it.date }
    }

    /** All threads shown as the chat with [address]: several for a business, else just [threadId]. */
    suspend fun mergedThreadIds(threadId: Long, address: String): List<Long> = withContext(Dispatchers.IO) {
        val key = app.sortbox.core.Brands.mergeKey(address) ?: return@withContext listOf(threadId)
        (reader.loadConversations().filter { app.sortbox.core.Brands.mergeKey(it.address) == key }.map { it.threadId } + threadId).distinct()
    }

    /** Messages of a chat, joining every thread a business texts from. */
    fun observeChat(threadId: Long, address: String): Flow<List<MessageRow>> =
        reader.observeChanges().map {
            val ids = mergedThreadIds(threadId, address)
            if (ids.size == 1) reader.loadMessages(threadId) else ids.flatMap { reader.loadMessages(it) }.sortedBy { it.date }
        }.flowOn(Dispatchers.IO)

    fun observeFolders(): Flow<List<FolderEntity>> = db.folderDao().observeFolders()

    fun observeFolderRules(): Flow<List<FolderRuleEntity>> = db.folderDao().observeRules()

    suspend fun addFolder(name: String): Long = db.folderDao().insert(FolderEntity(name = name.trim()))

    suspend fun deleteFolder(id: Long) {
        db.folderDao().deleteWithRules(id)
    }

    suspend fun addFolderRule(folderId: Long, type: app.sortbox.core.RuleType, pattern: String) {
        if (pattern.isNotBlank()) db.folderDao().insertRule(FolderRuleEntity(folderId = folderId, type = type.name, pattern = pattern.trim()))
    }

    suspend fun deleteFolderRule(id: Long) = db.folderDao().deleteRule(id)

    private fun sort(row: ConversationRow, classifier: MessageClassifier): SortedConversation {
        val name = reader.contactName(row.address)
        // Group texts are always people talking, so they go to Personal.
        val category = if (',' in row.address) {
            Category.PERSONAL
        } else {
            classifier.classify(row.address, row.snippet, isSavedContact = name != null).category
        }
        return SortedConversation(
            threadId = row.threadId,
            address = row.address,
            displayName = name,
            snippet = row.snippet,
            date = row.date,
            unreadCount = row.unreadCount,
            category = category,
            brandName = if (name == null) app.sortbox.core.Brands.nameFor(row.address) else null,
        )
    }
}
