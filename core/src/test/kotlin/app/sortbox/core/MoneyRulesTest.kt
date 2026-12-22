package app.sortbox.core

import app.sortbox.core.Transaction.Direction.CREDIT
import app.sortbox.core.Transaction.Direction.DEBIT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyRulesTest {
    private fun tx(
        direction: Transaction.Direction = DEBIT,
        payee: String? = "SWIGGY",
        amount: Double = 500.0,
        bank: String = "HDFCBK",
        account: String? = "1234",
    ) = Transaction(direction, amount, bank, account, balance = null, counterparty = payee)

    private val min = 60_000L

    // --- which category wins --------------------------------------------------------------

    @Test
    fun withNoRulesTheBuiltInGuessIsUsed() {
        assertEquals(SpendCategory.FOOD, Spending.resolve(tx(), "", "k", MoneyOverrides.NONE, emptySet()))
    }

    @Test
    fun aPayeeRuleBeatsTheBuiltInGuessAndIsCaseInsensitive() {
        val overrides = MoneyOverrides().withRule("swiggy", SpendCategory.OTHER)
        assertEquals(SpendCategory.OTHER, Spending.resolve(tx(payee = "SWIGGY INSTAMART"), "", "k", overrides, emptySet()))
    }

    @Test
    fun theLongestMatchingRuleWins() {
        val overrides = MoneyOverrides()
            .withRule("swiggy", SpendCategory.FOOD)
            .withRule("swiggy instamart", SpendCategory.GROCERIES)
        assertEquals(SpendCategory.GROCERIES, Spending.resolve(tx(payee = "Swiggy Instamart"), "", "k", overrides, emptySet()))
        assertEquals(SpendCategory.FOOD, Spending.resolve(tx(payee = "Swiggy Dineout"), "", "k", overrides, emptySet()))
    }

    @Test
    fun aSingleTransactionOverrideBeatsEverything() {
        val overrides = MoneyOverrides()
            .withRule("swiggy", SpendCategory.GROCERIES)
            .withTransaction("k", SpendCategory.HEALTH)
        assertEquals(SpendCategory.HEALTH, Spending.resolve(tx(), "", "k", overrides, setOf("k")))
        // Another payment to the same payee still follows the rule.
        assertEquals(SpendCategory.GROCERIES, Spending.resolve(tx(), "", "other", overrides, emptySet()))
    }

    @Test
    fun rulesCanBeReplacedAndRemoved() {
        val once = MoneyOverrides().withRule("Rent", SpendCategory.BILLS).withRule("rent", SpendCategory.OTHER)
        assertEquals(1, once.rules.size)
        assertEquals(SpendCategory.OTHER, once.rules.single().category)
        assertTrue(once.withoutRule("RENT").rules.isEmpty())
        assertTrue(MoneyOverrides().withTransaction("k", SpendCategory.FOOD).withTransaction("k", null).transactions.isEmpty())
    }

    @Test
    fun blankRulesAreIgnored() {
        assertTrue(MoneyOverrides().withRule("   ", SpendCategory.FOOD).rules.isEmpty())
    }

    @Test
    fun creditsAreOtherUnlessMarkedAsOwnTransfers() {
        val credit = tx(direction = CREDIT, payee = "ACME CORP")
        assertEquals(SpendCategory.OTHER, Spending.resolve(credit, "", "k", MoneyOverrides.NONE, emptySet()))
        // A category rule for spending does not turn a credit into spending.
        assertEquals(SpendCategory.OTHER, Spending.resolve(credit, "", "k", MoneyOverrides().withRule("acme", SpendCategory.FOOD), emptySet()))
        // But "this payee is me" applies to money coming in too.
        assertEquals(SpendCategory.OWN_TRANSFER, Spending.resolve(credit, "", "k", MoneyOverrides().withRule("acme", SpendCategory.OWN_TRANSFER), emptySet()))
    }

    @Test
    fun detectedTransfersAreOwnTransfersUnlessOverridden() {
        assertEquals(SpendCategory.OWN_TRANSFER, Spending.resolve(tx(payee = "SBI"), "", "k", MoneyOverrides.NONE, setOf("k")))
        assertEquals(SpendCategory.SHOPPING, Spending.resolve(tx(payee = "SBI"), "", "k", MoneyOverrides().withTransaction("k", SpendCategory.SHOPPING), setOf("k")))
    }

    // --- own transfers ----------------------------------------------------------------------

    private fun candidate(key: String, direction: Transaction.Direction, amount: Double, bank: String, account: String?, at: Long) =
        TransferCandidate(key, direction, amount, bank, account, at)

    @Test
    fun aDebitAndACreditOfTheSameAmountOnDifferentAccountsArePaired() {
        val found = OwnTransfers.find(
            listOf(
                candidate("out", DEBIT, 10_000.0, "HDFCBK", "1234", 1_000 * min),
                candidate("in", CREDIT, 10_000.0, "SBIINB", "5678", 1_002 * min),
            ),
        )
        assertEquals(setOf("out", "in"), found)
    }

    @Test
    fun differentAmountsOrTooFarApartAreNotPaired() {
        assertTrue(
            OwnTransfers.find(
                listOf(
                    candidate("out", DEBIT, 10_000.0, "HDFCBK", "1234", 1_000 * min),
                    candidate("in", CREDIT, 9_999.0, "SBIINB", "5678", 1_001 * min),
                ),
            ).isEmpty(),
        )
        assertTrue(
            OwnTransfers.find(
                listOf(
                    candidate("out", DEBIT, 10_000.0, "HDFCBK", "1234", 1_000 * min),
                    candidate("in", CREDIT, 10_000.0, "SBIINB", "5678", 1_011 * min),
                ),
            ).isEmpty(),
        )
    }

    @Test
    fun theSameAccountOnBothSidesIsNotATransfer() {
        assertTrue(
            OwnTransfers.find(
                listOf(
                    candidate("out", DEBIT, 500.0, "HDFCBK", "1234", 1_000 * min),
                    candidate("in", CREDIT, 500.0, "HDFCBK", "1234", 1_001 * min),
                ),
            ).isEmpty(),
        )
    }

    @Test
    fun twoAccountsAtTheSameBankStillCount() {
        val found = OwnTransfers.find(
            listOf(
                candidate("out", DEBIT, 500.0, "HDFCBK", "1234", 1_000 * min),
                candidate("in", CREDIT, 500.0, "HDFCBK", "9999", 1_001 * min),
            ),
        )
        assertEquals(setOf("out", "in"), found)
    }

    @Test
    fun eachTextIsPairedOnlyOnceAndTheClosestInTimeWins() {
        val found = OwnTransfers.find(
            listOf(
                candidate("out", DEBIT, 700.0, "HDFCBK", "1234", 1_000 * min),
                candidate("in-near", CREDIT, 700.0, "SBIINB", "5678", 1_001 * min),
                candidate("in-far", CREDIT, 700.0, "ICICIB", "4321", 1_008 * min),
            ),
        )
        assertEquals(setOf("out", "in-near"), found)
        assertFalse("in-far" in found)
    }

    @Test
    fun keysIdentifyATransactionByItsAddressTimeAndAmount() {
        assertEquals(Spending.key("VM-HDFCBK", 1_700_000_000_000L, 1250.0), Spending.key("VM-HDFCBK", 1_700_000_000_000L, 1250.0))
        assertFalse(Spending.key("VM-HDFCBK", 1_700_000_000_000L, 1250.0) == Spending.key("VM-HDFCBK", 1_700_000_000_001L, 1250.0))
        assertFalse(Spending.key("VM-HDFCBK", 1_700_000_000_000L, 1250.0) == Spending.key("VM-HDFCBK", 1_700_000_000_000L, 1250.5))
    }

    // --- saving -------------------------------------------------------------------------------

    @Test
    fun aRejectedTransferFallsBackToTheNormalCategory() {
        val overrides = MoneyOverrides().withNotTransfer(listOf("k"), true)
        assertEquals(SpendCategory.FOOD, Spending.resolve(tx(), "", "k", overrides, setOf("k")))
        // Other transactions in the same pair set are unaffected.
        assertEquals(SpendCategory.OWN_TRANSFER, Spending.resolve(tx(), "", "j", overrides, setOf("j")))
        assertTrue(overrides.withNotTransfer(listOf("k"), false).notTransfers.isEmpty())
    }

    @Test
    fun pairsSayWhoIsOnTheOtherSideOfATransfer() {
        val pairs = OwnTransfers.pairs(
            listOf(
                candidate("out", DEBIT, 10_000.0, "HDFCBK", "1234", 1_000 * min),
                candidate("in", CREDIT, 10_000.0, "SBIINB", "5678", 1_002 * min),
                candidate("lone", DEBIT, 42.0, "HDFCBK", "1234", 1_003 * min),
            ),
        )
        assertEquals(mapOf("out" to "in", "in" to "out"), pairs)
    }

    @Test
    fun theRuleThatAppliesToAPayeeCanBeLookedUp() {
        val overrides = MoneyOverrides().withRule("swiggy", SpendCategory.FOOD).withRule("swiggy instamart", SpendCategory.GROCERIES)
        assertEquals("swiggy instamart", overrides.ruleFor("SWIGGY INSTAMART PVT")?.match)
        assertEquals("swiggy", overrides.ruleFor("Swiggy")?.match)
        assertEquals(null, overrides.ruleFor("Zomato"))
        assertEquals(null, overrides.ruleFor(null))
    }

    @Test
    fun overridesSurviveASaveAndLoad() {
        val overrides = MoneyOverrides()
            .withRule("swiggy", SpendCategory.GROCERIES)
            .withTransaction("VM-HDFCBK|1700000000000|125000", SpendCategory.OWN_TRANSFER)
            .withNotTransfer(listOf("a|1|100", "b|2|100"), true)
        assertEquals(overrides, MoneyOverridesCodec.decode(MoneyOverridesCodec.encode(overrides)))
    }

    @Test
    fun garbageOrEmptyTextLoadsAsNoOverrides() {
        assertEquals(MoneyOverrides.NONE, MoneyOverridesCodec.decode(null))
        assertEquals(MoneyOverrides.NONE, MoneyOverridesCodec.decode(""))
        assertEquals(MoneyOverrides.NONE, MoneyOverridesCodec.decode("not json {"))
    }

    @Test
    fun backupsCarryTheOverridesAndOldBackupsStillLoad() {
        val overrides = MoneyOverrides().withRule("rent", SpendCategory.BILLS).withTransaction("k", SpendCategory.FOOD)
        val backup = Backup(
            exportedAt = 1L,
            moneyRules = overrides.rules,
            moneyTransactions = overrides.transactions,
            moneyNotTransfers = listOf("x|1|100"),
        )
        val decoded = BackupCodec.decode(BackupCodec.encode(backup))
        assertEquals(overrides.rules, decoded.moneyRules)
        assertEquals(overrides.transactions, decoded.moneyTransactions)
        assertEquals(listOf("x|1|100"), decoded.moneyNotTransfers)
        // A backup made before this feature has neither field.
        val old = BackupCodec.decode("""{"version":1,"exportedAt":1}""")
        assertTrue(old.moneyRules.isEmpty() && old.moneyTransactions.isEmpty() && old.moneyNotTransfers.isEmpty())
    }
}
