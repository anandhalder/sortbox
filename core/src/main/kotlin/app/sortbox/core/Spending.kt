package app.sortbox.core

/** What money was spent on, worked out from the merchant or payee name. */
enum class SpendCategory(val label: String) {
    FOOD("Food & dining"),
    GROCERIES("Groceries"),
    SHOPPING("Shopping"),
    TRAVEL("Travel & transport"),
    FUEL("Fuel"),
    BILLS("Bills & recharges"),
    ENTERTAINMENT("Entertainment"),
    HEALTH("Health"),
    EMI("EMI & loans"),
    CASH("Cash withdrawal"),
    TRANSFERS("Transfers to people"),

    /** Money moved between the user's own accounts; not spending and not income. */
    OWN_TRANSFER("Own transfer"),
    OTHER("Other"),
}

object Spending {
    private fun words(vararg w: String) = Regex("""\b(${w.joinToString("|")})""", RegexOption.IGNORE_CASE)

    private val rules = listOf(
        SpendCategory.CASH to words("atm", "cash withdrawal", "withdrawn at", "nfs"),
        SpendCategory.EMI to words("emi", "loan", "bajaj fin", "home credit"),
        SpendCategory.FOOD to words("swiggy", "zomato", "eatsure", "domino", "mcdonald", "kfc", "pizza", "starbucks", "cafe", "restaurant", "biryani", "chaayos", "haldiram"),
        SpendCategory.GROCERIES to words("bigbasket", "blinkit", "zepto", "instamart", "dmart", "d-mart", "jiomart", "more retail", "reliance fresh", "nature'?s basket", "grocer", "kirana", "supermarket"),
        SpendCategory.FUEL to words("petrol", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "bharat petroleum", "hp pay", "shell"),
        SpendCategory.TRAVEL to words("irctc", "uber", "ola", "rapido", "indigo", "air india", "akasa", "spicejet", "makemytrip", "goibibo", "redbus", "cleartrip", "ixigo", "fastag", "metro", "yatra"),
        SpendCategory.BILLS to words("airtel", "jio", "vodafone", "\\bvi\\b", "bsnl", "electricity", "bescom", "tata power", "adani", "mseb", "broadband", "recharge", "dth", "tata play", "gas", "water bill", "bill ?desk", "insurance", "lic"),
        SpendCategory.ENTERTAINMENT to words("netflix", "spotify", "hotstar", "jiocinema", "prime video", "youtube", "bookmyshow", "pvr", "inox", "district", "sonyliv", "zee5", "gaana"),
        SpendCategory.HEALTH to words("pharma", "apollo", "1mg", "netmeds", "medplus", "hospital", "clinic", "diagnostic", "lab", "practo", "cult\\.?fit"),
        SpendCategory.SHOPPING to words("amazon", "amzn", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "croma", "reliance digital", "decathlon", "ikea", "lenskart", "h&m", "zara", "westside", "lifestyle", "shoppers stop"),
    )
    /** A UPI handle or a plain name with no shop words is most likely a person. */
    private val vpa = Regex("""@[a-z]{2,}""", RegexOption.IGNORE_CASE)
    private val personName = Regex("""^[A-Za-z]+(?: [A-Za-z]+){0,3}$""")
    private val businessWords = words("pvt", "ltd", "limited", "llp", "store", "mart", "services", "enterprises", "traders", "solutions", "technologies", "india")

    fun categorize(transaction: Transaction, body: String = ""): SpendCategory {
        val payee = transaction.counterparty.orEmpty()
        val text = "$payee $body"
        rules.firstOrNull { (_, pattern) -> pattern.containsMatchIn(payee) }?.let { return it.first }
        rules.firstOrNull { (_, pattern) -> pattern.containsMatchIn(text) }?.let { return it.first }
        if (payee.isNotBlank() && !businessWords.containsMatchIn(payee) &&
            (vpa.containsMatchIn(payee) || personName.matches(payee.trim()))
        ) return SpendCategory.TRANSFERS
        return SpendCategory.OTHER
    }

    /** Identifies one bank text across restores, so a category set for it can be remembered. */
    fun key(address: String, dateMillis: Long, amount: Double): String =
        "$address|$dateMillis|${Math.round(amount * 100)}"

    /**
     * The category to show for a transaction. In order: a category set for this one transaction,
     * the longest payee rule that matches, a detected own transfer, then the built-in guess.
     * Money coming in is never spending, so only "own transfer" can apply to a credit.
     */
    fun resolve(
        transaction: Transaction,
        body: String,
        key: String,
        overrides: MoneyOverrides,
        ownTransfers: Set<String>,
    ): SpendCategory {
        overrides.transactions[key]?.let { return it }
        val debit = transaction.direction == Transaction.Direction.DEBIT
        val rule = overrides.ruleFor(transaction.counterparty)
        if (rule != null && (debit || rule.category == SpendCategory.OWN_TRANSFER)) return rule.category
        if (key in ownTransfers && key !in overrides.notTransfers) return SpendCategory.OWN_TRANSFER
        return if (debit) categorize(transaction, body) else SpendCategory.OTHER
    }

    /** Debits grouped by category, biggest first. */
    fun breakdown(items: List<Pair<Transaction, String>>): List<Pair<SpendCategory, Double>> =
        items.filter { it.first.direction == Transaction.Direction.DEBIT }
            .groupBy { categorize(it.first, it.second) }
            .mapValues { (_, list) -> list.sumOf { it.first.amount } }
            .entries.sortedByDescending { it.value }
            .map { it.key to it.value }
}

/** Writes transactions as CSV that opens cleanly in Excel and Google Sheets. */
object TransactionCsv {
    data class Row(val dateIso: String, val transaction: Transaction, val category: SpendCategory)

    fun write(rows: List<Row>): String = buildString {
        append("Date,Type,Amount,Category,Payee,Bank,Account,Balance\r\n")
        rows.forEach { r ->
            val t = r.transaction
            listOf(
                r.dateIso,
                if (t.direction == Transaction.Direction.DEBIT) "Debit" else "Credit",
                "%.2f".format(java.util.Locale.ROOT, t.amount),
                r.category.label,
                t.counterparty.orEmpty(),
                t.bank,
                t.account?.let { "XX$it" }.orEmpty(),
                t.balance?.let { "%.2f".format(java.util.Locale.ROOT, it) }.orEmpty(),
            ).joinTo(this, ",") { escape(it) }
            append("\r\n")
        }
    }

    private fun escape(value: String): String {
        // A leading = + - @ would run as a formula in a spreadsheet.
        val safe = if (value.isNotEmpty() && value[0] in "=+-@" && value.toDoubleOrNull() == null) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
