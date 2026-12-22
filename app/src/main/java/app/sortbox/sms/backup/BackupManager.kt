package app.sortbox.sms.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import app.sortbox.core.Backup
import app.sortbox.core.BackupBlockedSender
import app.sortbox.core.BackupCodec
import app.sortbox.core.BackupCrypto
import app.sortbox.core.BackupMessage
import app.sortbox.core.BackupRule
import app.sortbox.sms.data.BlockedKeywordEntity
import app.sortbox.sms.data.BlockedSenderEntity
import app.sortbox.sms.data.SenderRuleEntity
import app.sortbox.sms.data.SortboxDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The backup is password-protected and no password was given. */
class PasswordRequiredException : Exception("This backup is password-protected")

data class ImportResult(val messagesAdded: Int, val messagesSkipped: Int, val settingsRestored: Int)

/**
 * Writes all SMS plus Sortbox's own settings to a JSON file the user picks, and reads one back.
 * Importing is safe to repeat: messages already on the phone are skipped.
 */
class BackupManager(
    private val context: Context,
    private val db: SortboxDatabase,
    private val moneyRules: app.sortbox.sms.money.MoneyRulesStore,
) {

    /** Writes the backup; with a [password] the file is encrypted (see [BackupCrypto]). */
    suspend fun export(destination: Uri, password: CharArray? = null): Int = withContext(Dispatchers.IO) {
        val messages = readAllMessages()
        val backup = Backup(
            exportedAt = System.currentTimeMillis(),
            messages = messages,
            rules = db.senderRuleDao().getAll().map { BackupRule(it.senderKey, it.category) },
            blockedSenders = db.blockDao().senders().map { BackupBlockedSender(it.senderKey, it.label) },
            blockedKeywords = db.blockDao().keywords().map { it.keyword },
            moneyRules = moneyRules.overrides.value.rules,
            moneyTransactions = moneyRules.overrides.value.transactions,
            moneyNotTransfers = moneyRules.overrides.value.notTransfers.toList(),
        )
        val json = BackupCodec.encode(backup).toByteArray()
        val bytes = if (password != null && password.isNotEmpty()) BackupCrypto.encrypt(json, password) else json
        val out = context.contentResolver.openOutputStream(destination, "wt")
            ?: error("Couldn't open the file for writing")
        out.use { it.write(bytes) }
        messages.size
    }

    suspend fun import(source: Uri, password: CharArray? = null): ImportResult = withContext(Dispatchers.IO) {
        val maxBytes = 64L * 1024 * 1024
        val raw = context.contentResolver.openInputStream(source)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                require(total <= maxBytes) { "Backup file is too large (over 64 MB)" }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: error("Couldn't open the file")
        val text = if (BackupCrypto.isEncrypted(raw)) {
            if (password == null || password.isEmpty()) throw PasswordRequiredException()
            String(BackupCrypto.decrypt(raw, password))
        } else {
            String(raw)
        }
        val backup = BackupCodec.decode(text)

        val existing = readAllMessages().mapTo(HashSet()) { it.dedupeKey }
        val toAdd = BackupCodec.newMessages(backup, existing)
        var added = 0
        toAdd.forEach { m ->
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, m.address)
                put(Telephony.Sms.BODY, m.body)
                put(Telephony.Sms.DATE, m.date)
                put(Telephony.Sms.TYPE, m.type)
                put(Telephony.Sms.READ, if (m.read) 1 else 0)
                put(Telephony.Sms.SEEN, 1)
            }
            if (context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values) != null) added++
        }

        backup.rules.forEach { db.senderRuleDao().upsert(SenderRuleEntity(it.senderKey, it.category)) }
        backup.blockedSenders.forEach { db.blockDao().block(BlockedSenderEntity(it.senderKey, it.label)) }
        backup.blockedKeywords.forEach { db.blockDao().addKeyword(BlockedKeywordEntity(it)) }
        // Merge, so rules made on this phone since the backup are kept; the backup wins on a clash.
        moneyRules.update { current ->
            backup.moneyRules.fold(current) { acc, rule -> acc.withRule(rule.match, rule.category) }.let {
                it.copy(
                    transactions = it.transactions + backup.moneyTransactions,
                    notTransfers = it.notTransfers + backup.moneyNotTransfers,
                )
            }
        }

        ImportResult(
            messagesAdded = added,
            messagesSkipped = backup.messages.size - added,
            settingsRestored = backup.rules.size + backup.blockedSenders.size + backup.blockedKeywords.size +
                backup.moneyRules.size + backup.moneyTransactions.size + backup.moneyNotTransfers.size,
        )
    }

    private fun readAllMessages(): List<BackupMessage> {
        val rows = mutableListOf<BackupMessage>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
            null,
            null,
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                rows += BackupMessage(
                    address = c.getString(0).orEmpty(),
                    body = c.getString(1).orEmpty(),
                    date = c.getLong(2),
                    type = c.getInt(3),
                    read = c.getInt(4) != 0,
                )
            }
        }
        return rows
    }
}
