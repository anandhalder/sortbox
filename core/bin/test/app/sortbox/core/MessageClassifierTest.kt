package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** All sample messages are made up for testing. None are real messages. */
class MessageClassifierTest {
    private val classifier = MessageClassifier()

    private fun cat(address: String, body: String, contact: Boolean = false) =
        classifier.classify(address, body, contact).category

    @Test fun `saved contact is personal even with promo words`() {
        assertEquals(Category.PERSONAL, cat("+919800000001", "Big sale at the mall, 50% off, come shop now!", contact = true))
    }

    @Test fun `plain chat from a number is personal`() {
        assertEquals(Category.PERSONAL, cat("+919800000002", "Running 10 mins late, order me a coffee?"))
    }

    @Test fun `otp from bank header is otp`() {
        val c = classifier.classify("AX-EXBANK-S", "123456 is your OTP for txn of Rs 2,500.00 at SHOPCO. Do not share it with anyone.")
        assertEquals(Category.OTP, c.category)
        assertEquals("123456", c.otp)
    }

    @Test fun `promotional suffix is promotions`() {
        assertEquals(Category.PROMOTIONS, cat("VK-SHOPCO-P", "Your weekend just got better. Explore new arrivals."))
    }

    @Test fun `service suffix is transactions`() {
        assertEquals(Category.TRANSACTIONS, cat("JD-EXBANK-S", "Rs.1,200.00 debited from A/c XX1234 on 02-12-26 to VPA shop@upi. Avl Bal Rs 9,800.00"))
    }

    @Test fun `service header sending an obvious ad is promotions`() {
        assertEquals(Category.PROMOTIONS, cat("JD-EXTEL-S", "Exclusive offer! Get 30% off on annual plans. Hurry, limited time. T&C apply"))
    }

    @Test fun `header without suffix uses keywords`() {
        assertEquals(Category.TRANSACTIONS, cat("VM-EXBANK", "Your credit card bill of Rs 4,560 is due on 15-Dec. Pay now to avoid charges."))
        assertEquals(Category.PROMOTIONS, cat("VM-SHOPCO", "Flat 500 cashback on your next order! Use promo code SAVE500. Shop now"))
    }

    @Test fun `short code with no keywords defaults to transactions`() {
        assertEquals(Category.TRANSACTIONS, cat("56789", "Your request has been registered."))
    }

    @Test fun `travel booking is transactions`() {
        assertEquals(Category.TRANSACTIONS, cat("AD-EXRAIL", "PNR 1234567890, Train 12345, 20-Dec, SL, S4 32. Booking confirmed."))
    }

    @Test fun `phone number spam with clear promo is promotions`() {
        assertEquals(Category.PROMOTIONS, cat("+919800000003", "Pre-approved loan of 5 lakh! Click the link to claim. Limited time offer."))
    }

    @Test fun `user rule beats everything`() {
        val withRule = MessageClassifier(userRules = mapOf("SHOPCO" to Category.TRANSACTIONS))
        assertEquals(Category.TRANSACTIONS, withRule.classify("VK-SHOPCO-P", "50% off today only").category)
    }

    @Test fun `international alphanumeric sender works`() {
        assertEquals(Category.OTP, cat("ExampleApp", "Your ExampleApp verification code is 482-913"))
        assertEquals(Category.PROMOTIONS, cat("ShopCo", "Black Friday sale! 40% off everything. Reply STOP to opt out"))
    }
}
