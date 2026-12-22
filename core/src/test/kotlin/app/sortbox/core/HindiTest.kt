package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HindiTest {
    private val classifier = MessageClassifier()

    @Test
    fun readsHindiCodes() {
        assertEquals("482913", OtpExtractor.extract("आपका ओटीपी 482913 है। इसे किसी के साथ साझा न करें।"))
        assertEquals("7351", OtpExtractor.extract("सत्यापन कोड ७३५१ है"))
        assertEquals(Category.OTP, classifier.classify("VM-SBIOTP", "आपका ओटीपी 482913 है। इसे किसी के साथ साझा न करें।").category)
    }

    @Test
    fun sortsHindiTransactionsAndOffers() {
        assertEquals(
            Category.TRANSACTIONS,
            classifier.classify("JD-SBIINB", "आपके खाते XX1234 से रु.500.00 डेबिट किए गए हैं। उपलब्ध शेष रु.9,500.00").category,
        )
        assertEquals(
            Category.PROMOTIONS,
            classifier.classify("VM-SHOPIN", "शानदार ऑफर! सभी कपड़ों पर 50% छूट, अभी खरीदें").category,
        )
        assertEquals(
            Category.TRANSACTIONS,
            classifier.classify("JD-PNBSMS", "Aapke khate se Rs 200 debit hue. Bhugtan safal.").category,
        )
    }

    @Test
    fun parsesHindiMoneyAndScams() {
        val tx = Money.parse("JD-SBIINB", "आपके खाते XX1234 से रु.500.00 डेबिट किए गए हैं। उपलब्ध शेष रु.9,500.00")!!
        assertEquals(Transaction.Direction.DEBIT, tx.direction)
        assertEquals(500.0, tx.amount, 0.001)
        assertEquals(9500.0, tx.balance!!, 0.001)
        val credit = Money.parse("JD-SBIINB", "आपके खाते में रु.2,000 जमा किए गए हैं")!!
        assertEquals(Transaction.Direction.CREDIT, credit.direction)
        assertNotNull(SpamCheck.check("+919800000000", "आपकी केवाईसी समाप्त हो गई है, खाता ब्लॉक होगा। अपडेट करें http://kyc-sbi.xyz"))
        assertNotNull(SpamCheck.check("+919800000001", "प्रिय उपभोक्ता आज रात आपकी बिजली काट दी जाएगी। तुरंत कॉल करें 9876500000"))
    }
}
