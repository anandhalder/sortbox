package app.sortbox.core.mms

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** MMS PDU message types (OMA MMS encapsulation, X-Mms-Message-Type). */
object MmsType {
    const val SEND_REQ = 0x80
    const val SEND_CONF = 0x81
    const val NOTIFICATION_IND = 0x82
    const val NOTIFYRESP_IND = 0x83
    const val RETRIEVE_CONF = 0x84
    const val DELIVERY_IND = 0x86
}

/** One attachment or text block of an MMS. */
class MmsPart(
    val contentType: String,
    val data: ByteArray,
    val name: String? = null,
    /** IANA MIBenum of the text's charset, when the part says. */
    val charset: Int? = null,
) {
    val isText: Boolean get() = contentType.startsWith("text/plain")
    val isImage: Boolean get() = contentType.startsWith("image/")
    val text: String get() = String(data, charsetFor(charset))
}

/** The fields of an MMS PDU that a messaging app needs. Addresses have `/TYPE=PLMN` removed. */
data class MmsMessage(
    val type: Int,
    val transactionId: String? = null,
    val from: String? = null,
    val to: List<String> = emptyList(),
    val cc: List<String> = emptyList(),
    val subject: String? = null,
    /** Seconds since the epoch. */
    val date: Long? = null,
    val contentLocation: String? = null,
    val messageId: String? = null,
    val messageSize: Long? = null,
    val contentType: String? = null,
    val responseStatus: Int? = null,
    val parts: List<MmsPart> = emptyList(),
)

private fun charsetFor(mib: Int?): Charset = when (mib) {
    3 -> Charsets.US_ASCII
    4 -> Charsets.ISO_8859_1
    1000 -> Charsets.UTF_16BE
    1015 -> Charsets.UTF_16
    else -> Charsets.UTF_8
}

private val wellKnownTypes = mapOf(
    0x02 to "text/html",
    0x03 to "text/plain",
    0x07 to "text/x-vCard",
    0x0C to "multipart/mixed",
    0x0F to "multipart/alternative",
    0x1D to "image/gif",
    0x1E to "image/jpeg",
    0x1F to "image/tiff",
    0x20 to "image/png",
    0x21 to "image/vnd.wap.wbmp",
    0x23 to "application/vnd.wap.multipart.mixed",
    0x26 to "application/vnd.wap.multipart.alternative",
    0x27 to "application/xml",
    0x28 to "text/xml",
    0x33 to "application/vnd.wap.multipart.related",
)
private val wellKnownCodes = wellKnownTypes.entries.associate { (k, v) -> v.lowercase() to k }

private const val UTF8_MIB = 106

/** Reads and writes the binary MMS PDUs the carrier's MMSC sends and expects. */
object MmsPdu {

    fun parse(bytes: ByteArray): MmsMessage = Reader(bytes).message()

    /** A message to send. [to] holds phone numbers; parts are sent as multipart/mixed. */
    fun encodeSendReq(transactionId: String, to: List<String>, parts: List<MmsPart>, subject: String? = null): ByteArray {
        val w = Writer()
        w.byte(0x8C); w.byte(MmsType.SEND_REQ)
        w.byte(0x98); w.text(transactionId)
        w.byte(0x8D); w.byte(0x92) // MMS 1.2
        w.byte(0x89); w.byte(0x01); w.byte(0x81) // From: insert-address-token, the MMSC fills our number
        for (address in to) {
            w.byte(0x97); w.encodedString(plmn(address))
        }
        if (!subject.isNullOrEmpty()) { w.byte(0x96); w.encodedString(subject) }
        w.byte(0x84); w.byte(0x80 or 0x23) // application/vnd.wap.multipart.mixed
        w.multipart(parts)
        return w.bytes()
    }

