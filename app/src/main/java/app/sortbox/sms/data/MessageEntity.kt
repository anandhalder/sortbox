package app.sortbox.sms.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import app.sortbox.core.Category

/**
 * Our own record for one SMS thread's category state. The message text itself is never
 * duplicated here: it stays in Android's system SMS provider, which is the source of truth.
 * This table only holds what the system provider has no room for.
 */
@Entity(tableName = "thread_state")
data class ThreadStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "thread_id")
    val threadId: Long,
    @ColumnInfo(name = "address")
    val address: String,
    @ColumnInfo(name = "category")
    val category: Category,
    @ColumnInfo(name = "last_sorted_at")
    val lastSortedAt: Long,
)

/** A rule the user made by moving a sender (or a whole header, e.g. "HDFCBK") to another tab. */
@Entity(tableName = "sender_rules")
data class SenderRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "sender_key")
    val senderKey: String,
    @ColumnInfo(name = "category")
    val category: Category,
)

/** A sender the user blocked. [senderKey] comes from [app.sortbox.core.SenderKeys]. */
@Entity(tableName = "blocked_senders")
data class BlockedSenderEntity(
    @PrimaryKey
    @ColumnInfo(name = "sender_key")
    val senderKey: String,
    /** What to show in the block list: the contact name or the address as first seen. */
    @ColumnInfo(name = "label")
    val label: String,
)

/** A word or phrase that marks any text containing it as spam. */
@Entity(tableName = "blocked_keywords")
data class BlockedKeywordEntity(
    @PrimaryKey
    @ColumnInfo(name = "keyword")
    val keyword: String,
)

@Entity(tableName = "archived_threads")
data class ArchivedThreadEntity(
    @PrimaryKey
    @ColumnInfo(name = "thread_id")
    val threadId: Long,
)

/** Unsent text left in a conversation's box, kept until it's sent or cleared. */
@Entity(tableName = "drafts")
data class DraftEntity(
    @PrimaryKey
    @ColumnInfo(name = "thread_id")
    val threadId: Long,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/** What the user did with a bill or trip card, and whether we already reminded them. */
@Entity(tableName = "insight_state")
data class InsightStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "dismissed")
    val dismissed: Boolean = false,
    @ColumnInfo(name = "notified")
    val notified: Boolean = false,
)

/** A message the user starred, copied so the Starred list doesn't need a provider query. */
@Entity(tableName = "starred_messages")
data class StarredMessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "message_id")
    val messageId: Long,
    @ColumnInfo(name = "thread_id")
    val threadId: Long,
    @ColumnInfo(name = "address")
    val address: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "date")
    val date: Long,
)

/** A text waiting to be sent at [sendAt]. */
@Entity(tableName = "scheduled_messages")
data class ScheduledMessageEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "thread_id")
    val threadId: Long,
    @ColumnInfo(name = "address")
    val address: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "send_at")
    val sendAt: Long,
    @ColumnInfo(name = "subscription_id")
    val subscriptionId: Int? = null,
)

/** Per-conversation switches: hidden behind the app lock, and muted notifications. */
@Entity(tableName = "thread_flags")
data class ThreadFlagsEntity(
    @PrimaryKey
    @ColumnInfo(name = "thread_id")
    val threadId: Long,
    @ColumnInfo(name = "hidden")
    val hidden: Boolean = false,
    @ColumnInfo(name = "muted")
    val muted: Boolean = false,
    @ColumnInfo(name = "pinned")
    val pinned: Boolean = false,
)

/** A tab the user made. Chats matching its rules move out of the built-in tabs into it. */
@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "position")
    val position: Int = 0,
)

/** One rule of a custom tab: type is SENDER, KEYWORD or REGEX. */
@Entity(tableName = "folder_rules")
data class FolderRuleEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "folder_id")
    val folderId: Long,
    @ColumnInfo(name = "type")
    val type: String,
    @ColumnInfo(name = "pattern")
    val pattern: String,
)
