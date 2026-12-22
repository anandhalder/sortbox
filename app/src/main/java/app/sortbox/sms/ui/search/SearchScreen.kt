package app.sortbox.sms.ui.search

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Text
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sortbox.sms.R
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.telephony.MessageRow
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** Full-text search across every message on the phone. Tapping a result opens its thread. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repository: MessageRepository,
    onOpen: (threadId: Long, address: String) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<MessageRow>()) }
    LaunchedEffect(query) {
        delay(200)
        results = repository.search(query)
    }
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Search")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("search_field"),
                placeholder = { Text(tr("Search messages")) },
                singleLine = true,
            )
            if (query.isNotBlank() && results.isEmpty()) {
                Text("No matches.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(results, key = { "${it.isMms}_${it.id}" }) { row ->
                    ListItem(
                        modifier = Modifier.clickable { onOpen(row.threadId, row.address) },
                        headlineContent = { Text(row.address, maxLines = 1) },
                        supportingContent = { Text(row.body, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Text(
                                DateFormat.getDateInstance(DateFormat.SHORT).format(Date(row.date)),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
        }
    }
}
