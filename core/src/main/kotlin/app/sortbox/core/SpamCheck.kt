package app.sortbox.core

/** Why a text looks like spam or a scam, for the warning shown above it. */
data class SpamWarning(val reason: String)

/**
 * Flags texts that look like scams, even from senders the user hasn't blocked. It is careful
 * on purpose: a warning is shown, nothing is moved, so a false alarm costs little.
 */
object SpamCheck {
    private val link = Regex("""\b(?:https?://|www\.)\S+|\b[a-z0-9-]+\.(?:xyz|top|click|link|live|online|site|icu|buzz|info|in|ly|me|cc)(?:/\S*|\b)""", RegexOption.IGNORE_CASE)
    private val shortener = Regex("""\b(?:bit\.ly|tinyurl\.com|t\.ly|cutt\.ly|rb\.gy|is\.gd|shorturl\.at)/""", RegexOption.IGNORE_CASE)
    private val prize = Regex(
        """\b(you(?:'ve| have)? won|lottery|lucky draw|jackpot|claim (?:your )?(?:prize|reward|cash)|cash ?prize|kbc)\b|लॉटरी|इनाम जीत|आपने जीत|लकी ड्रॉ""",
        RegexOption.IGNORE_CASE,
    )
    private val phishing = Regex(
        """(केवाईसी|पैन कार्ड|आधार).{0,60}(अपडेट|बंद|ब्लॉक|समाप्त)|""" + """\b(kyc|pan card|aadhaa?r)\b.{0,60}\b(update|expire[ds]?|blocked|suspend(?:ed)?|deactivat(?:e|ed))\b|\b(account|card|sim)\b.{0,40}\b(will be )?(blocked|suspended|deactivated)\b""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val electricity = Regex(
        """\belectricity\b.{0,80}\b(disconnect|cut)|बिजली.{0,80}(काट|कट जाएगी|बंद)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val easyMoney = Regex(
        """\b(work from home|part[- ]time job|earn (?:rs\.?|₹|inr)?\s?\d[\d,]* (?:daily|per day|a day)|instant loan|pre-?approved loan|crypto|investment plan|double your money)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val callNow = Regex("""\b(call|whatsapp|contact)\b.{0,20}(\+?\b\d[\d\s]{9,})""", RegexOption.IGNORE_CASE)

    /** A warning for [body] from [address], or null when it looks fine. */
    fun check(address: String, body: String, knownContact: Boolean = false): SpamWarning? {
        if (knownContact) return null
        val sender = SenderId.parse(address)
        // Registered transactional and government headers are DLT-verified: don't second-guess them.
        if (sender.suffix == SenderSuffix.TRANSACTIONAL || sender.suffix == SenderSuffix.GOVERNMENT) return null
        val hasLink = link.containsMatchIn(body)
        return when {
            prize.containsMatchIn(body) -> SpamWarning("Promises a prize or lottery win")
            phishing.containsMatchIn(body) && (hasLink || sender.isPhoneNumber) ->
                SpamWarning("Asks you to update KYC or says your account will be blocked")
            electricity.containsMatchIn(body) && (sender.isPhoneNumber || callNow.containsMatchIn(body)) ->
                SpamWarning("Threatens to cut your electricity, a common scam")
            easyMoney.containsMatchIn(body) && (hasLink || sender.isPhoneNumber || callNow.containsMatchIn(body)) ->
                SpamWarning("Offers easy money, jobs or loans")
            sender.isPhoneNumber && shortener.containsMatchIn(body) -> SpamWarning("Short link from an unknown number")
            else -> null
        }
    }
}
