package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SenderIdTest {
    @Test fun `indian header with suffix`() {
        val s = SenderId.parse("VM-EXBANK-T")
        assertEquals("EXBANK", s.header)
        assertEquals(SenderSuffix.TRANSACTIONAL, s.suffix)
        assertTrue(s.isBusiness)
    }

    @Test fun `phone number`() {
        val s = SenderId.parse("+91 98000 00001")
        assertTrue(s.isPhoneNumber)
        assertFalse(s.isBusiness)
    }

    @Test fun `short code is business`() {
        val s = SenderId.parse("56789")
        assertFalse(s.isPhoneNumber)
        assertTrue(s.isBusiness)
    }
}
