package app.sortbox.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId

/** A bill or payment found in a text. */
data class Bill(
    val biller: String,
    /** In rupees (or the text's currency), as written, e.g. 18240.00. */
    val amount: Double,
    val dueDate: LocalDate,
)

enum class TripKind { TRAIN, FLIGHT }

/** A train or flight booking found in a text. */
data class Trip(
    val kind: TripKind,
    /** Train number (12951) or flight number (6E 2134). */
    val number: String,
    val from: String?,
    val to: String?,
    val departureDate: LocalDate,
    /** Departure time, when the text gives one. */
    val departureTime: LocalTime?,
    val pnr: String?,
) {
    fun departure(): LocalDateTime = departureDate.atTime(departureTime ?: LocalTime.of(0, 0))
}

/** A movie, concert or other booked event. */
data class Event(
    val title: String,
    val venue: String?,
    val date: LocalDate,
    val time: LocalTime?,
    val bookingId: String?,
) {
    fun start(): LocalDateTime = date.atTime(time ?: LocalTime.of(0, 0))
}

/**
 * Reads bills and bookings out of transactional texts, the way Indian banks, billers, IRCTC
 * and airlines write them. Everything runs on the device with plain rules.
 */
object Insights {
    private val amount = Regex("""(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val totalDue = Regex(
        """total\s+(?:amount\s+)?due\s*(?:is|of|:)?\s*(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val billWords = Regex("""\b(bill|due|premium|emi|statement|payment due)\b""", RegexOption.IGNORE_CASE)
    private val paidWords = Regex(
        """\b(paid|received|successful|thank you for (?:your )?payment|credited|debited)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val dueDateLead = Regex("""\bdue\s*(?:date|on|by|before)?\s*[:\-]?\s*""", RegexOption.IGNORE_CASE)

    fun findBill(address: String, body: String, receivedAt: LocalDate): Bill? {
        if (!billWords.containsMatchIn(body) || paidWords.containsMatchIn(body)) return null
        val lead = dueDateLead.findAll(body).firstNotNullOfOrNull { m ->
            Dates.parseAt(body, m.range.last + 1, receivedAt)
        } ?: return null
        val value = (totalDue.find(body) ?: amount.find(body))?.groupValues?.get(1)
            ?.replace(",", "")?.toDoubleOrNull() ?: return null
        return Bill(biller = billerName(address, body), amount = value, dueDate = lead)
    }

    private val trainPnr = Regex("""\bPNR\s*[:\-]?\s*(\d{10})\b""", RegexOption.IGNORE_CASE)
    private val trainNo = Regex("""\b(?:TRN|train(?: no\.?)?)\s*[:\-]?\s*(\d{5})\b""", RegexOption.IGNORE_CASE)
    private val doj = Regex("""\bDOJ\s*[:\-]?\s*""", RegexOption.IGNORE_CASE)
    private val dep = Regex("""\bdep(?:arture)?\.?\s*[:\-]?\s*(\d{1,2})[:.](\d{2})""", RegexOption.IGNORE_CASE)
    private val stations = Regex("""\b([A-Z]{2,5})\s*-\s*([A-Z]{2,5})\b""")
    private val flightNo = Regex("""\b(?:flight\s+)?([A-Z0-9]{2})\s?-?\s?(\d{3,4})\b""")
    private val flightWord = Regex("""\b(flight|boarding|web check-?in|airlines?|indigo|air india|akasa|spicejet|vistara)\b""", RegexOption.IGNORE_CASE)
    private val flightPnr = Regex("""\bPNR\s*[:\-]?\s*([A-Z0-9]{6})\b""")
    private val onDate = Regex("""\b(?:on|dated?|dep(?:arture)?)\s*[:\-]?\s*""", RegexOption.IGNORE_CASE)

    fun findTrip(body: String, receivedAt: LocalDate): Trip? {
        val pnr = trainPnr.find(body)?.groupValues?.get(1)
        val train = trainNo.find(body)?.groupValues?.get(1)
        if (pnr != null && train != null) {
            val date = doj.find(body)?.let { Dates.parseAt(body, it.range.last + 1, receivedAt) } ?: return null
            val time = dep.find(body)?.let { LocalTime.of(it.groupValues[1].toInt() % 24, it.groupValues[2].toInt() % 60) }
            val route = stations.find(body)
            return Trip(TripKind.TRAIN, train, route?.groupValues?.get(1), route?.groupValues?.get(2), date, time, pnr)
        }

        if (!flightWord.containsMatchIn(body)) return null
        val flight = flightNo.findAll(body).firstOrNull { m ->
            val code = m.groupValues[1]
            code.any { it.isLetter() } && code != "RS"
        } ?: return null
        val date = onDate.findAll(body).firstNotNullOfOrNull { Dates.parseAt(body, it.range.last + 1, receivedAt) }
            ?: return null
        val time = Regex("""\b(\d{1,2}):(\d{2})\s*(?:hrs|hours)?\b""").find(body)
            ?.let { LocalTime.of(it.groupValues[1].toInt() % 24, it.groupValues[2].toInt() % 60) }
        val route = stations.find(body)
        return Trip(
            kind = TripKind.FLIGHT,
            number = "${flight.groupValues[1]} ${flight.groupValues[2]}",
            from = route?.groupValues?.get(1),
            to = route?.groupValues?.get(2),
            departureDate = date,
            departureTime = time,
            pnr = flightPnr.find(body)?.groupValues?.get(1),
        )
    }

    private val eventWords = Regex(
        """\b(bookmyshow|district|paytm insider|pvr|inox|cinepolis|tickets?\s+(?:are\s+)?(?:booked|confirmed)|booking (?:is )?confirmed|your booking|seats?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val eventTitle = Regex("""\bfor\s+['"]?([A-Z0-9][^,'"\n]{1,50}?)['"]?\s+(?:on|at|\()""")
    private val eventVenue = Regex("""\bat\s+([A-Z][^,.\n]{2,50}?)(?=\s+on\b|,|\.|\s+\d)""")
    private val eventTime = Regex("""\b(\d{1,2})[:.](\d{2})\s*([AaPp][Mm])?\b""")
    private val bookingId = Regex("""\b(?:booking id|booking ref|ref(?:erence)?(?: no)?|order id)\s*[:\-]?\s*([A-Z0-9]{5,})\b""", RegexOption.IGNORE_CASE)

    fun findEvent(body: String, receivedAt: LocalDate): Event? {
        if (!eventWords.containsMatchIn(body) || findTrip(body, receivedAt) != null) return null
        val date = onDate.findAll(body).firstNotNullOfOrNull { Dates.parseAt(body, it.range.last + 1, receivedAt) }
            ?: return null
        val time = eventTime.findAll(body).firstNotNullOfOrNull { m ->
            var hour = m.groupValues[1].toInt()
            val minute = m.groupValues[2].toInt()
            when (m.groupValues[3].lowercase()) {
                "pm" -> if (hour < 12) hour += 12
                "am" -> if (hour == 12) hour = 0
            }
            if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
        }
        val title = eventTitle.find(body)?.groupValues?.get(1)?.trim() ?: "Your booking"
        return Event(
            title = title,
            venue = eventVenue.find(body)?.groupValues?.get(1)?.trim(),
            date = date,
            time = time,
            bookingId = bookingId.find(body)?.groupValues?.get(1),
        )
    }

    private fun billerName(address: String, body: String): String {
        Regex("""\byour\s+([A-Z][A-Za-z&]+(?:\s[A-Z][A-Za-z&]+)?)\s+(?:bill|credit card|card|policy)""")
            .find(body)?.let { return it.groupValues[1] }
        val header = SenderId.parse(address).header ?: return address
        return header.lowercase().replaceFirstChar { it.uppercase() }
    }
}

/** Parses the date formats Indian service texts use: 25-Dec-26, 02-JAN-27, 28-12-26, 21/12/2026,
 *  15-Dec, 24 Dec, Sat, 21 Dec, 18Dec26. A date without a year is the next one after the text. */
object Dates {
    private val months = mapOf(
        "jan" to Month.JANUARY, "feb" to Month.FEBRUARY, "mar" to Month.MARCH, "apr" to Month.APRIL,
        "may" to Month.MAY, "jun" to Month.JUNE, "jul" to Month.JULY, "aug" to Month.AUGUST,
        "sep" to Month.SEPTEMBER, "oct" to Month.OCTOBER, "nov" to Month.NOVEMBER, "dec" to Month.DECEMBER,
    )
    private val numeric = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{2}|\d{4})\b""")
    private val named = Regex("""^(?:[A-Za-z]{3},?\s+)?(\d{1,2})[-\s]?([A-Za-z]{3})[A-Za-z]*[-\s,]?(\d{4}|\d{2})?\b""")

    /** The date that starts at [index] in [text], or null. */
    fun parseAt(text: String, index: Int, reference: LocalDate): LocalDate? {
        if (index >= text.length) return null
        val rest = text.substring(index).trimStart()
        numeric.find(rest)?.let { m ->
            val (d, mo, y) = m.destructured
            return safeDate(year(y), mo.toInt(), d.toInt())
        }
        named.find(rest)?.let { m ->
            val month = months[m.groupValues[2].lowercase()] ?: return null
            val day = m.groupValues[1].toInt()
            val y = m.groupValues[3]
            if (y.isNotEmpty()) return safeDate(year(y), month.value, day)
            val thisYear = safeDate(reference.year, month.value, day) ?: return null
            return if (thisYear.isBefore(reference.minusDays(7))) thisYear.plusYears(1) else thisYear
        }
        return null
    }

    private fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? =
        runCatching { LocalDate.of(y, m, d) }.getOrNull()

    fun fromMillis(millis: Long): LocalDate =
        java.time.Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
}