    /** Tells the MMSC we fetched a message, so it stops re-sending the notification. */
    fun encodeNotifyResp(transactionId: String): ByteArray {
        val w = Writer()
        w.byte(0x8C); w.byte(MmsType.NOTIFYRESP_IND)
        w.byte(0x98); w.text(transactionId)
        w.byte(0x8D); w.byte(0x92)
        w.byte(0x95); w.byte(0x81) // X-Mms-Status: retrieved
        return w.bytes()
    }

    /** For tests and backups: a received message as the MMSC would deliver it. */
    fun encodeRetrieveConf(from: String, to: List<String>, date: Long, parts: List<MmsPart>, subject: String? = null): ByteArray {
        val w = Writer()
        w.byte(0x8C); w.byte(MmsType.RETRIEVE_CONF)
        w.byte(0x8D); w.byte(0x92)
        w.byte(0x85); w.longInteger(date)
        val fromBytes = Writer().apply { byte(0x80); encodedString(plmn(from)) }.bytes()
        w.byte(0x89); w.valueLength(fromBytes.size); w.raw(fromBytes)
        for (address in to) { w.byte(0x97); w.encodedString(plmn(address)) }
        if (!subject.isNullOrEmpty()) { w.byte(0x96); w.encodedString(subject) }
        w.byte(0x84); w.byte(0x80 or 0x23)
        w.multipart(parts)
        return w.bytes()
    }

    private fun plmn(address: String) = if ('@' in address) address else "$address/TYPE=PLMN"

    fun cleanAddress(raw: String): String = raw.substringBefore("/TYPE=").trim()

    internal class Writer {
        private val out = ByteArrayOutputStream()
        fun bytes(): ByteArray = out.toByteArray()
        fun byte(x: Int) = out.write(x and 0xFF)
        fun raw(b: ByteArray) = out.write(b)

        fun uintvar(value: Long) {
            var v = value
            val groups = ArrayList<Int>()
            do { groups += (v and 0x7F).toInt(); v = v ushr 7 } while (v != 0L)
            for (i in groups.indices.reversed()) byte(if (i > 0) groups[i] or 0x80 else groups[i])
        }

        fun valueLength(n: Int) { if (n < 31) byte(n) else { byte(31); uintvar(n.toLong()) } }

        fun text(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            if (b.isNotEmpty() && (b[0].toInt() and 0xFF) >= 0x80) byte(0x7F)
            raw(b); byte(0)
        }

        fun encodedString(s: String) {
            if (s.all { it.code in 32..126 }) { text(s); return }
            val b = s.toByteArray(Charsets.UTF_8)
            val quote = (b[0].toInt() and 0xFF) >= 0x80
            valueLength(1 + (if (quote) 1 else 0) + b.size + 1)
            byte(0x80 or UTF8_MIB); text(s)
        }

        fun longInteger(v: Long) {
            val b = ArrayList<Int>()
            var x = v
            do { b.add(0, (x and 0xFF).toInt()); x = x ushr 8 } while (x != 0L)
            byte(b.size); b.forEach(::byte)
        }

        fun contentType(type: String, charset: Int?) {
            val code = wellKnownCodes[type.lowercase()]
            val media = Writer().apply { if (code != null) byte(0x80 or code) else text(type) }.bytes()
            if (charset == null) { raw(media); return }
            val params = Writer().apply { byte(0x81); if (charset < 128) byte(0x80 or charset) else longInteger(charset.toLong()) }.bytes()
            valueLength(media.size + params.size); raw(media); raw(params)
        }

        fun multipart(parts: List<MmsPart>) {
            uintvar(parts.size.toLong())
            parts.forEachIndexed { i, part ->
                val name = part.name ?: "part$i"
                val headers = Writer().apply {
                    contentType(part.contentType, part.charset ?: if (part.isText) UTF8_MIB else null)
                    byte(0x8E); text(name) // Content-Location
                    byte(0xC0); byte(0x22); text("<$name>") // Content-ID, quoted
                }.bytes()
                uintvar(headers.size.toLong()); uintvar(part.data.size.toLong())
                raw(headers); raw(part.data)
            }
        }
    }

