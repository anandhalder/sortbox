package app.sortbox.sms.insights

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.sortbox.sms.ui.chrome.AppCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.core.TripKind
import app.sortbox.sms.R
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

/** Bills coming due and trips coming up, read from the user's texts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingScreen(
    insights: InsightsRepository,
    onOpen: (threadId: Long, address: String) -> Unit,
    onBack: () -> Unit,
) {
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Upcoming")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding -> UpcomingList(insights, onOpen, padding) }
}

/** The reminder cards on their own, for the inbox's Reminders section and the Upcoming screen. */
@Composable
fun UpcomingList(
    insights: InsightsRepository,
    onOpen: (threadId: Long, address: String) -> Unit,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
) {
    var items by remember { mutableStateOf<List<Upcoming>?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { items = insights.upcoming() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val reminders by app.sortbox.sms.reminders.MessageReminders.items(context).collectAsState()
    val padding = contentPadding
    run {
        val list = items
        if (list != null && list.isEmpty() && reminders.isNullOrEmpty()) {
            Text(
                "Nothing coming up. Bills, renewals, trips, bookings and deliveries from your texts show here.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(padding).padding(24.dp),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("upcoming"),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Messages you asked to be reminded about come first, soonest at the top.
            items(reminders.orEmpty(), key = { "msg:${it.id}" }) { r ->
                AppCard(
                    onClick = { onOpen(r.threadId, r.address) },
                    accent = androidx.compose.ui.graphics.Color(0xFF00897B),
                    modifier = Modifier.animateItem().padding(horizontal = 16.dp).fillMaxWidth().testTag("message_reminder"),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Reminder · ${r.title}", style = MaterialTheme.typography.labelLarge)
                        Text(r.body, style = MaterialTheme.typography.bodyLarge, maxLines = 3)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val due = r.at <= System.currentTimeMillis()
                            Text(
                                (if (due) "Was due " else "") +
                                    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                                        .format(java.util.Date(r.at)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (due) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { app.sortbox.sms.reminders.MessageReminders.remove(context, r.id) }) {
                                Text(tr("Done"))
                            }
                        }
                    }
                }
            }
            items(list.orEmpty(), key = { it.key }) { item ->
                UpcomingCard(
                    item = item,
                    modifier = Modifier.animateItem().padding(horizontal = 16.dp),
                    onOpen = { onOpen(item.message.threadId, item.message.address) },
                    onDismiss = {
                        scope.launch {
                            insights.dismiss(item.key)
                            items = items?.filterNot { it.key == item.key }
                        }
                    },
                )
            }
            item { Spacer(Modifier.padding(8.dp)) }
        }
    }
}

@Composable
private fun UpcomingCard(item: Upcoming, modifier: Modifier, onOpen: () -> Unit, onDismiss: () -> Unit) {
    AppCard(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        // A coloured strip per kind, as Organizer's reminder cards have.
        accent = when (item) {
            is Upcoming.BillDue -> androidx.compose.ui.graphics.Color(0xFFD93025)
            is Upcoming.TripAhead -> androidx.compose.ui.graphics.Color(0xFF1A73E8)
            is Upcoming.EventAhead -> androidx.compose.ui.graphics.Color(0xFF9334E6)
            is Upcoming.Delivery -> androidx.compose.ui.graphics.Color(0xFFE37400)
            is Upcoming.RenewalDue -> androidx.compose.ui.graphics.Color(0xFF188038)
        },
    ) {
        Column(Modifier.padding(16.dp)) {
            when (item) {
                is Upcoming.BillDue -> {
                    val days = InsightsRepository.daysUntil(item.bill.dueDate)
                    Text("${item.bill.biller} bill", style = MaterialTheme.typography.labelLarge)
                    Text(formatRupees(item.bill.amount), style = MaterialTheme.typography.headlineSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Due ${item.bill.dueDate.format(DAY)} · ${dueText(days)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (days < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) { Text(tr("Mark paid")) }
                    }
                }
                is Upcoming.Delivery -> DeliveryCard(item.shipment, onDismiss)
                is Upcoming.RenewalDue -> {
                    val r = item.renewal
                    val days = InsightsRepository.daysUntil(r.date)
                    Text(if (r.fromMandate) "AutoPay renewal" else "Monthly payment (expected)", style = MaterialTheme.typography.labelLarge)
                    Text("${r.payee} · ${formatRupees(r.amount)}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("renewal"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${r.date.format(DAY)} · ${dueText(days)}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) { Text(tr("Hide")) }
                    }
                }
                is Upcoming.EventAhead -> {
                    val e = item.event
                    Text("Booking", style = MaterialTheme.typography.labelLarge)
                    Text(e.title, style = MaterialTheme.typography.headlineSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            e.date.format(DAY) + (e.time?.let { " · ${it.format(TIME)}" } ?: "") +
                                (e.venue?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) { Text(tr("Hide")) }
                    }
                }
                is Upcoming.TripAhead -> {
                    val trip = item.trip
                    val kind = if (trip.kind == TripKind.TRAIN) "Train" else "Flight"
                    Text("$kind ${trip.number}", style = MaterialTheme.typography.labelLarge)
                    val route = listOfNotNull(trip.from, trip.to).joinToString(" → ")
                    if (route.isNotEmpty()) Text(route, style = MaterialTheme.typography.headlineSmall)
                    val time = trip.departureTime?.let { " · ${it.format(TIME)}" }.orEmpty()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            trip.departureDate.format(DAY) + time + (trip.pnr?.let { " · PNR $it" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) { Text(tr("Hide")) }
                    }
                    // Live status comes from the official railway enquiry site or a flight search;
                    // no unofficial scraping APIs.
                    val uriHandler = LocalUriHandler.current
                    TextButton(
                        onClick = {
                            uriHandler.openUri(
                                if (trip.kind == TripKind.TRAIN) {
                                    "https://enquiry.indianrail.gov.in/mntes/"
                                } else {
                                    "https://www.google.com/search?q=" + trip.number.replace(" ", "") + "+flight+status"
                                },
                            )
                        },
                    ) { Text(tr("Live status")) }
                }
            }
        }
    }
}

private fun dueText(days: Long) = when {
    days < 0 -> "overdue"
    days == 0L -> "today"
    days == 1L -> "tomorrow"
    else -> "in $days days"
}

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")
private val TIME = DateTimeFormatter.ofPattern("h:mm a")

/** A parcel's progress: Ordered, Shipped, Out for delivery, Delivered. */
@Composable
private fun DeliveryCard(shipment: app.sortbox.core.Shipment, onDismiss: () -> Unit) {
    val steps = listOf(
        app.sortbox.core.ShipmentStatus.ORDERED to "Ordered",
        app.sortbox.core.ShipmentStatus.SHIPPED to "Shipped",
        app.sortbox.core.ShipmentStatus.OUT_FOR_DELIVERY to "Out for delivery",
        app.sortbox.core.ShipmentStatus.DELIVERED to "Delivered",
    )
    val cancelled = shipment.status == app.sortbox.core.ShipmentStatus.CANCELLED
    Text("${shipment.merchant} order", style = MaterialTheme.typography.labelLarge)
    Text(
        if (cancelled) "Cancelled" else steps.first { it.first == shipment.status }.second,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.testTag("delivery_status"),
    )
    if (!cancelled) {
        val reached = steps.indexOfFirst { it.first == shipment.status }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        ) {
            steps.forEachIndexed { i, _ ->
                androidx.compose.foundation.layout.Box(
                    Modifier.weight(1f).height(6.dp).background(
                        if (i <= reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        androidx.compose.foundation.shape.RoundedCornerShape(3.dp),
                    ),
                )
            }
        }
    }
    val details = listOfNotNull(
        shipment.expected?.takeIf { shipment.status != app.sortbox.core.ShipmentStatus.DELIVERED }?.let { "Arriving ${it.format(DAY)}" },
        shipment.orderId?.let { "Order $it" } ?: shipment.trackingId?.let { "AWB $it" },
    ).joinToString(" · ")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(details, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onDismiss) { Text(tr("Hide")) }
    }
    shipment.link?.let { link ->
        val uriHandler = LocalUriHandler.current
        TextButton(onClick = { uriHandler.openUri(if (link.startsWith("http")) link else "https://$link") }) { Text(tr("Track")) }
    }
}
