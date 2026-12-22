package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** All sample texts are made up. */
class InsightsTest {
    private val received = LocalDate.of(2026, 12, 18)

    @Test fun telecomBill() {
        val bill = Insights.findBill("VM-AIRTEL", "Your Airtel bill of Rs 599.00 for 9800000001 is due on 25-Dec-26. Pay now at airtel.in/pay", received)!!
        assertEquals(599.0, bill.amount, 0.001)
        assertEquals(LocalDate.of(2026, 12, 25), bill.dueDate)
        assertEquals("Airtel", bill.biller)
    }

    @Test fun creditCardUsesTotalDue() {
        val bill = Insights.findBill("AD-HDFCBK", "HDFC Bank Credit Card XX4321 statement: Total due Rs 18,240.00, Min due Rs 912.00, due by 02-JAN-27.", received)!!
        assertEquals(18240.0, bill.amount, 0.001)
        assertEquals(LocalDate.of(2027, 1, 2), bill.dueDate)
    }

    @Test fun electricityWithNumericDate() {
        val bill = Insights.findBill("VM-BESCOM", "Electricity bill for RR no 123456 is Rs 1,240 for Nov-26. Due date 28-12-26.", received)!!
        assertEquals(1240.0, bill.amount, 0.001)
        assertEquals(LocalDate.of(2026, 12, 28), bill.dueDate)
        assertEquals("Bescom", bill.biller)
    }

    @Test fun dateWithoutYearRollsIntoNextYear() {
        val bill = Insights.findBill("VM-EXBANK", "Your credit card bill of Rs 4,560 is due on 05-Jan. Pay now.", received)!!
        assertEquals(LocalDate.of(2027, 1, 5), bill.dueDate)
    }

    @Test fun paymentConfirmationsAreNotBills() {
        assertNull(Insights.findBill("VM-AIRTEL", "Payment of Rs 599 received for your Airtel bill due on 25-Dec-26. Thank you!", received))
        assertNull(Insights.findBill("VM-SBIINB", "A/C X4321 debited by 250.0 on 18Dec26 trf to SWIGGY.", received))
    }

    @Test fun irctcTrain() {
        val trip = Insights.findTrip("PNR:4523456789,TRN:12951,DOJ:22-12-26,3A,NDLS-MMCT,Dep:16:55,\nRAHUL K,B2 34", received)!!
        assertEquals(TripKind.TRAIN, trip.kind)
        assertEquals("12951", trip.number)
        assertEquals("NDLS", trip.from)
        assertEquals("MMCT", trip.to)
        assertEquals(LocalDate.of(2026, 12, 22), trip.departureDate)
        assertEquals(LocalTime.of(16, 55), trip.departureTime)
        assertEquals("4523456789", trip.pnr)
    }

    @Test fun flight() {
        val trip = Insights.findTrip("Your IndiGo flight 6E 2134 BLR-DEL on 24 Dec is confirmed. Departs 06:15 hrs. PNR AB12CD. Web check-in is now open.", received)!!
        assertEquals(TripKind.FLIGHT, trip.kind)
        assertEquals("6E 2134", trip.number)
        assertEquals("BLR", trip.from)
        assertEquals("DEL", trip.to)
        assertEquals(LocalDate.of(2026, 12, 24), trip.departureDate)
        assertEquals(LocalTime.of(6, 15), trip.departureTime)
        assertEquals("AB12CD", trip.pnr)
    }

    @Test fun ordinaryTextsHaveNoTrips() {
        assertNull(Insights.findTrip("Rs 2000 withdrawn at ATM on 18-12-26.", received))
        assertNull(Insights.findTrip("Running late, see you at 6:30", received))
    }
}