    private class Reader(private val b: ByteArray) {
        var pos = 0
        val eof get() = pos >= b.size
        private val remaining get() = b.size - pos
        private fun requireAvailable(n: Int) {
            if (n < 0 || n > remaining) throw IllegalArgumentException("Unexpected end of MMS PDU at $pos (need $n, have $remaining)")
        }
        fun u8(): Int {
            requireAvailable(1)
            return b[pos++].toInt() and 0xFF
        }
        fun peek(): Int {
            requireAvailable(1)
            return b[pos].toInt() and 0xFF
        }

        fun uintvar(): Long {
            var v = 0L
            for (i in 0 until 9) {
                val x = u8()
                if (i == 0 && x == 0x80) continue
                v = (v shl 7) or (x and 0x7F).toLong()
                if (x and 0x80 == 0) return v
            }
            throw IllegalArgumentException("uintvar overflow at $pos")
        }

        fun valueLength(): Int {
            val x = u8()
            val len = when {
                x < 31 -> x
                x == 31 -> {
                    val v = uintvar()
                    if (v > Int.MAX_VALUE) throw IllegalArgumentException("Value length too large at ${pos - 1}")
                    v.toInt()
                }
                else -> throw IllegalArgumentException("Bad value length at ${pos - 1}")
            }
            requireAvailable(len)
            return len
        }

        fun textBytes(limit: Int = b.size): ByteArray {
            val capped = minOf(limit, b.size)
            if (pos < capped && (peek() == 0x7F || peek() == 0x22)) pos++
            val start = pos
            while (pos < capped && b[pos].toInt() != 0) pos++
            val out = b.copyOfRange(start, pos)
            if (pos < capped) pos++ // the terminating zero
            return out
        }

        fun text(limit: Int = b.size): String = String(textBytes(limit), Charsets.UTF_8)

        fun longInteger(): Long {
            val len = u8()
            if (len > 8) throw IllegalArgumentException("Long integer length $len exceeds 8 at ${pos - 1}")
            requireAvailable(len)
            var v = 0L
            repeat(len) { v = (v shl 8) or u8().toLong() }
            return v
        }

        fun integer(): Long = if (peek() >= 0x80) (u8() and 0x7F).toLong() else longInteger()

        fun encodedString(): String {
            if (peek() >= 32) return text()
            val len = valueLength()
            val end = pos + len
            val charset = integer().toInt()
            val s = String(textBytes(limit = end), charsetFor(charset))
            pos = end
            return s
        }

        /** Skips any header value, using the general WSP value encoding rules. */
        fun skipValue(limit: Int = b.size) {
            if (pos >= limit || eof) return
            val x = peek()
            when {
                x < 31 -> {
                    val skip = 1 + x
                    requireAvailable(skip)
                    pos += skip
                }
                x == 31 -> {
                    pos++
                    val n = uintvar()
                    if (n > remaining) throw IllegalArgumentException("Skip value length $n exceeds remaining $remaining at $pos")
                    pos += n.toInt()
                }
                x < 128 -> textBytes(limit = limit)
                else -> pos++
            }
        }

        fun mediaType(limit: Int = b.size): String = if (peek() >= 0x80) {
            wellKnownTypes[u8() and 0x7F] ?: "application/octet-stream"
        } else {
            text(limit = limit)
        }

