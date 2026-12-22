package app.sortbox.core

import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Everything Sortbox can back up to a file: the SMS messages themselves and the user's own
 * settings (sorting rules and blocks). Stored as JSON so it stays readable and portable.
 */
@Serializable
data class Backup(
    val version: Int = CURRENT_VERSION,
    val exportedAt: Long,
    val messages: List<BackupMessage> = emptyList(),
    val rules: List<BackupRule> = emptyList(),
    val blockedSenders: List<BackupBlockedSender> = emptyList(),
    val blockedKeywords: List<String> = emptyList(),
    /** The user's payee rules and per-transaction categories for the Money screen. */
    val moneyRules: List<PayeeRule> = emptyList(),
    val moneyTransactions: Map<String, SpendCategory> = emptyMap(),
    val moneyNotTransfers: List<String> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

@Serializable
data class BackupMessage(
    val address: String,
    val body: String,
    val date: Long,
    /** Android's `Telephony.Sms.MESSAGE_TYPE_*`: 1 received, 2 sent, and so on. */
    val type: Int,
    val read: Boolean = true,
) {
    /** Identifies a message across phones, so importing the same backup twice adds nothing. */
    val dedupeKey: String get() {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(body.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$address|$date|$type|$digest"
    }
}

@Serializable
data class BackupRule(val senderKey: String, val category: Category)

@Serializable
data class BackupBlockedSender(val senderKey: String, val label: String)

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(backup: Backup): String = json.encodeToString(Backup.serializer(), backup)

    /** Throws [IllegalArgumentException] if [text] isn't a Sortbox backup. */
    fun decode(text: String): Backup {
        val backup = try {
            json.decodeFromString(Backup.serializer(), text)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a Sortbox backup file", e)
        }
        require(backup.version in 1..Backup.CURRENT_VERSION) {
            "This backup was made by a newer or unsupported version of Sortbox"
        }
        return backup
    }

    /** The messages in [backup] that aren't already on the phone. */
    fun newMessages(backup: Backup, existingKeys: Set<String>): List<BackupMessage> =
        backup.messages.filter { it.dedupeKey !in existingKeys }.distinctBy { it.dedupeKey }
}
