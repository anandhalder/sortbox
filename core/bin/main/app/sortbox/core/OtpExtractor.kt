package app.sortbox.core

/** Finds one-time passwords and verification codes in a message body. */
object OtpExtractor {
    private val keywords = Regex(
        """\b(otp|one[\s-]?time[\s-]?(password|passcode|pin|code)|verification code|""" +
            """security code|login code|auth(entication)? code|passcode|2fa|""" +
            """code is|is your code|your code|""" +
            """(whatsapp|telegram|signal|google|facebook|instagram|microsoft|apple) code)\b|\bcode:""" +
            // Hindi: OTP, one-time password, verification code.
            """|ओटीपी|वन टाइम पासवर्ड|सत्यापन कोड|पुष्टि कोड""",
        RegexOption.IGNORE_CASE,
    )

    /** 4 to 8 digits, optionally split once by a space or dash (e.g. "123-456"). Digits right
     *  after a masking character, as in "A/c **4321" or "XX1234", are account numbers. */
    private val code = Regex(
        """(?<![\d,₹$*xX])(?<!\d\.)(\d{3,4}[\s-]\d{3,4}|\d{4,8})(?![\d,%])(?!\.\d)""",
    )

    /** Words that make a nearby number an amount, account or date rather than a code. */
    private val notACode = Regex(
        """(rs\.?|inr|₹|\$|(?:a/c|acct|account)(?:\s*(?:no\.?|number))?|xx|card ending|bal|balance|रु\.?|रुपये|खाता|खाते)\s*:?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    fun extract(text: String): String? {
        // Devanagari digits (०-९) map one to one onto 0-9, so positions stay the same.
        val body = text.map { if (it in '०'..'९') '0' + (it - '०') else it }.joinToString("")
        val keywordPositions = keywords.findAll(body).map { it.range.first }.toList()
        if (keywordPositions.isEmpty()) return null

        val candidates = code.findAll(body).filter { m ->
            val before = body.substring(maxOf(0, m.range.first - 24), m.range.first)
            !notACode.containsMatchIn(before)
        }.toList()
        if (candidates.isEmpty()) return null

        // Prefer the code closest to any keyword, which handles "Use 4821 as your OTP" and
        // "Your OTP is 4821. Do not share. Ref 99887766" alike.
        val best = candidates.minBy { c -> keywordPositions.minOf { k -> kotlin.math.abs(c.range.first - k) } }
        return best.value.filter { it.isDigit() }
    }
}
