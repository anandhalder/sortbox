package app.sortbox.core

/** Money in or out of an account, read from a bank or card text. */
data class Transaction(
    val direction: Direction,
    val amount: Double,
    /** Who the bank is, from the sender header (e.g. "HDFCBK"), or the address. */
    val bank: String,
    /** The last digits of the account or card, e.g. "1234", when the text gives them. */
    val account: String?,
    /** The balance after this transaction, when the text gives it. */
    val balance: Double?,
    /** Who was paid, or who paid, when the text says. */
    val counterparty: String?,
) {
    enum class Direction { DEBIT, CREDIT }
}

/** Reads debits, credits and balances out of Indian bank and card texts, on the device. */
object Money {
    private const val AMOUNT = """(?:rs\.?|inr|₹|रु\.?|रुपये)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private val debitWords = Regex(
        """\b(debited|spent|withdrawn|paid|sent|purchase|deducted|transferred)\b|डेबिट|कटे|काटे|निकाले|भेजे|खर्च""",
        RegexOption.IGNORE_CASE,
    )
    private val creditWords = Regex("""\b(credited|received|deposited|refunded|refund of)\b|क्रेडिट|जमा|प्राप्त""", RegexOption.IGNORE_CASE)
    private val notYet = Regex(
        """\b(will be (?:debited|charged|deducted|refunded|auto-?debited)|is due|due on|(?:payment|transaction|txn)\b.{0,30}\b(?:failed|declined|pending)|is pending|otp (?:is|for)|request(?:ed)?\s+(?:of|to\s+pay))\b""",
        RegexOption.IGNORE_CASE,
    )
    private val ignoredCounterparty = Regex("""(?i)(a/?c|acct|account|card).*""")
    private val amountRe = Regex(AMOUNT, RegexOption.IGNORE_CASE)
    private val balanceRe = Regex(
        """(?:\b(?:avl\.?\s*bal(?:ance)?|available\s+bal(?:ance)?|a/?c\s+bal(?:ance)?|bal(?:ance)?)|उपलब्ध शेष|शेष राशि|शेष)\s*(?:is|:|-|है)?\s*""" + AMOUNT,
        RegexOption.IGNORE_CASE,
    )
    private val accountRe = Regex(
        """\b(?:a/?c(?:count)?|acct|card)(?:\s*(?:no\.?|number|ending(?:\s+with)?))?\s*[:\-]?\s*[xX*]*(\d{3,6})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val counterpartyRe = Regex(
        """\b(?:at|to|towards|from|by)\s+(?:VPA\s+)?([A-Za-z0-9@._&\- ]{3,40}?)(?=\s+(?:on|via|ref|upi|avl|info|from|for|\.)|[.,]|$)""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(address: String, body: String): Transaction? {
        if (notYet.containsMatchIn(body)) return null
        val debit = debitWords.find(body)
        val credit = creditWords.find(body)
        val direction = when {
            debit != null && credit != null ->
                if (debit.range.first < credit.range.first) Transaction.Direction.DEBIT else Transaction.Direction.CREDIT
            debit != null -> Transaction.Direction.DEBIT
            credit != null -> Transaction.Direction.CREDIT
            else -> return null
        }
        val balanceMatch = balanceRe.find(body)
        // The transaction amount is the first amount that isn't the balance.
        val amount = amountRe.findAll(body).firstOrNull { m ->
            balanceMatch == null || m.range.first !in balanceMatch.range
        }?.groupValues?.get(1)?.toMoney() ?: return null
        val bank = SenderId.parse(address).header ?: address
        val counterparty = counterpartyRe.findAll(body)
            .map { it.groupValues[1].trim() }
            .firstOrNull { c -> c.any(Char::isLetter) && !c.matches(ignoredCounterparty) }
        return Transaction(
            direction = direction,
            amount = amount,
            bank = bank,
            account = accountRe.find(body)?.groupValues?.get(1)?.takeLast(4),
            balance = balanceMatch?.groupValues?.get(1)?.toMoney(),
            counterparty = counterparty,
        )
    }

    private fun String.toMoney(): Double? = replace(",", "").toDoubleOrNull()
}
