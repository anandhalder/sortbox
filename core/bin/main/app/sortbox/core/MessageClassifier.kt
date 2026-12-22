package app.sortbox.core

/**
 * Decides which inbox tab a message belongs in. Everything runs on the device with plain
 * rules, so it is fast enough to sort an existing inbox of thousands of messages on first launch.
 *
 * Order of precedence:
 * 1. A rule the user made by moving a sender to another tab.
 * 2. Saved contacts are always Personal.
 * 3. One-time codes are OTP, whoever sent them.
 * 4. The sender's category suffix, where the country uses one.
 * 5. Keywords in the body.
 * 6. Defaults: phone numbers are Personal, business senders are Transactions.
 */
class MessageClassifier(
    private val userRules: Map<String, Category> = emptyMap(),
) {
    fun classify(address: String, body: String, isSavedContact: Boolean = false): Classification {
        val sender = SenderId.parse(address)
        val ruleKey = sender.header ?: address.trim()

        userRules[ruleKey]?.let { return Classification(it, Reason.USER_RULE) }
        userRules[address.trim()]?.let { return Classification(it, Reason.USER_RULE) }

        if (isSavedContact) return Classification(Category.PERSONAL, Reason.SAVED_CONTACT)

        OtpExtractor.extract(body)?.let { return Classification(Category.OTP, Reason.OTP_PATTERN, otp = it) }

        when (sender.suffix) {
            SenderSuffix.PROMOTIONAL ->
                return Classification(Category.PROMOTIONS, Reason.SENDER_SUFFIX)
            SenderSuffix.SERVICE, SenderSuffix.TRANSACTIONAL, SenderSuffix.GOVERNMENT ->
                // Service headers can still send offers, so let strong promo wording win.
                return if (Keywords.promotionScore(body) >= 2 && Keywords.transactionScore(body) == 0) {
                    Classification(Category.PROMOTIONS, Reason.PROMOTION_KEYWORDS)
                } else {
                    Classification(Category.TRANSACTIONS, Reason.SENDER_SUFFIX)
                }
            null -> Unit
        }

        val promo = Keywords.promotionScore(body)
        val txn = Keywords.transactionScore(body)

        if (sender.isPhoneNumber) {
            // Bulk senders sometimes use ordinary numbers; only move them on clear evidence.
            return when {
                promo >= 2 && promo > txn -> Classification(Category.PROMOTIONS, Reason.PROMOTION_KEYWORDS)
                txn >= 2 && txn > promo -> Classification(Category.TRANSACTIONS, Reason.TRANSACTION_KEYWORDS)
                else -> Classification(Category.PERSONAL, Reason.PHONE_NUMBER_DEFAULT)
            }
        }

        return when {
            txn > 0 && txn >= promo -> Classification(Category.TRANSACTIONS, Reason.TRANSACTION_KEYWORDS)
            promo > 0 -> Classification(Category.PROMOTIONS, Reason.PROMOTION_KEYWORDS)
            else -> Classification(Category.TRANSACTIONS, Reason.BUSINESS_SENDER_DEFAULT)
        }
    }
}

internal object Keywords {
    private val transaction = listOf(
        """\bdebited\b""", """\bcredited\b""", """\ba/c\b""", """\bacct\b""", """\bavl\.? ?bal""",
        """\bbalance\b""", """\btxn\b""", """\btransaction\b""", """\bupi\b""", """\bneft\b""",
        """\bimps\b""", """\brefund""", """\bemi\b""", """\bdue (date|on)\b""", """\bbill\b""",
        """\bpayment (of|received|successful|due)\b""", """\border\b.*\b(placed|shipped|delivered|confirmed)\b""",
        """\bout for delivery\b""", """\bpnr\b""", """\bbooking (id|confirmed|ref)""", """\bticket\b""",
        """\bflight\b""", """\bboarding\b""", """\bpolicy\b.*\b(premium|renewal)\b""", """\brecharge (successful|done)\b""",
        """\b(rs\.?|inr|₹)\s?\d""",
        // Hinglish
        """\b(khate|khata) (se|me|mein)\b""", """\bjama (hue|kiye|hua)\b""", """\bbhugtan\b""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) } +
        // Devanagari: \b doesn't see Hindi word edges, so these match as plain text.
        listOf("डेबिट", "क्रेडिट", "जमा", "निकासी", "खाते", "खाता", "शेष", "बकाया", "भुगतान", "लेनदेन", "रुपये", "रु.", "बिल", "टिकट", "पीएनआर", "ऑर्डर")
            .map { Regex(Regex.escape(it)) }

    private val promotion = listOf(
        """\boffers?\b""", """\bsale\b""", """\bdiscount""", """\d+\s?% off\b""", """\bflat \d+""",
        """\bcashback\b""", """\bcoupon\b""", """\bpromo ?code\b""", """\bshop now\b""", """\bbuy now\b""",
        """\bhurry\b""", """\blimited (time|period)\b""", """\bt&c\b""", """\bunsubscribe\b""",
        """\bclick\b""", """\bwin\b""", """\bfree\b""", """\bpre-?approved\b""", """\bexclusive\b""",
        """\bdeal""", """\bcall now\b""", """\bupgrade\b""", """\bknow more\b""",
        """\bbuy \d+ get \d+\b""", """\b(use|with) code\b""", """\bvisit\b""", """\boptout\b|\bopt out\b""", """\bstop to\b""",
        """\b(chhoot|chhut|muft|paaiye|payiye|abhi kharid)""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) } +
        listOf("ऑफर", "छूट", "मुफ्त", "फ्री", "कैशबैक", "डिस्काउंट", "सेल", "अभी खरीदें", "जीतें", "पाएं", "शानदार")
            .map { Regex(Regex.escape(it)) }

    fun transactionScore(body: String) = transaction.count { it.containsMatchIn(body) }
    fun promotionScore(body: String) = promotion.count { it.containsMatchIn(body) }
}
