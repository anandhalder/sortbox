package app.sortbox.sms.ui.starred

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sortbox.sms.R
import app.sortbox.sms.data.MessageRepository
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Messages the user starred, newest first. Long-press a bubble in a chat to star it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarredScreen(repository: MessageRepository, onOpen: (Long, String) -> Unit, onBack: () -> Unit) {
    val starred by repository.observeStarred().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Starred")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (starred.isEmpty()) {
            Text(
                "No starred messages. Long-press a message in a chat and choose Star.",
                modifier = Modifier.padding(padding).padding(24.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            items(starred, key = { it.messageId }) { item ->
                ListItem(
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.animateItem().clickable { onOpen(item.threadId, item.address) },
                    overlineContent = {
                        Text("${item.address} · ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.date))}")
                    },
                    headlineContent = { Text("★ " + item.body, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                    trailingContent = {
                        TextButton(onClick = { scope.launch { repository.unstar(item.messageId) } }) { Text(tr("Unstar")) }
                    },
                )
            }
        }
    }
}
