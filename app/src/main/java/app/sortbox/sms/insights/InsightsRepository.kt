package app.sortbox.sms.insights

import app.sortbox.core.Bill
import app.sortbox.core.Insights
import app.sortbox.core.Trip
import app.sortbox.sms.data.InsightStateDao
import app.sortbox.sms.data.InsightStateEntity
import app.sortbox.sms.telephony.MessageRow
import app.sortbox.sms.telephony.SmsProviderReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A card on the Upcoming screen, built from one text. */
sealed interface Upcoming {
    val key: String
    val message: MessageRow
    val sortTime: LocalDateTime

    data class BillDue(override val key: String, override val message: MessageRow, val bill: Bill) : Upcoming {
        override val sortTime: LocalDateTime get() = bill.dueDate.atStartOfDay()
    }

    data class TripAhead(override val key: String, override val message: MessageRow, val trip: Trip) : Upcoming {
        override val sortTime: LocalDateTime get() = trip.departure()
    }

    data class Delivery(override val key: String, override val message: MessageRow, val shipment: app.sortbox.core.Shipment) : Upcoming {
        override val sortTime: LocalDateTime
            get() = (shipment.expected ?: java.time.Instant.ofEpochMilli(message.date).atZone(ZoneId.systemDefault()).toLocalDate()).atStartOfDay()
    }

    data class RenewalDue(override val key: String, override val message: MessageRow, val renewal: app.sortbox.core.Renewal) : Upcoming {
        override val sortTime: LocalDateTime get() = renewal.date.atStartOfDay()
    }

    data class EventAhead(override val key: String, override val message: MessageRow, val event: app.sortbox.core.Event) : Upcoming {
        override val sortTime: LocalDateTime get() = event.start()
    }
}

/** A parcel and its newest text, so the screen can open the conversation. */
data class ParcelItem(val parcel: app.sortbox.core.Parcel, val message: MessageRow)

/**
 * Finds upcoming bills and trips in the last few months of texts. Message bodies stay in the
 * system provider; we only remember which cards were marked paid or already reminded.
 */
