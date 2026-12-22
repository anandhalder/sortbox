package app.sortbox.sms.ui.cleanup

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.sortbox.sms.ui.chrome.AppAlertDialog
import androidx.compose.material3.Button
import app.sortbox.sms.ui.chrome.AppCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.core.Category
import app.sortbox.sms.R
import app.sortbox.sms.settings.Maintenance
import kotlinx.coroutines.launch

/** One-tap cleanup of old codes and promotions, with a count before anything is deleted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanupScreen(onBack: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf<String?>(null) }
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Clean up")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Only one-time codes and promotions are offered here. Personal chats and transactions are never touched.",
                style = MaterialTheme.typography.bodyMedium,
            )
            done?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("cleanup_result")) }
            CleanupCard(
                title = "One-time codes",
                category = Category.OTP,
                ages = listOf(0 to "All read", 1 to "Older than 1 day", 7 to "Older than 7 days"),
                tag = "otp",
                refresh = refresh,
                onDeleted = { n -> done = "Deleted $n one-time codes."; refresh++ },
            )
            CleanupCard(
                title = "Promotions",
                category = Category.PROMOTIONS,
                ages = listOf(7 to "Older than 7 days", 30 to "Older than 30 days", 90 to "Older than 90 days", 0 to "All read"),
                tag = "promo",
                refresh = refresh,
                onDeleted = { n -> done = "Deleted $n promotions."; refresh++ },
            )
        }
    }
}

@Composable
private fun CleanupCard(
    title: String,
    category: Category,
    ages: List<Pair<Int, String>>,
    tag: String,
    refresh: Int,
    onDeleted: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var age by remember { mutableIntStateOf(ages.first().first) }
    var ids by remember { mutableStateOf<List<Long>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    // "All read" (age 0) only takes read texts; age limits take read and unread.
    LaunchedEffect(age, refresh) {
        ids = null
        ids = Maintenance.findOld(context, category, age, onlyRead = age == 0)
    }
    val count = ids?.size
    if (confirm && count != null) {
        AppAlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete $count ${title.lowercase()}?") },
            text = { Text("They'll be removed from this phone. This can't be undone unless you have a backup.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        val target = ids.orEmpty()
                        scope.launch { onDeleted(Maintenance.deleteMessages(context, target)) }
                    },
                    modifier = Modifier.testTag("cleanup_confirm"),
                ) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Cancel")) } },
        )
    }
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ages.forEach { (days, label) ->
                    FilterChip(
                        selected = age == days,
                        onClick = { age = days },
                        label = { Text(label) },
                        modifier = Modifier.testTag("${tag}_age_$days"),
                    )
                }
            }
            Button(
                onClick = { confirm = true },
                enabled = (count ?: 0) > 0,
                modifier = Modifier.testTag("${tag}_delete"),
            ) {
                Text(
                    when (count) {
                        null -> "Counting…"
                        0 -> "Nothing to delete"
                        else -> "Delete $count"
                    },
                )
            }
        }
    }
}
