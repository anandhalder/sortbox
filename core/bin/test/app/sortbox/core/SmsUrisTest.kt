package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsUrisTest {
    @Test fun singleRecipient() {
        assertEquals(SmsLink(listOf("+919876543210"), null), SmsUris.parse("smsto:+919876543210"))
    }

    @Test fun keepsPlusAndDecodesSpaces() {
        assertEquals(listOf("+91 98765 43210"), SmsUris.parse("smsto:%2B91%2098765%2043210")!!.recipients)
        assertEquals(listOf("+91 98765"), SmsUris.parse("sms:+91 98765")!!.recipients)
    }

    @Test fun multipleRecipientsAndBody() {
        val link = SmsUris.parse("sms:123,456;789?body=Hello%20there%20%E2%82%B9")!!
        assertEquals(listOf("123", "456", "789"), link.recipients)
        assertEquals("Hello there ₹", link.body)
    }

    @Test fun bodyWithoutRecipients() {
        assertEquals(SmsLink(emptyList(), "hi"), SmsUris.parse("smsto:?body=hi"))
    }

    @Test fun schemeIsCaseInsensitiveAndSlashesAreIgnored() {
        assertEquals(listOf("555"), SmsUris.parse("SMSTO://555")!!.recipients)
    }

    @Test fun rejectsOtherSchemes() {
        assertNull(SmsUris.parse("tel:12345"))
        assertNull(SmsUris.parse("nonsense"))
    }
}