        /** Returns the media type plus its charset and name parameters, if any. */
        fun contentType(limit: Int = b.size): Triple<String, Int?, String?> {
            if (pos >= limit || eof) throw IllegalArgumentException("Missing content type at $pos")
            val x = peek()
            if (x >= 32) return Triple(mediaType(limit), null, null)
            val length = valueLength()
            val end = pos + length
            if (end > limit) throw IllegalArgumentException("Content type extends past limit at $pos")
            val type = if (pos < end && peek() < 32) { longInteger(); "application/octet-stream" } else mediaType(end)
            var charset: Int? = null
            var name: String? = null
            while (pos < end && !eof) {
                val p = peek()
                if (p >= 0x80) {
                    pos++
                    when (p and 0x7F) {
                        0x01 -> charset = if (pos < end && peek() == 0) { pos++; null } else if (pos < end) integer().toInt() else null
                        0x05, 0x06, 0x17, 0x18 -> name = text(limit = end)
                        else -> if (pos < end && (peek() >= 0x80 || peek() < 31)) skipValue(end) else if (pos < end) text(limit = end)
                    }
                } else {
                    text(limit = end); if (pos < end) skipValue(end) // untyped parameter: name, then value
                }
            }
            pos = end
            return Triple(type, charset, name)
        }

        fun message(): MmsMessage {
            var m = MmsMessage(type = -1)
            while (!eof) {
                val field = u8()
                if (field < 0x80) { pos--; text(); text(); continue } // application header
                when (field and 0x7F) {
                    0x0C -> m = m.copy(type = u8())
                    0x18 -> m = m.copy(transactionId = text())
                    0x09 -> {
                        val length = valueLength(); val end = pos + length
                        val token = u8()
                        if (token == 0x80) m = m.copy(from = cleanAddress(encodedString()))
                        pos = end
                    }
                    0x17 -> m = m.copy(to = m.to + cleanAddress(encodedString()))
                    0x02 -> m = m.copy(cc = m.cc + cleanAddress(encodedString()))
                    0x16 -> m = m.copy(subject = encodedString())
                    0x05 -> m = m.copy(date = longInteger())
                    0x03 -> m = m.copy(contentLocation = text())
                    0x0B -> m = m.copy(messageId = text())
                    0x0E -> m = m.copy(messageSize = longInteger())
                    0x12 -> m = m.copy(responseStatus = u8())
                    0x04 -> {
                        val (type, charset, name) = contentType()
                        val parts = if (type.contains("multipart")) {
                            multipart()
                        } else {
                            listOf(MmsPart(type, b.copyOfRange(pos, b.size), name, charset))
                        }
                        pos = b.size
                        return m.copy(contentType = type, parts = parts)
                    }
                    else -> skipValue()
                }
            }
            return m
        }

        fun multipart(): List<MmsPart> {
            val countLong = uintvar()
            // Each part takes at least 2 bytes (headersLength + dataLength uintvars).
            if (countLong < 0 || countLong > remaining / 2) {
                throw IllegalArgumentException("Invalid multipart count $countLong at $pos")
            }
            val count = countLong.toInt()
            val parts = ArrayList<MmsPart>(count)
            repeat(count) {
                if (eof) throw IllegalArgumentException("Truncated multipart PDU at $pos")
                val headersLengthLong = uintvar()
                val dataLengthLong = uintvar()
                if (headersLengthLong < 0 || headersLengthLong > remaining) {
                    throw IllegalArgumentException("Invalid part headers length $headersLengthLong at $pos")
                }
                val headersLength = headersLengthLong.toInt()
                if (dataLengthLong < 0 || dataLengthLong > remaining - headersLength) {
                    throw IllegalArgumentException("Invalid part data length $dataLengthLong at $pos")
                }
                val dataLength = dataLengthLong.toInt()
                val headersEnd = pos + headersLength
                val (type, charset, typeName) = contentType(limit = headersEnd)
                var name = typeName
                while (pos < headersEnd && !eof) {
                    val h = u8()
                    when {
                        h == 0x8E -> name = name ?: text(limit = headersEnd)
                        h == 0xC0 -> text(limit = headersEnd)
                        h >= 0x80 -> skipValue(limit = headersEnd)
                        else -> { pos--; text(limit = headersEnd); if (pos < headersEnd) text(limit = headersEnd) }
                    }
                }
                pos = headersEnd
                requireAvailable(dataLength)
                parts += MmsPart(type, b.copyOfRange(pos, pos + dataLength), name, charset)
                pos += dataLength
            }
            return parts
        }
    }
}
