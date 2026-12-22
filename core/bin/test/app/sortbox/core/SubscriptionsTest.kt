package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SubscriptionsTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun readsMandateTexts() {
        val r = Subscriptions.findMandate(
            "VM-HDFCBK",
            "UPI AutoPay: Rs 649.00 for Netflix will be debited from your A/c XX1234 on 24-12-26. To cancel visit your UPI app.",
            today,
        )!!
        assertEquals("Netflix", r.payee)
        assertEquals(649.0, r.amount, 0.001)
        assertEquals(LocalDate.of(2026, 12, 24), r.date)

        val si = Subscriptions.findMandate(
            "AD-ICICIB-S",
            "Standing instruction of INR 1,499 towards Acme Gym is scheduled on 02 Jan 2027 on your ICICI Bank Credit Card XX9001.",
            today,
        )!!
        assertEquals("Acme Gym", si.payee)
        assertEquals(LocalDate.of(2027, 1, 2), si.date)

        assertNull(Subscriptions.findMandate("VM-HDFCBK", "Rs 649.00 debited from A/c XX1234 to Netflix on 24-11-26", today))
        assertNull(Subscriptions.findMandate("VM-OFFERS", "Get 50% off your subscription! Offer ends on 25-12-26", today))
    }

    @Test
    fun spotsMonthlyPayments() {
        fun tx(payee: String, amount: Double) = Transaction(Transaction.Direction.DEBIT, amount, "HDFCBK", "1234", null, payee)
        val history = listOf(
            LocalDate.of(2026, 9, 5) to tx("SPOTIFY", 119.0),
            LocalDate.of(2026, 10, 5) to tx("SPOTIFY", 119.0),
            LocalDate.of(2026, 11, 5) to tx("SPOTIFY", 119.0),
            LocalDate.of(2026, 10, 1) to tx("SWIGGY", 300.0),
            LocalDate.of(2026, 10, 3) to tx("SWIGGY", 450.0),
            LocalDate.of(2026, 11, 20) to tx("Gym", 1500.0),
        )
        val found = Subscriptions.detectRecurring(history)
        assertEquals(1, found.size)
        assertEquals("SPOTIFY", found[0].payee)
        assertEquals(3, found[0].times)
        assertEquals(LocalDate.of(2026, 12, 5), found[0].next)
        assertTrue(Subscriptions.detectRecurring(emptyList()).isEmpty())
    }
}
