package app.sortbox.core

/** One shipping text that was read, with when it arrived (epoch millis) and an id for the text
 *  it came from, so a parcel can point back to its newest message. */
data class ShipmentEvent(val shipment: Shipment, val at: Long, val source: Long = 0L)

/** A point on a parcel's timeline. */
data class ParcelStep(val status: ShipmentStatus, val at: Long)

/** One parcel, put together from every text about it. */
data class Parcel(
    val key: String,
    val merchant: String,
    val status: ShipmentStatus,
    val orderId: String?,
    val trackingId: String?,
    val expected: java.time.LocalDate?,
    val link: String?,
    /** Only from the newest text, so a stale code is never shown. */
    val deliveryCode: String?,
    /** Oldest first, with repeats of the same status folded together. */
    val timeline: List<ParcelStep>,
    val updatedAt: Long,
    /** [ShipmentEvent.source] of the newest text. */
    val latestSource: Long = 0L,
) {
    val isActive: Boolean get() = !status.isFinished

    /** The parcel as a single [Shipment], for places that only need its current state. */
    fun asShipment() = Shipment(merchant, status, orderId, trackingId, expected, link, deliveryCode)
}

/** Joins shipping texts into parcels. Two texts are the same parcel only when they share an order
 *  or tracking id; texts with neither are grouped by shop. Anything else stays separate, because a
 *  wrong merge hides a real parcel. */
object Parcels {
    fun group(events: List<ShipmentEvent>): List<Parcel> {
        if (events.isEmpty()) return emptyList()
        val parent = IntArray(events.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }
        val seen = HashMap<String, Int>()
        events.forEachIndexed { i, e ->
            val s = e.shipment
            val tokens = listOfNotNull(
                s.orderId?.let { "o:${it.lowercase()}" },
                s.trackingId?.let { "t:${it.lowercase()}" },
            ).ifEmpty { listOf("m:${s.merchant.lowercase()}") }
            for (token in tokens) {
                val first = seen.putIfAbsent(token, i)
                if (first != null) parent[find(i)] = find(first)
            }
        }
        return events.indices.groupBy(::find).values
            .map { indices -> build(indices.map { events[it] }.sortedBy { it.at }) }
            .sortedWith(compareByDescending<Parcel> { it.isActive }.thenByDescending { it.updatedAt })
    }

    private fun build(oldestFirst: List<ShipmentEvent>): Parcel {
        val newest = oldestFirst.last()
        val latestFirst = oldestFirst.asReversed()
        val status = newest.shipment.status
        val timeline = buildList<ParcelStep> {
            for (e in oldestFirst) if (lastOrNull()?.status != e.shipment.status) add(ParcelStep(e.shipment.status, e.at))
        }
        // The shop's own text names the seller; a courier's text only names the carrier.
        val merchant = oldestFirst.map { it.shipment.merchant }.firstOrNull { !Deliveries.isCourier(it) }
            ?: newest.shipment.merchant
        val orderId = latestFirst.firstNotNullOfOrNull { it.shipment.orderId }
        val trackingId = latestFirst.firstNotNullOfOrNull { it.shipment.trackingId }
        return Parcel(
            key = (orderId ?: trackingId ?: merchant).lowercase(),
            merchant = merchant,
            status = status,
            orderId = orderId,
            trackingId = trackingId,
            expected = if (status.isFinished) null else latestFirst.firstNotNullOfOrNull { it.shipment.expected },
            link = latestFirst.firstNotNullOfOrNull { it.shipment.link },
            deliveryCode = newest.shipment.deliveryCode,
            timeline = timeline,
            updatedAt = newest.at,
            latestSource = newest.source,
        )
    }
}
