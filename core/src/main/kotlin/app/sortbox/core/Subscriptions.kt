package app.sortbox.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A payment that will be taken automatically: a UPI AutoPay mandate or a card subscription. */
data class Renewal(
    val payee: String,
    val amount: Double,
    val date: LocalDate,
    /** True when it was read from a mandate text, false when guessed from past payments. */
    val fromMandate: Boolean,
)

/** A payment that repeats about every month. */
data class Recurring(val payee: String, val amount: Double, val last: LocalDate, val next: LocalDate, val times: Int)

object Subscriptions {
    private val mandateWords = Regex(
        """\b(auto ?pay|e-?mandate|mandate|standing instruction|recurring payment|subscription|auto-?debit|si\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val futureWords = Regex(
        """\b(will be (?:debited|charged|deducted|executed|processed)|is scheduled|scheduled (?:for|on)|due on|upcoming|next (?:debit|payment|renewal)|renew(?:s|al)? on|will renew)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val amount = Regex("""(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val dateLead = Regex("""\b(?:on|for|by|dated?|from)\s+""", RegexOption.IGNORE_CASE)
    private val payeeRe = Regex(
        """\b(?:for|towards|to|of)\s+(?!rs\b|inr\b)([A-Za-z][A-Za-z0-9&.' ]{1,30}?)(?=\s+(?:on|of|for|via|is|will|scheduled|has|with|from|-)\b|[.,:]|\s+(?:rs\.?|inr|₹))""",
        RegexOption.IGNORE_CASE,
    )
    private val known = listOf(
        "Netflix", "Spotify", "YouTube", "Amazon Prime", "Prime Video", "Disney+ Hotstar", "Hotstar", "JioCinema", "SonyLIV",
        "ZEE5", "Apple", "Google One", "Google Play", "iCloud", "Microsoft", "Adobe", "LinkedIn", "Swiggy One", "Zomato Gold",
        "Airtel", "Jio", "Tata Play", "ChatGPT", "OpenAI", "Claude", "Audible", "Kindle", "Cult", "Gaana",
    )

    /** A coming automatic payment announced in [body], or null. */
    fun findMandate(address: String, body: String, receivedAt: LocalDate): Renewal? {
        if (!mandateWords.containsMatchIn(body) || !futureWords.containsMatchIn(body)) return null
        val value = amount.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull() ?: return null
        val date = dateLead.findAll(body).firstNotNullOfOrNull { Dates.parseAt(body, it.range.last + 1, receivedAt) }
            ?.takeIf { !it.isBefore(receivedAt) } ?: return null
        val payee = known.firstOrNull { body.contains(it, ignoreCase = true) }
            ?: payeeRe.findAll(body).map { it.groupValues[1].trim() }
                .firstOrNull { p -> !mandateWords.matches(p) && p.lowercase() !in setOf("your", "the", "a/c", "account", "card") }
            ?: Brands.nameFor(address)
            ?: "Subscription"
        return Renewal(payee, value, date, fromMandate = true)
    }

    /**
     * Payments to the same payee for about the same amount (within 10%), 25 to 35 days apart,
     * at least twice in a row. The next one is expected one interval after the last.
     */
    fun detectRecurring(payments: List<Pair<LocalDate, Transaction>>): List<Recurring> =
        payments.filter { it.second.direction == Transaction.Direction.DEBIT && !it.second.counterparty.isNullOrBlank() }
            .groupBy { it.second.counterparty!!.trim().lowercase() }
            .mapNotNull { (_, list) ->
                val sorted = list.sortedBy { it.first }
                val latest = sorted.last()
                // Walk back from the newest payment while the chain keeps a monthly rhythm.
                var chain = 1
                var gaps = 0L
                for (i in sorted.lastIndex downTo 1) {
                    val gap = ChronoUnit.DAYS.between(sorted[i - 1].first, sorted[i].first)
                    val similar = abs(sorted[i - 1].second.amount - latest.second.amount) <= latest.second.amount * 0.10
                    if (gap in 25..35 && similar) {
                        chain++
                        gaps += gap
                    } else if (gap > 35 || !similar) {
                        break
                    }
                }
                if (chain < 2) return@mapNotNull null
                val interval = gaps / (chain - 1)
                Recurring(
                    payee = latest.second.counterparty!!.trim(),
                    amount = latest.second.amount,
                    last = latest.first,
                    next = latest.first.plusDays(interval),
                    times = chain,
                )
            }
            .sortedBy { it.next }
}
