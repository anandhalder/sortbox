package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** All sample texts are made up. */
class MoneyTest {
    @Test fun bankDebitWithBalance() {
        val t = Money.parse("AD-HDFCBK-S", "Rs 2,500.00 debited from A/c XX1234 on 17-12-26 to VPA swiggy@icici. Avl Bal Rs 10,000.00")!!
        assertEquals(Transaction.Direction.DEBIT, t.direction)
        assertEquals(2500.0, t.amount, 0.001)
        assertEquals("1234", t.account)
        assertEquals(10000.0, t.balance!!, 0.001)
        assertEquals("HDFCBK", t.bank)
        assertEquals("swiggy@icici", t.counterparty)
    }

    @Test fun creditWithAvailableBalance() {
        val t = Money.parse("VM-SBIINB", "Dear Customer, INR 45,000.00 credited to your A/c No XXXXXX5678 on 01Dec26 by NEFT from ACME PVT LTD. Available Balance: INR 61,250.50")!!
        assertEquals(Transaction.Direction.CREDIT, t.direction)
        assertEquals(45000.0, t.amount, 0.001)
        assertEquals("5678", t.account)
        assertEquals(61250.5, t.balance!!, 0.001)
    }

    @Test fun cardSpend() {
        val t = Money.parse("JM-ICICIB", "INR 1,299.00 spent on ICICI Bank Card XX4321 at AMAZON on 18-Dec-26.")!!
        assertEquals(Transaction.Direction.DEBIT, t.direction)
        assertEquals(1299.0, t.amount, 0.001)
        assertEquals("4321", t.account)
        assertEquals("AMAZON", t.counterparty)
        assertNull(t.balance)
    }

    @Test fun notTransactions() {
        assertNull(Money.parse("JD-GOOGLE", "G-482913 is your Google verification code."))
        assertNull(Money.parse("AD-HDFCBK", "Rs 599 will be debited from your account on 25-Dec for your SIP."))
        assertNull(Money.parse("VM-AIRTEL", "Your Airtel bill of Rs 599.00 is due on 25-Dec-26."))
        assertNull(Money.parse("JD-PAYTMB", "Payment of Rs 200 failed. Money will be refunded if debited."))
    }

    @Test fun movieBooking() {
        val e = Insights.findEvent(
            "VM-BMSHOW",
            LocalDate.of(2026, 12, 18),
        )
        assertNull(e)
        val ev = Insights.findEvent(
            "Your tickets are booked for Galaxy Quest 2 on Sat, 26 Dec 2026 at PVR Phoenix Mall, Screen 3, 07:30 PM. Seats: F7, F8. Booking ID: BMS8X2K9",
            LocalDate.of(2026, 12, 18),
        )!!
        assertEquals("Galaxy Quest 2", ev.title)
        assertEquals(LocalDate.of(2026, 12, 26), ev.date)
        assertEquals(LocalTime.of(19, 30), ev.time)
        assertEquals("BMS8X2K9", ev.bookingId)
        assertEquals("PVR Phoenix Mall", ev.venue)
    }
}
