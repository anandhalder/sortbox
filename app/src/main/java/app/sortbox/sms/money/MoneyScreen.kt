package app.sortbox.sms.money

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.sortbox.sms.ui.chrome.AppCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Text
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sortbox.core.Money
import app.sortbox.core.Transaction
import app.sortbox.core.SpendCategory
import app.sortbox.core.Spending
import app.sortbox.core.TransactionCsv
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import java.time.YearMonth
import app.sortbox.sms.R
import app.sortbox.sms.insights.formatRupees
import app.sortbox.sms.telephony.MessageRow
import app.sortbox.sms.telephony.SmsProviderReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

data class AccountBalance(val bank: String, val account: String?, val balance: Double, val asOf: Long)
data class MoneyEntry(val message: MessageRow, val transaction: Transaction) {
    val category: SpendCategory by lazy { Spending.categorize(transaction, message.body) }
}
data class MoneySummary(
    val accounts: List<AccountBalance>,
    val spentThisMonth: Double,
    val receivedThisMonth: Double,
    val recent: List<MoneyEntry>,
    /** This month's spending by category, biggest first. */
    val categories: List<Pair<SpendCategory, Double>> = emptyList(),
    /** Spending in each of the last six months, oldest first. */
    val months: List<Pair<YearMonth, Double>> = emptyList(),
    val all: List<MoneyEntry> = emptyList(),
)

/** Builds the money summary from the last 90 days of bank texts. Nothing leaves the phone. */
object MoneySummaries {
    fun writeCsv(context: android.content.Context, uri: android.net.Uri, entries: List<MoneyEntry>) {
        val zone = ZoneId.systemDefault()
        val csv = TransactionCsv.write(
            entries.map {
                TransactionCsv.Row(
                    java.time.Instant.ofEpochMilli(it.message.date).atZone(zone).toLocalDate().toString(),
                    it.transaction,
                    if (it.transaction.direction == Transaction.Direction.DEBIT) it.category else SpendCategory.OTHER,
                )
            },
        )
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(csv.toByteArray()) }
    }

    fun build(rows: List<MessageRow>, zone: ZoneId = ZoneId.systemDefault()): MoneySummary {
        val entries = rows.mapNotNull { row -> Money.parse(row.address, row.body)?.let { MoneyEntry(row, it) } }
            .sortedByDescending { it.message.date }
        val monthStart = LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val thisMonth = entries.filter { it.message.date >= monthStart }
        val accounts = entries.filter { it.transaction.balance != null }
            .distinctBy { it.transaction.bank to it.transaction.account }
            .map { AccountBalance(it.transaction.bank, it.transaction.account, it.transaction.balance!!, it.message.date) }
        return MoneySummary(
            accounts = accounts,
            spentThisMonth = thisMonth.filter { it.transaction.direction == Transaction.Direction.DEBIT }.sumOf { it.transaction.amount },
            receivedThisMonth = thisMonth.filter { it.transaction.direction == Transaction.Direction.CREDIT }.sumOf { it.transaction.amount },
            recent = entries.take(50),
            categories = thisMonth.filter { it.transaction.direction == Transaction.Direction.DEBIT }
                .groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.transaction.amount } }
                .entries.sortedByDescending { it.value }.map { it.key to it.value },
            months = (5 downTo 0).map { back ->
                val month = YearMonth.now(zone).minusMonths(back.toLong())
                month to entries.filter {
                    it.transaction.direction == Transaction.Direction.DEBIT &&
                        YearMonth.from(java.time.Instant.ofEpochMilli(it.message.date).atZone(zone)) == month
                }.sumOf { it.transaction.amount }
            },
            all = entries,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyScreen(
    reader: SmsProviderReader,
    onOpen: (Long, String) -> Unit,
    onBack: () -> Unit,
    maskBalances: Boolean = false,
) {
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Money")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding -> MoneyContent(reader, onOpen, maskBalances, padding) }
}

