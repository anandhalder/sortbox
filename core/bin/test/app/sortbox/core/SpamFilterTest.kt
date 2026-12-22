package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamFilterTest {
    @Test fun phoneNumbersMatchOnLastTenDigits() {
        assertEquals("9876543210", SenderKeys.of("+91 98765 43210"))
        assertEquals("9876543210", SenderKeys.of("09876543210"))
        assertEquals("9876543210", SenderKeys.of("9876543210"))
    }

    @Test fun businessHeadersIgnoreOperatorPrefixAndSuffix() {
        assertEquals("HDFCBK", SenderKeys.of("VM-HDFCBK"))
        assertEquals("HDFCBK", SenderKeys.of("AD-HDFCBK-S"))
    }

    @Test fun blockedSenderIsSpamWhateverItSays() {
        val filter = SpamFilter(setOf("9876543210"), emptySet())
        assertTrue(filter.isSpam("+919876543210", "hello"))
        assertFalse(filter.isSpam("+919876543211", "hello"))
    }

    @Test fun blockedWordsMatchIgnoringCase() {
        val filter = SpamFilter(emptySet(), setOf("Lottery", " "))
        assertTrue(filter.isSpam("VM-RANDOM", "You won the LOTTERY!"))
        assertFalse(filter.isSpam("VM-RANDOM", "Your order shipped"))
    }
}
