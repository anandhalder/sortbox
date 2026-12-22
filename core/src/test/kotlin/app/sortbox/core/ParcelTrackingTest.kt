package app.sortbox.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParcelTrackingTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val day = 86_400_000L

    private fun find(address: String, body: String) = Deliveries.find(address, body, today)!!

    // --- extra states -------------------------------------------------------------------

    @Test
    fun readsFailedAttempt() {
        val s = find("AD-DELHVY", "Delivery attempt unsuccessful for your parcel with AWB 1234567890123. We will retry tomorrow.")
        assertEquals(ShipmentStatus.ATTEMPT_FAILED, s.status)
        assertEquals("1234567890123", s.trackingId)
        assertNull(s.expected)
        assertEquals(ShipmentStatus.ATTEMPT_FAILED, find("VM-XPRESB", "We could not deliver your shipment AWB XB98765432101 as the customer was unavailable.").status)
    }

    @Test
    fun readsReturnToSeller() {
        assertEquals(ShipmentStatus.RETURNED, find("AD-DELHVY", "Your parcel AWB 1234567890123 is being returned to seller (RTO).").status)
        assertEquals(ShipmentStatus.RETURNED, find("VM-AMAZON", "Your order 408-1234567-7654321 has been returned to the seller.").status)
    }

    @Test
    fun readsPickupPointAndKeepsItsCode() {
        val s = find("VM-AMAZON", "Your Amazon package is ready for pickup at the locker. Use OTP 482913 to collect your order 408-1234567-7654321.")
        assertEquals(ShipmentStatus.READY_FOR_PICKUP, s.status)
        assertEquals("482913", s.deliveryCode)
    }

    @Test
    fun showsDeliveryCodeOnlyWhenOutForDelivery() {
        val ofd = find("AD-DELHVY", "Your Flipkart order OD123456789012 is out for delivery. Share OTP 4821 with the delivery partner.")
        assertEquals(ShipmentStatus.OUT_FOR_DELIVERY, ofd.status)
        assertEquals("4821", ofd.deliveryCode)
        assertNull(find("AD-DELHVY", "Your parcel with AWB 1234567890123 is out for delivery today.").deliveryCode)
    }

    @Test
    fun marketingTalkOfReturnsIsNotAParcel() {
        assertNull(Deliveries.find("VM-MYNTRA", "Easy returns on every order! Shop now and save big.", today))
    }

    // --- grouping -------------------------------------------------------------------------

    private fun event(address: String, body: String, daysAgo: Long) =
        ShipmentEvent(Deliveries.find(address, body, today)!!, 1_000_000_000_000L - daysAgo * day)

    @Test
    fun oneParcelAcrossItsTextsHasATimeline() {
        val events = listOf(
            event("VM-AMAZON", "Thank you for your order! Order #408-1234567-7654321 is confirmed.", 6),
            event("VM-AMAZON", "Shipped: Your Amazon order #408-1234567-7654321 will be delivered by 23 Dec.", 4),
            event("VM-AMAZON", "Your Amazon order #408-1234567-7654321 is out for delivery today.", 0),
        )
        val parcels = Parcels.group(events.shuffled())
        assertEquals(1, parcels.size)
        val p = parcels.single()
        assertEquals(ShipmentStatus.OUT_FOR_DELIVERY, p.status)
        assertEquals(listOf(ShipmentStatus.ORDERED, ShipmentStatus.SHIPPED, ShipmentStatus.OUT_FOR_DELIVERY), p.timeline.map { it.status })
        assertEquals("408-1234567-7654321", p.orderId)
        assertTrue(p.isActive)
    }

    @Test
    fun shopTextAndCourierTextJoinWhenTheyShareAnId() {
        val shop = event("VM-FLPKRT", "Shipped: Your Flipkart order OD123456789012 with AWB 1234567890123 will be delivered by 23 Dec.", 3)
        val courier = event("AD-DELHVY", "Your parcel with AWB 1234567890123 is out for delivery today.", 0)
        val parcels = Parcels.group(listOf(shop, courier))
        assertEquals(1, parcels.size)
        val p = parcels.single()
        assertEquals("OD123456789012", p.orderId)
        assertEquals("1234567890123", p.trackingId)
        assertEquals(ShipmentStatus.OUT_FOR_DELIVERY, p.status)
    }

    @Test
    fun parcelsWithNothingInCommonStaySeparate() {
        val a = event("VM-AMAZON", "Your Amazon order #408-1234567-7654321 is out for delivery today.", 0)
        val b = event("VM-MYNTRA", "Thank you for your order! Order ID 1234-5678-9012 is confirmed.", 1)
        assertEquals(2, Parcels.group(listOf(a, b)).size)
    }

    @Test
    fun deliveredAndReturnedParcelsAreFinished() {
        val done = Parcels.group(listOf(event("JD-FLPKRT-S", "Delivered: Your order OD123456789012 has been delivered.", 0))).single()
        assertFalse(done.isActive)
        val back = Parcels.group(listOf(event("AD-DELHVY", "Your parcel AWB 1234567890123 is being returned to seller (RTO).", 0))).single()
        assertFalse(back.isActive)
        val failed = Parcels.group(listOf(event("AD-DELHVY", "Delivery attempt unsuccessful for your parcel with AWB 1234567890123.", 0))).single()
        assertTrue(failed.isActive)
    }

    @Test
    fun newestTextDecidesTheCodeAndTheLinkSurvivesFromAnEarlierText() {
        val shipped = event("VM-AMAZON", "Shipped: Your Amazon order #408-1234567-7654321 will be delivered by 23 Dec. Track: https://amzn.in/d/abc123", 3)
        val ofd = event("VM-AMAZON", "Your Amazon order #408-1234567-7654321 is out for delivery. Share OTP 4821 with the delivery partner.", 0)
        val p = Parcels.group(listOf(shipped, ofd)).single()
        assertEquals("4821", p.deliveryCode)
        assertEquals("https://amzn.in/d/abc123", p.link)
    }

    @Test
    fun activeParcelsComeFirstNewestFirst() {
        val delivered = event("JD-FLPKRT-S", "Delivered: Your order OD123456789012 has been delivered.", 0)
        val olderActive = event("VM-AMAZON", "Shipped: Your Amazon order #408-1234567-7654321 will be delivered by 23 Dec.", 5)
        val newerActive = event("VM-MYNTRA", "Thank you for your order! Order ID 1234-5678-9012 is confirmed.", 2)
        val order = Parcels.group(listOf(delivered, olderActive, newerActive)).map { it.merchant }
        assertEquals(listOf("Myntra", "Amazon", "Flipkart"), order)
    }
}