/** Spending, balances and transactions, for the inbox's Finance section and the Money screen. */
@Composable
fun MoneyContent(
    reader: SmsProviderReader,
    onOpen: (Long, String) -> Unit,
    maskBalances: Boolean,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
) {
    // Balances stay hidden until tapped, so a glance over your shoulder doesn't show them.
    var revealed by remember { mutableStateOf(!maskBalances) }
    val summary by produceState<MoneySummary?>(null) {
        value = withContext(Dispatchers.IO) {
            MoneySummaries.build(reader.loadIncomingSince(System.currentTimeMillis() - 186L * 24 * 60 * 60 * 1000, limit = 5_000))
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf<SpendCategory?>(null) }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val entries = summary?.all ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { MoneySummaries.writeCsv(context, uri, entries) }.isSuccess }
            Toast.makeText(context, if (ok) "Exported ${entries.size} transactions" else "Couldn't save the file", Toast.LENGTH_SHORT).show()
        }
    }
    run {
        val s = summary ?: return
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("money"),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = { exportCsv.launch("sortbox-transactions-${LocalDate.now()}.csv") },
                        enabled = s.all.isNotEmpty(),
                        modifier = Modifier.testTag("export_csv"),
                    ) { Text(tr("Export CSV")) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Total("Spent this month", s.spentThisMonth, Modifier.weight(1f))
                    Total("Received this month", s.receivedThisMonth, Modifier.weight(1f))
                }
            }
            if (s.categories.isNotEmpty()) {
                item { Heading("Where it went this month") }
                item {
                    CategoryBars(
                        s.categories,
                        selected = filter,
                        onSelect = { filter = if (filter == it) null else it },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            if (s.months.any { it.second > 0 }) {
                item { Heading("Spending by month") }
                item { MonthBars(s.months, Modifier.padding(horizontal = 16.dp)) }
            }
            if (s.accounts.isNotEmpty()) {
                item { Heading("Balances") }
                items(s.accounts, key = { "${it.bank}-${it.account}" }) { a ->
                    ListItem(
                        modifier = if (revealed) Modifier else Modifier.clickable(onClickLabel = "Show balances") { revealed = true },
                        headlineContent = {
                            if (revealed) {
                                Text(formatRupees(a.balance), style = MaterialTheme.typography.titleMedium)
                            } else {
                                Text("₹ ••••••  Tap to show", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("balance_masked"))
                            }
                        },
                        overlineContent = { Text(a.bank + (a.account?.let { " · ••$it" } ?: "")) },
                        supportingContent = { Text("as of " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(a.asOf))) },
                    )
                }
            }
            item { Heading(filter?.let { "Recent: ${it.label}" } ?: "Recent transactions") }
            if (s.recent.isEmpty()) {
                item {
                    Text(
                        "No bank or card texts in the last 90 days.",
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            val shown = filter?.let { f -> s.all.filter { it.category == f && it.transaction.direction == Transaction.Direction.DEBIT }.take(50) } ?: s.recent
            items(shown, key = { it.message.id }) { e ->
                val debit = e.transaction.direction == Transaction.Direction.DEBIT
                ListItem(
                    modifier = Modifier.clickable { onOpen(e.message.threadId, e.message.address) },
                    headlineContent = {
                        Text(
                            e.transaction.counterparty ?: e.transaction.bank,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    supportingContent = {
                        Text(
                            (if (e.transaction.direction == Transaction.Direction.DEBIT) e.category.label + " · " else "") +
                            e.transaction.bank + (e.transaction.account?.let { " ••$it" } ?: "") + " · " +
                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.message.date)),
                        )
                    },
                    trailingContent = {
                        Text(
                            (if (debit) "−" else "+") + formatRupees(e.transaction.amount),
                            color = if (debit) MaterialTheme.colorScheme.error else Color(0xFF059669),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    },
                )
            }
        }
    }
}

/** One bar per category, longest first, with the name and amount written beside it. Tap to filter. */
@Composable
private fun CategoryBars(
    data: List<Pair<SpendCategory, Double>>,
    selected: SpendCategory?,
    onSelect: (SpendCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val max = data.maxOf { it.second }.coerceAtLeast(1.0)
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier.testTag("category_chart"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        data.forEach { (category, amount) ->
            val dimmed = selected != null && selected != category
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Show ${category.label}") { onSelect(category) }
                    .padding(vertical = 2.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Text(category.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(formatRupees(amount), style = MaterialTheme.typography.bodyMedium)
                }
                Canvas(Modifier.fillMaxWidth().height(10.dp).padding(top = 2.dp)) {
                    val radius = CornerRadius(4.dp.toPx())
                    drawRoundRect(track, cornerRadius = radius)
                    drawRoundRect(
                        bar.copy(alpha = if (dimmed) 0.35f else 1f),
                        size = Size((size.width * (amount / max)).toFloat().coerceAtLeast(4.dp.toPx()), size.height),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}

/** Six months of spending as columns, labelled under each and the latest one valued. */
@Composable
private fun MonthBars(data: List<Pair<YearMonth, Double>>, modifier: Modifier = Modifier) {
    val max = data.maxOf { it.second }.coerceAtLeast(1.0)
    val bar = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.testTag("month_chart")) {
        Text(
            "This month: " + formatRupees(data.last().second),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val gap = 10.dp.toPx()
            val width = (size.width - gap * (data.size - 1)) / data.size
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            data.forEachIndexed { i, (_, amount) ->
                val h = (size.height * (amount / max)).toFloat()
                if (h <= 0f) return@forEachIndexed
                val left = i * (width + gap)
                // Rounded top, square at the baseline.
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left, size.height - h, left + width, size.height,
                            topLeftCornerRadius = CornerRadius(4.dp.toPx()),
                            topRightCornerRadius = CornerRadius(4.dp.toPx()),
                        ),
                    )
                }
                drawPath(path, bar.copy(alpha = if (i == data.lastIndex) 1f else 0.55f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            data.forEach { (month, _) ->
                Text(
                    month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Total(label: String, amount: Double, modifier: Modifier) {
    AppCard(modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(formatRupees(amount), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
}