class InsightsRepository(
    private val reader: SmsProviderReader,
    private val stateDao: InsightStateDao,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {

    suspend fun upcoming(now: LocalDateTime = LocalDateTime.now(zone())): List<Upcoming> = withContext(Dispatchers.IO) {
        val since = now.minusDays(LOOKBACK_DAYS).atZone(zone()).toInstant().toEpochMilli()
        val dismissed = stateDao.getAll().filter { it.dismissed }.map { it.key }.toSet()
        val today = now.toLocalDate()

        val bills = LinkedHashMap<String, Upcoming.BillDue>()
        val trips = LinkedHashMap<String, Upcoming.TripAhead>()
        val events = LinkedHashMap<String, Upcoming.EventAhead>()
        val shipmentEvents = ArrayList<app.sortbox.core.ShipmentEvent>()
        val shipmentRows = HashMap<Long, MessageRow>()
        val renewals = LinkedHashMap<String, Upcoming.RenewalDue>()
        val payments = ArrayList<Pair<LocalDate, app.sortbox.core.Transaction>>()
        val paymentRows = HashMap<String, MessageRow>()
        // Newest first, so the latest reminder for a bill or booking wins.
        for (row in reader.loadIncomingSince(since)) {
            val received = Instant.ofEpochMilli(row.date).atZone(zone()).toLocalDate()
            Insights.findBill(row.address, row.body, received)?.let { bill ->
                if (bill.dueDate.isBefore(today.minusDays(OVERDUE_DAYS))) return@let
                val key = "bill:${bill.biller.lowercase()}:${bill.dueDate}"
                if (key !in dismissed && key !in bills) bills[key] = Upcoming.BillDue(key, row, bill)
            }
            Insights.findTrip(row.body, received)?.let { trip ->
                if (trip.departure().isBefore(now.minusHours(6))) return@let
                val key = "trip:${trip.number.replace(" ", "")}:${trip.departureDate}"
                if (key !in dismissed && key !in trips) trips[key] = Upcoming.TripAhead(key, row, trip)
            }
            Insights.findEvent(row.body, received)?.let { event ->
                if (event.start().isBefore(now.minusHours(6))) return@let
                val key = "event:${event.bookingId ?: event.title.lowercase()}:${event.date}"
                if (key !in dismissed && key !in events) events[key] = Upcoming.EventAhead(key, row, event)
            }
            app.sortbox.core.Subscriptions.findMandate(row.address, row.body, received)?.let { renewal ->
                if (renewal.date.isBefore(today)) return@let
                val key = "renewal:${renewal.payee.lowercase()}:${renewal.date}"
                if (key !in dismissed && key !in renewals) renewals[key] = Upcoming.RenewalDue(key, row, renewal)
            }
            app.sortbox.core.Money.parse(row.address, row.body)?.let { tx ->
                payments += received to tx
                tx.counterparty?.let { paymentRows.putIfAbsent(it.trim().lowercase(), row) }
            }
            app.sortbox.core.Deliveries.find(row.address, row.body, received)?.let { shipment ->
                shipmentEvents += app.sortbox.core.ShipmentEvent(shipment, row.date, row.id)
                shipmentRows[row.id] = row
            }
        }
        // Every text about one parcel (shop and courier alike) becomes one card, decided by the
        // newest text. Finished parcels fade after two days; stalled ones after DELIVERY_DAYS.
        val liveDeliveries = app.sortbox.core.Parcels.group(shipmentEvents).mapNotNull { parcel ->
            val key = "parcel:${parcel.key}"
            val row = shipmentRows[parcel.latestSource] ?: return@mapNotNull null
            val updated = Instant.ofEpochMilli(parcel.updatedAt).atZone(zone()).toLocalDate()
            val stale = updated.isBefore(today.minusDays(if (parcel.isActive) DELIVERY_DAYS else 2L))
            if (key in dismissed || stale) null else Upcoming.Delivery(key, row, parcel.asShipment())
        }
        // Monthly payments with no mandate text: expect the next one a month after the last.
        app.sortbox.core.Subscriptions.detectRecurring(payments).forEach { r ->
            if (r.next.isBefore(today) || r.next.isAfter(today.plusDays(RENEWAL_LOOKAHEAD_DAYS))) return@forEach
            if (renewals.values.any { it.renewal.payee.equals(r.payee, ignoreCase = true) }) return@forEach
            val key = "renewal:${r.payee.lowercase()}:${r.next}"
            val row = paymentRows[r.payee.lowercase()] ?: return@forEach
            if (key !in dismissed) renewals[key] = Upcoming.RenewalDue(key, row, app.sortbox.core.Renewal(r.payee, r.amount, r.next, fromMandate = false))
        }
        (bills.values + trips.values + events.values + liveDeliveries + renewals.values).sortedBy { it.sortTime }
    }

    /** Every parcel found in the last few months of texts, with its timeline: active ones first,
     *  then finished ones, newest first. Nothing is stored; the texts are the source. */
    suspend fun parcels(now: LocalDateTime = LocalDateTime.now(zone())): List<ParcelItem> = withContext(Dispatchers.IO) {
        val since = now.minusDays(LOOKBACK_DAYS).atZone(zone()).toInstant().toEpochMilli()
        val events = ArrayList<app.sortbox.core.ShipmentEvent>()
        val rows = HashMap<Long, MessageRow>()
        for (row in reader.loadIncomingSince(since)) {
            val received = Instant.ofEpochMilli(row.date).atZone(zone()).toLocalDate()
            app.sortbox.core.Deliveries.find(row.address, row.body, received)?.let { shipment ->
                events += app.sortbox.core.ShipmentEvent(shipment, row.date, row.id)
                rows[row.id] = row
            }
        }
        app.sortbox.core.Parcels.group(events).mapNotNull { parcel ->
            rows[parcel.latestSource]?.let { ParcelItem(parcel, it) }
        }
    }

    suspend fun dismiss(key: String) {
        val current = stateDao.getAll().firstOrNull { it.key == key }
        stateDao.upsert((current ?: InsightStateEntity(key)).copy(dismissed = true))
    }

    /** Cards that are due soon and haven't had a reminder yet. Marks them as reminded. */
    suspend fun takeDueReminders(now: LocalDateTime = LocalDateTime.now(zone())): List<Upcoming> {
        val notified = stateDao.getAll().filter { it.notified }.map { it.key }.toSet()
        val due = upcoming(now).filter { it.key !in notified && isDueSoon(it, now) }
        due.forEach { stateDao.upsert(InsightStateEntity(it.key, notified = true)) }
        return due
    }

    private fun isDueSoon(item: Upcoming, now: LocalDateTime): Boolean = when (item) {
        is Upcoming.BillDue -> {
            val days = ChronoUnit.DAYS.between(now.toLocalDate(), item.bill.dueDate)
            days in 0..BILL_REMIND_DAYS
        }
        is Upcoming.TripAhead -> {
            val hours = ChronoUnit.HOURS.between(now, item.trip.departure())
            hours in 0..TRIP_REMIND_HOURS
        }
        is Upcoming.Delivery -> false
        is Upcoming.RenewalDue -> ChronoUnit.DAYS.between(now.toLocalDate(), item.renewal.date) in 0..BILL_REMIND_DAYS
        is Upcoming.EventAhead -> {
            val hours = ChronoUnit.HOURS.between(now, item.event.start())
            hours in 0..TRIP_REMIND_HOURS
        }
    }

    companion object {
        const val LOOKBACK_DAYS = 90L
        const val OVERDUE_DAYS = 3L
        const val BILL_REMIND_DAYS = 2L
        const val TRIP_REMIND_HOURS = 24L
        const val DELIVERY_DAYS = 21L
        const val RENEWAL_LOOKAHEAD_DAYS = 30L

        fun daysUntil(date: LocalDate, today: LocalDate = LocalDate.now()): Long =
            ChronoUnit.DAYS.between(today, date)
    }
}
