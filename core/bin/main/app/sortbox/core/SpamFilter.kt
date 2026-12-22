package app.sortbox.core

/** How a sender is identified for blocking and rules, so "+91 98765 43210" and "09876543210"
 *  are the same person, and "VM-HDFCBK" and "AD-HDFCBK-S" are the same bank. */
object SenderKeys {
    fun of(address: String): String {
        val sender = SenderId.parse(address)
        if (sender.header != null) return sender.header
        val digits = address.filter { it.isDigit() }
        // Compare phone numbers on their last 10 digits, which drops country and trunk codes.
        return if (sender.isPhoneNumber && digits.length > 10) digits.takeLast(10) else digits.ifEmpty { address.trim() }
    }
}

/** Decides whether a text is spam from the user's blocked senders and blocked words. */
class SpamFilter(
    blockedSenderKeys: Set<String>,
    blockedKeywords: Set<String>,
) {
    private val senders = blockedSenderKeys
    private val keywords = blockedKeywords
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .map { kw ->
            val start = if (kw.first().isLetterOrDigit()) """(?<!\w)""" else ""
            val end = if (kw.last().isLetterOrDigit()) """(?!\w)""" else ""
            Regex(start + Regex.escape(kw) + end)
        }

    fun isSpam(address: String, body: String): Boolean {
        if (SenderKeys.of(address) in senders) return true
        val text = body.lowercase()
        return keywords.any { it.containsMatchIn(text) }
    }
}
