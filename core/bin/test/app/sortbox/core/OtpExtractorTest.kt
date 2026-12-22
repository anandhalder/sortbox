package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpExtractorTest {
    @Test fun `code before keyword`() = assertEquals("4821", OtpExtractor.extract("Use 4821 as your OTP to log in."))
    @Test fun `code after keyword`() = assertEquals("839201", OtpExtractor.extract("Your one-time password is 839201. Valid for 10 minutes."))
    @Test fun `split code`() = assertEquals("482913", OtpExtractor.extract("Your verification code is 482 913"))
    @Test fun `ignores amount and account`() =
        assertEquals("7731", OtpExtractor.extract("OTP 7731 for Rs 12000 on card ending 4455. Ref 99887766"))
    @Test fun `no keyword means no otp`() = assertNull(OtpExtractor.extract("Meet at 1830 near gate 4"))
    @Test fun `keyword without code`() = assertNull(OtpExtractor.extract("Never share your OTP with anyone."))
}
