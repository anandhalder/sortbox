package app.sortbox.core

import java.time.LocalDate

enum class ShipmentStatus { ORDERED, SHIPPED, OUT_FOR_DELIVERY, DELIVERED, CANCELLED }

/** An online order or parcel update found in a text. */
data class Shipment(
    val merchant: String,
    val status: ShipmentStatus,
    val orderId: String?,
    val trackingId: String?,
    /** When the parcel is expected, if the text says. */
    val expected: LocalDate?,
    /** A tracking link, if the text has one. */
    val link: String?,
) {
    /** One parcel across its texts: the order or tracking id, else the merchant. */
    val key: String get() = orderId ?: trackingId ?: merchant
}

/** Reads order and delivery updates the way Indian shops and couriers write them. */
object Deliveries {
    private val context = Regex(
        """\b(order|orders|shipment|package|parcel|consignment|awb|courier|item|items)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val cancelled = Regex("""\b(cancell?ed|cancellation)\b""", RegexOption.IGNORE_CASE)
    private val outForDelivery = Regex("""\bout for delivery\b""", RegexOption.IGNORE_CASE)
    private val delivered = Regex(
        """\b(?<!be )(?<!been )(?<!will be )(?:has been |was |is |successfully )?delivered\b""",
        RegexOption.IGNORE_CASE,
    )
    private val futureDelivered = Regex(
        """\b(will be|to be|expected to be|scheduled to be|shall be) delivered\b""",
        RegexOption.IGNORE_CASE,
    )
    private val shipped = Regex("""\b(shipped|dispatched|in transit|picked up|on (?:the|its) way)\b""", RegexOption.IGNORE_CASE)
    private val ordered = Regex(
        """\b(order (?:has been |is )?(?:placed|confirmed|received)|thank you for (?:your )?(?:order|shopping)|we(?:'ve| have) received your order)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val orderId = Regex(
        """\border\s*(?:id|no\.?|number|#)?\s*[:#\-]?\s*#?([A-Z0-9][A-Z0-9\-]{5,})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val trackingId = Regex(
        """\b(?:awb|tracking\s*(?:id|no\.?|number)?|consignment\s*(?:no\.?|number)?)\s*[:#\-]?\s*([A-Z0-9]{8,})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val expectedLead = Regex(
        """\b(?:arriving|arrive|expected(?: delivery)?(?: by| on)?|deliver(?:ed|y)? (?:by|on)|delivery date\s*:?|by)\s+""",
        RegexOption.IGNORE_CASE,
    )
    private val link = Regex("""\b(?:https?://\S+|(?:amzn\.(?:in|to)|fkrt\.(?:it|cc)|myntr\.(?:it|in)|bit\.ly|dl\.flipkart\.com)/\S+)""", RegexOption.IGNORE_CASE)

    private val merchants = linkedMapOf(
        "AMAZON" to "Amazon", "AMZN" to "Amazon", "FLPKRT" to "Flipkart", "FLIPKT" to "Flipkart", "FLIPKART" to "Flipkart",
        "MYNTRA" to "Myntra", "MEESHO" to "Meesho", "AJIO" to "AJIO", "NYKAA" to "Nykaa", "TATACQ" to "Tata CLiQ",
        "BLUDRT" to "Blue Dart", "BLUEDART" to "Blue Dart", "DELHVY" to "Delhivery", "DLHVRY" to "Delhivery",
        "ECOMXP" to "Ecom Express", "XPRESB" to "Xpressbees", "INDPST" to "India Post", "DTDC" to "DTDC",
        "SHDWFX" to "Shadowfax", "BBNOW" to "bigbasket", "BIGBKT" to "bigbasket", "JIOMRT" to "JioMart",
    )
    private val shops = listOf("Amazon", "Flipkart", "Myntra", "Meesho", "AJIO", "Nykaa", "Tata CLiQ", "bigbasket", "JioMart")
    private val couriers = listOf("Blue Dart", "Delhivery", "Ecom Express", "Xpressbees", "India Post", "DTDC", "Shadowfax")

    fun find(address: String, body: String, receivedAt: LocalDate): Shipment? {
        if (!context.containsMatchIn(body)) return null
        val lower = body.lowercase()
        val status = when {
            cancelled.containsMatchIn(body) && "order" in lower -> ShipmentStatus.CANCELLED
            outForDelivery.containsMatchIn(body) -> ShipmentStatus.OUT_FOR_DELIVERY
            delivered.containsMatchIn(body) && !futureDelivered.containsMatchIn(body) -> ShipmentStatus.DELIVERED
            shipped.containsMatchIn(body) -> ShipmentStatus.SHIPPED
            ordered.containsMatchIn(body) -> ShipmentStatus.ORDERED
            else -> return null
        }
        // Skip the "order" in texts about payments, food or OTPs that happen to share words.
        if (OtpExtractor.extract(body) != null && status != ShipmentStatus.OUT_FOR_DELIVERY) return null
        val expected = when {
            status == ShipmentStatus.DELIVERED || status == ShipmentStatus.CANCELLED -> null
            status == ShipmentStatus.OUT_FOR_DELIVERY -> receivedAt
            Regex("""\b(?:arriving|delivery|deliver(?:ed)?)\s+(?:by\s+)?today\b""", RegexOption.IGNORE_CASE).containsMatchIn(body) -> receivedAt
            Regex("""\b(?:arriving|delivery|deliver(?:ed)?)\s+(?:by\s+)?tomorrow\b""", RegexOption.IGNORE_CASE).containsMatchIn(body) -> receivedAt.plusDays(1)
            else -> expectedLead.findAll(body).firstNotNullOfOrNull { Dates.parseAt(body, it.range.last + 1, receivedAt) }
        }
        return Shipment(
            merchant = merchant(address, body),
            status = status,
            orderId = orderId.findAll(body).map { it.groupValues[1] }.firstOrNull { id -> id.any(Char::isDigit) },
            trackingId = trackingId.findAll(body).map { it.groupValues[1] }.firstOrNull { id -> id.any(Char::isDigit) },
            expected = expected,
            link = link.find(body)?.value?.trimEnd('.', ',', ')'),
        )
    }

    /** The shop when the text names one (a courier's text about an Amazon parcel is "Amazon"), else the sender. */
    private fun merchant(address: String, body: String): String {
        shops.firstOrNull { Regex("\\b${Regex.escape(it)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) }?.let { return it }
        SenderId.parse(address).header?.let { header ->
            merchants.entries.firstOrNull { header.startsWith(it.key) }?.let { return it.value }
        }
        couriers.firstOrNull { body.contains(it, ignoreCase = true) }?.let { return it }
        val header = SenderId.parse(address).header ?: return address
        return header.lowercase().replaceFirstChar { it.uppercase() }
    }
}
