package app.sortbox.sms.insights

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.core.ShipmentStatus
import app.sortbox.sms.R
import app.sortbox.sms.ui.chrome.AppCard
import app.sortbox.sms.ui.chrome.AppScaffold
import app.sortbox.sms.ui.chrome.AppTopAppBar
import app.sortbox.sms.ui.tr
import java.text.DateFormat
import java.time.format.DateTimeFormatter
import java.util.Date

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * Every parcel found in the user's texts: the ones still on their way first, then the finished
 * ones as history. Tap a parcel for its timeline. Everything comes from the texts themselves, so it
 * works offline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParcelsScreen(
    insights: InsightsRepository,
    onOpen: (threadId: Long, address: String) -> Unit,
    onBack: () -> Unit,
) {
    var items by remember { mutableStateOf<List<ParcelItem>?>(null) }
    LaunchedEffect(Unit) { items = insights.parcels() }

    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Parcels")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        val list = items
        if (list != null && list.isEmpty()) {
            Text(
                "No parcels yet. Orders and deliveries from your texts show here, with their full timeline.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(padding).padding(24.dp),
            )
        }
        val active = list.orEmpty().filter { it.parcel.isActive }
        val finished = list.orEmpty().filterNot { it.parcel.isActive }
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("parcels"),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (active.isNotEmpty()) item(key = "h-active") { SectionHeader(tr("On the way")) }
            items(active, key = { "p:${it.parcel.key}" }) { ParcelCard(it, onOpen) }
            if (finished.isNotEmpty()) item(key = "h-finished") { SectionHeader(tr("Finished")) }
            items(finished, key = { "p:${it.parcel.key}" }) { ParcelCard(it, onOpen) }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun ParcelCard(item: ParcelItem, onOpen: (threadId: Long, address: String) -> Unit) {
    val parcel = item.parcel
    var expanded by remember(parcel.key) { mutableStateOf(false) }
    val context = LocalContext.current
    AppCard(
        onClick = { expanded = !expanded },
        accent = if (parcel.isActive) Color(0xFFE37400) else MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().testTag("parcel_card"),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("${parcel.merchant} order", style = MaterialTheme.typography.labelLarge)
            Text(
                tr(parcel.status.label),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag("parcel_status"),
            )
            ParcelProgress(parcel.status)
            val details = listOfNotNull(
                parcel.expected?.let { "Arriving ${it.format(DAY)}" },
                parcel.orderId?.let { "Order $it" },
                parcel.trackingId?.let { "AWB $it" },
            ).joinToString(" · ")
            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium)

            parcel.deliveryCode?.takeIf { parcel.isActive }?.let { code ->
                val label = if (parcel.status == ShipmentStatus.READY_FOR_PICKUP) "Pickup code" else "Delivery code"
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        "${tr(label)}: $code",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).testTag("parcel_code"),
                    )
                    TextButton(onClick = { copy(context, label, code) }) { Text(tr("Copy")) }
                }
            }

            if (expanded) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    parcel.timeline.asReversed().forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(step.status.label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(step.at)),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    parcel.trackingId?.let { awb ->
                        TextButton(onClick = { copy(context, "AWB", awb) }) { Text(tr("Copy AWB")) }
                    }
                    parcel.link?.let { link ->
                        val uriHandler = LocalUriHandler.current
                        TextButton(onClick = { uriHandler.openUri(if (link.startsWith("http")) link else "https://$link") }) {
                            Text(tr("Track"))
                        }
                    }
                    TextButton(onClick = { onOpen(item.message.threadId, item.message.address) }) { Text(tr("Open text")) }
                }
            }
        }
    }
}

/** A parcel's place on Ordered, Shipped, Out for delivery, Delivered. Parcels that left the normal
 *  path (cancelled, returned) show no bar; a failed delivery attempt shows it in the error colour. */
@Composable
internal fun ParcelProgress(status: ShipmentStatus) {
    val reached = status.progressStep ?: return
    val color = if (status == ShipmentStatus.ATTEMPT_FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        repeat(4) { i ->
            Box(
                Modifier.weight(1f).height(6.dp).background(
                    if (i <= reached) color else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(3.dp),
                ),
            )
        }
    }
}

private fun copy(context: android.content.Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
