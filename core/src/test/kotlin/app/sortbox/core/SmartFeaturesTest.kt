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
        assertEquals(listOf("Yes", "No", "Not sure"), SmartReplies.suggest("+919876543210", "Did you get the book?"))
        assertTrue(SmartReplies.suggest("VM-HDFCBK", "Thanks for banking with us").isEmpty())
        assertTrue(SmartReplies.suggest("+919876543210", "Your OTP is 482913").isEmpty())
    }

    @Test
    fun repliesFollowTheText() {
        // "A or B?" offers both options first.
        assertEquals(listOf("Tea", "Coffee"), SmartReplies.suggest("+919876543210", "Tea or coffee?").take(2))
        // Several matches share the slots, at most three replies.
        val mixed = SmartReplies.suggest("+919876543210", "Thanks! Are you free tonight?")
        assertEquals("You're welcome!", mixed.first())
        assertTrue(mixed.contains("Yes, I'm free"))
        assertTrue(mixed.size <= 3)
        // Plain statements still get something, and different texts get different replies.
        assertEquals("See you!", SmartReplies.suggest("+919876543210", "See you there").first())
        assertTrue(SmartReplies.suggest("+919876543210", "I'm stuck in traffic").contains("No problem"))
        assertTrue(SmartReplies.suggest("+919876543210", "The meeting notes are in the shared folder").isNotEmpty())
        assertTrue(SmartReplies.suggest("+919876543210", "Good news, I got the job").contains("Congratulations!"))
    }

    private fun them(text: String, at: Long) = SmartReplies.Turn(text, fromMe = false, at = at)
    private fun me(text: String, at: Long) = SmartReplies.Turn(text, fromMe = true, at = at)

    @Test
    fun repliesFollowTheConversation() {
        val phone = "+919876543210"
        // Your own earlier answer to a similar text comes first, even in Hinglish no rule knows.
        val history = listOf(
            them("Gym chalega aaj shaam?", 1_000), me("Haan bro 6 baje", 2_000),
            them("Movie dekhni hai", 10_000), me("Kal pakka", 11_000),
            them("Gym chalega kal shaam?", 20_000),
        )
        assertEquals("Haan bro 6 baje", SmartReplies.suggest(phone, history).first())
        // Nothing to answer when you sent the last text.
        assertTrue(SmartReplies.suggest(phone, history + me("Done", 30_000)).isEmpty())
        // Earlier unanswered texts count too, not only the newest one.
        val twoTexts = listOf(them("Thanks for the help yesterday", 1_000), them("Haha", 2_000))
        assertTrue(SmartReplies.suggest(phone, twoTexts).contains("You're welcome!"))
        // Different texts give different suggestions instead of one fixed set.
        assertTrue(SmartReplies.suggest(phone, listOf(them("Kaha ho?", 1_000))).contains("Ghar pe hoon"))
        assertTrue(SmartReplies.suggest(phone, listOf(them("Kab aaoge?", 1_000))).contains("10 min mein"))
        // What you just sent isn't offered again.
        val repeat = listOf(them("ok", 1_000), me("👍", 2_000), them("cool", 3_000))
        assertTrue("👍" !in SmartReplies.suggest(phone, repeat))
    }
}
