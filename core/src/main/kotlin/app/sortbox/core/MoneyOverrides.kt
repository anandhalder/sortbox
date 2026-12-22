package app.sortbox.core

import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** "Payments to anyone whose name contains [match] belong to [category]." */
@Serializable
data class PayeeRule(val match: String, val category: SpendCategory)

/**
 * What the user has told the app about their money, on top of its own guesses: a rule per payee,
 * and a category for single transactions (see [Spending.key]).
 */
@Serializable
data class MoneyOverrides(
    val rules: List<PayeeRule> = emptyList(),
    val transactions: Map<String, SpendCategory> = emptyMap(),
    /** Transactions the user said are not own transfers, though they looked like one. */
    val notTransfers: Set<String> = emptySet(),
) {
    /** The rule that applies to a payee: the longest one whose text the payee contains. */
    fun ruleFor(counterparty: String?): PayeeRule? {
        val payee = counterparty?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        return rules.filter { payee.contains(it.match.lowercase()) }.maxByOrNull { it.match.length }
    }

    /** Says the given transactions are (or, with [on] false, go back to possibly being) own transfers. */
    fun withNotTransfer(keys: Collection<String>, on: Boolean): MoneyOverrides =
        copy(notTransfers = if (on) notTransfers + keys else notTransfers - keys.toSet())

    /** Adds a rule, replacing one for the same payee text. Blank text is ignored. */
    fun withRule(match: String, category: SpendCategory): MoneyOverrides {
        val text = match.trim()
        if (text.isEmpty()) return this
        return copy(rules = rules.filterNot { it.match.equals(text, ignoreCase = true) } + PayeeRule(text, category))
    }

    fun withoutRule(match: String): MoneyOverrides =
        copy(rules = rules.filterNot { it.match.equals(match.trim(), ignoreCase = true) })

    /** Sets the category of one transaction; null goes back to automatic. */
    fun withTransaction(key: String, category: SpendCategory?): MoneyOverrides =
        copy(transactions = if (category == null) transactions - key else transactions + (key to category))

    companion object {
        val NONE = MoneyOverrides()
    }
}

/** Saves [MoneyOverrides] as text. Loading never fails: bad or missing text means no overrides. */
object MoneyOverridesCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(overrides: MoneyOverrides): String = json.encodeToString(MoneyOverrides.serializer(), overrides)

    fun decode(text: String?): MoneyOverrides {
        if (text.isNullOrBlank()) return MoneyOverrides.NONE
        return try {
            json.decodeFromString(MoneyOverrides.serializer(), text)
        } catch (_: Exception) {
            MoneyOverrides.NONE
        }
    }
}

/** What matching needs to know about one transaction. */
data class TransferCandidate(
    val key: String,
    val direction: Transaction.Direction,
    val amount: Double,
    val bank: String,
    val account: String?,
    /** When the text arrived (epoch millis). */
    val at: Long,
)

/**
 * Finds money moved between the user's own accounts: a debit and a credit of the same amount, a
 * few minutes apart, on different accounts. Each text joins at most one pair, the closest in time.
 * It is a guess, so the user can undo it on any transaction.
 */
object OwnTransfers {
    const val WINDOW_MILLIS = 10 * 60 * 1000L

    fun find(candidates: List<TransferCandidate>): Set<String> = pairs(candidates).keys

    /** Each paired transaction mapped to the one on the other side. */
    fun pairs(candidates: List<TransferCandidate>): Map<String, String> {
        val credits = candidates.filter { it.direction == Transaction.Direction.CREDIT }.toMutableList()
        val found = HashMap<String, String>()
        for (debit in candidates.filter { it.direction == Transaction.Direction.DEBIT }.sortedBy { it.at }) {
            val match = credits
                .filter { c ->
                    abs(c.amount - debit.amount) < 0.005 &&
                        abs(c.at - debit.at) <= WINDOW_MILLIS &&
                        !(c.bank == debit.bank && c.account == debit.account)
                }
                .minByOrNull { abs(it.at - debit.at) }
                ?: continue
            credits.remove(match)
            found[debit.key] = match.key
            found[match.key] = debit.key
        }
        return found
    }
}
