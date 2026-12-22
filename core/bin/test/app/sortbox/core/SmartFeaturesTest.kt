package app.sortbox.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartFeaturesTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun readsShipmentUpdates() {
        val shipped = Deliveries.find(
            "VM-AMAZON-S",
            "Shipped: Your Amazon order #408-1234567-7654321 for 'Wireless Mouse' will be delivered by 23 Dec. Track: https://amzn.in/d/abc123",
            today,
        )!!
        assertEquals(ShipmentStatus.SHIPPED, shipped.status)
        assertEquals("Amazon", shipped.merchant)
        assertEquals("408-1234567-7654321", shipped.orderId)
        assertEquals(LocalDate.of(2026, 12, 23), shipped.expected)
        assertEquals("https://amzn.in/d/abc123", shipped.link)

        val ofd = Deliveries.find("AD-DELHVY", "Your Flipkart package with AWB 1234567890123 is out for delivery today. Pay Rs 499 cash.", today)
        assertEquals(ShipmentStatus.OUT_FOR_DELIVERY, ofd?.status)
        assertEquals("1234567890123", ofd?.trackingId)
        assertEquals("Flipkart", ofd?.merchant)
        assertEquals("Delhivery", Deliveries.find("AD-DELHVY", "Your parcel with AWB 99887766554 has been shipped", today)?.merchant)
        assertEquals(today, ofd?.expected)

        val done = Deliveries.find("JD-FLPKRT-S", "Delivered: Your order OD123456789012 has been delivered. Rate your experience.", today)
        assertEquals(ShipmentStatus.DELIVERED, done?.status)
        assertEquals("Flipkart", done?.merchant)

        val placed = Deliveries.find("VM-MYNTRA", "Thank you for your order! Order ID 1234-5678-9012 is confirmed and arriving by 27-Dec-26.", today)
        assertEquals(ShipmentStatus.ORDERED, placed?.status)
        assertEquals(LocalDate.of(2026, 12, 27), placed?.expected)

        assertNull(Deliveries.find("VM-HDFCBK", "Rs 499 debited from a/c XX1234 on 20-Dec-26 for order at Amazon. Avl bal Rs 10,000", today))
        assertNull(Deliveries.find("+919876543210", "Delivered the documents to your office today", today))
    }

    @Test
    fun warnsAboutScams() {
        assertNotNull(SpamCheck.check("+919812345678", "Dear customer your SBI KYC has expired, account will be blocked today. Update now http://sbi-kyc.xyz/u"))
        assertNotNull(SpamCheck.check("VM-OFFERS-P", "Congratulations! You have won Rs 25,00,000 in KBC lucky draw. Claim your prize now"))
        assertNotNull(SpamCheck.check("+917000000000", "Dear consumer your electricity will be disconnected tonight at 9.30 pm. Call 9876500000 immediately"))
        assertNotNull(SpamCheck.check("+918000000000", "Part time job, earn Rs 5000 daily from home. Whatsapp 98765 43210"))
        assertNull(SpamCheck.check("VM-HDFCBK-T", "Your account will be blocked if KYC is not updated. Visit branch."))
        assertNull(SpamCheck.check("+919876543210", "Hey, are you coming to dinner tonight?"))
        assertNull(SpamCheck.check("+919812345678", "You won the bet lol, lottery tickets on me", knownContact = true))
    }

    @Test
    fun suggestsReplies() {
        assertEquals("You're welcome!", SmartReplies.suggest("+919876543210", "Thanks a lot for yesterday").first())
        assertTrue(SmartReplies.suggest("+919876543210", "Are you free tonight?").contains("Yes, I'm free"))
        assertEquals(listOf("Yes", "No", "Will let you know"), SmartReplies.suggest("+919876543210", "Did you get the book?"))
        assertTrue(SmartReplies.suggest("VM-HDFCBK", "Thanks for banking with us").isEmpty())
        assertTrue(SmartReplies.suggest("+919876543210", "Your OTP is 482913").isEmpty())
        assertTrue(SmartReplies.suggest("+919876543210", "See you there").isEmpty())
    }
}
