package app.sortbox.core.mms

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MmsPduTest {
    private val jpeg = ByteArray(300) { (it * 7).toByte() }

    @Test fun sendReqRoundTrips() {
        val pdu = MmsPdu.encodeSendReq(
            "T123",
            listOf("+919800000001", "+919800000002"),
            listOf(MmsPart("text/plain", "Dinner at 8? 🍕".toByteArray()), MmsPart("image/jpeg", jpeg, "photo.jpg")),
        )
        val m = MmsPdu.parse(pdu)
        assertEquals(MmsType.SEND_REQ, m.type)
        assertEquals("T123", m.transactionId)
        assertEquals(listOf("+919800000001", "+919800000002"), m.to)
        assertEquals("application/vnd.wap.multipart.mixed", m.contentType)
        assertEquals(2, m.parts.size)
        assertEquals("Dinner at 8? 🍕", m.parts[0].text)
        assertEquals(106, m.parts[0].charset)
        assertEquals("image/jpeg", m.parts[1].contentType)
        assertEquals("photo.jpg", m.parts[1].name)
        assertArrayEquals(jpeg, m.parts[1].data)
    }

    @Test fun retrieveConfWithSenderAndGroup() {
        val pdu = MmsPdu.encodeRetrieveConf(
            from = "+919800000009",
            to = listOf("+919800000001", "+919800000002"),
            date = 1_766_000_000,
            parts = listOf(MmsPart("text/plain", "Group hello".toByteArray()), MmsPart("image/png", jpeg)),
            subject = "Trip ✈",
        )
        val m = MmsPdu.parse(pdu)
        assertEquals(MmsType.RETRIEVE_CONF, m.type)
        assertEquals("+919800000009", m.from)
        assertEquals(2, m.to.size)
        assertEquals(1_766_000_000L, m.date)
        assertEquals("Trip ✈", m.subject)
        assertEquals("Group hello", m.parts.first { it.isText }.text)
        assertEquals(1, m.parts.count { it.isImage })
    }

    /** A notification as carriers send it: hand-written bytes, including an expiry and class. */
    @Test fun notificationInd() {
        val bytes = byteArrayOf(
            0x8C.toByte(), 0x82.toByte(),
            0x98.toByte(), *"tx-9".toByteArray(), 0,
            0x8D.toByte(), 0x92.toByte(),
            0x89.toByte(), 0x15, 0x80.toByte(), *"+15550001/TYPE=PLMN".toByteArray(), 0,
            0x8A.toByte(), 0x80.toByte(), // message class: personal
            0x8E.toByte(), 0x02, 0x30, 0x39, // size 12345
            0x88.toByte(), 0x05, 0x81.toByte(), 0x03, 0x01, 0x51, 0x80.toByte(), // expiry, relative
            0x83.toByte(), *"http://mmsc.example/abc".toByteArray(), 0,
        )
        val m = MmsPdu.parse(bytes)
        assertEquals(MmsType.NOTIFICATION_IND, m.type)
        assertEquals("tx-9", m.transactionId)
        assertEquals("+15550001", m.from)
        assertEquals(12345L, m.messageSize)
        assertEquals("http://mmsc.example/abc", m.contentLocation)
    }

    @Test fun notifyRespParses() {
        val m = MmsPdu.parse(MmsPdu.encodeNotifyResp("tx-9"))
        assertEquals(MmsType.NOTIFYRESP_IND, m.type)
        assertEquals("tx-9", m.transactionId)
    }

    @Test fun longUintvarLengths() {
        val big = ByteArray(70_000) { 1 }
        val m = MmsPdu.parse(MmsPdu.encodeSendReq("t", listOf("+1"), listOf(MmsPart("image/jpeg", big))))
        assertEquals(70_000, m.parts.single().data.size)
    }
}
