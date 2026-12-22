package app.sortbox.core

/** The recipients and optional pre-filled text of an `sms:`/`smsto:` link. */
data class SmsLink(val recipients: List<String>, val body: String?)

/**
 * Parses the `sms:`, `smsto:`, `mms:` and `mmsto:` URIs that other apps hand to the default
 * SMS app, e.g. `smsto:+91 98765 43210` or `sms:123,456?body=Hello%20there`.
 */
object SmsUris {
    private val schemes = setOf("sms", "smsto", "mms", "mmsto")

    fun parse(uri: String): SmsLink? {
        val colon = uri.indexOf(':')
        if (colon <= 0) return null
        if (uri.substring(0, colon).lowercase() !in schemes) return null

        var rest = uri.substring(colon + 1).removePrefix("//").substringBefore('#')
        var body: String? = null
        val query = rest.indexOf('?')
        if (query >= 0) {
            body = rest.substring(query + 1).split('&')
                .map { it.split('=', limit = 2) }
                .firstOrNull { it[0].equals("body", ignoreCase = true) && it.size == 2 }
                ?.let { percentDecode(it[1]) }
            rest = rest.substring(0, query)
        }

        val recipients = percentDecode(rest)
            .split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return SmsLink(recipients, body)
    }

    /** Like URL decoding, but keeps `+` as a plus sign: in a phone number it is not a space. */
    private fun percentDecode(value: String): String {
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes.write(hex)
                    i += 3
                    continue
                }
            }
            bytes.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return bytes.toString(Charsets.UTF_8.name())
    }
}
