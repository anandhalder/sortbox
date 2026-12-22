package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendingTest {
    private fun debit(payee: String?, amount: Double = 100.0) =
        Transaction(Transaction.Direction.DEBIT, amount, "HDFCBK", "1234", null, payee)

    @Test
    fun categorizesPayees() {
        assertEquals(SpendCategory.FOOD, Spending.categorize(debit("SWIGGY")))
        assertEquals(SpendCategory.GROCERIES, Spending.categorize(debit("Blinkit Commerce Pvt Ltd")))
        assertEquals(SpendCategory.SHOPPING, Spending.categorize(debit("AMAZON")))
        assertEquals(SpendCategory.TRAVEL, Spending.categorize(debit("UBER INDIA")))
        assertEquals(SpendCategory.BILLS, Spending.categorize(debit("Airtel Payments")))
        assertEquals(SpendCategory.TRANSFERS, Spending.categorize(debit("ravi.kumar@okicici")))
        assertEquals(SpendCategory.TRANSFERS, Spending.categorize(debit("Priya Sharma")))
        assertEquals(SpendCategory.CASH, Spending.categorize(debit(null), "Rs 2000 withdrawn at ATM S1AW1234"))
        assertEquals(SpendCategory.OTHER, Spending.categorize(debit("XYZ TRADERS")))
    }

    @Test
    fun breaksDownDebitsOnly() {
        val credit = Transaction(Transaction.Direction.CREDIT, 5000.0, "SBIINB", null, null, "ACME")
        val result = Spending.breakdown(listOf(debit("SWIGGY", 300.0) to "", debit("ZOMATO", 200.0) to "", debit("AMAZON", 900.0) to "", credit to ""))
        assertEquals(listOf(SpendCategory.SHOPPING to 900.0, SpendCategory.FOOD to 500.0), result)
    }

    @Test
    fun writesSafeCsv() {
        val csv = TransactionCsv.write(
            listOf(
                TransactionCsv.Row("2026-12-20", debit("Shop, \"Best\"", 1299.5), SpendCategory.SHOPPING),
                TransactionCsv.Row("2026-12-19", debit("=HYPERLINK(evil)", 10.0), SpendCategory.OTHER),
            ),
        )
        val lines = csv.trimEnd().split("\r\n")
        assertEquals("Date,Type,Amount,Category,Payee,Bank,Account,Balance", lines[0])
        assertEquals("2026-12-20,Debit,1299.50,Shopping,\"Shop, \"\"Best\"\"\",HDFCBK,XX1234,", lines[1])
        assertTrue(lines[2].contains(",'=HYPERLINK(evil),"))
    }
}
