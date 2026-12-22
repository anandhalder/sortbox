package app.sortbox.sms.ui.inbox

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.TextButton
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.sms.R
import app.sortbox.sms.data.SortedConversation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderScaffold(title: String, onBack: () -> Unit, content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit) {
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding -> content(padding) }
}

@Composable
fun ArchivedScreen(viewModel: InboxViewModel, onOpen: (SortedConversation) -> Unit, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    FolderScaffold("Archived", onBack) { padding ->
        ConversationList(
            conversations = state.archived,
            emptyText = "No archived conversations.",
            onOpen = onOpen,
            actionsFor = { listOf(RowAction("Unarchive", viewModel::unarchive)) },
            onDelete = viewModel::delete,
            contentPadding = padding,
        )
    }
}

/** Chats hidden from the inbox. The app asks for the screen lock before showing this. */
@Composable
fun HiddenScreen(viewModel: InboxViewModel, onOpen: (SortedConversation) -> Unit, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    FolderScaffold("Hidden chats", onBack) { padding ->
        ConversationList(
            conversations = state.hidden,
            emptyText = "No hidden chats. Long-press a chat in the inbox and choose Hide chat.",
            onOpen = onOpen,
            actionsFor = { listOf(RowAction("Unhide", viewModel::unhide)) },
            onDelete = viewModel::delete,
            contentPadding = padding,
        )
    }
}

@Composable
fun SpamScreen(viewModel: InboxViewModel, onOpen: (SortedConversation) -> Unit, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    FolderScaffold("Spam", onBack) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Text(
                text = "Texts from blocked senders, or with blocked words, land here silently.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            ConversationList(
                conversations = state.spam,
                emptyText = "No spam.",
                onOpen = onOpen,
                actionsFor = { listOf(RowAction("Not spam", viewModel::notSpam)) },
                onDelete = viewModel::delete,
            )
        }
    }
}

/** Manage blocked senders (added from a conversation's menu) and blocked words. */
@Composable
fun BlockListScreen(viewModel: InboxViewModel, onBack: () -> Unit) {
    val senders by viewModel.blockedSenders.collectAsState()
    val keywords by viewModel.blockedKeywords.collectAsState()
    var newKeyword by rememberSaveable { mutableStateOf("") }
    FolderScaffold("Blocked", onBack) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item { SectionTitle("Blocked words") }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newKeyword,
                        onValueChange = { newKeyword = it },
                        modifier = Modifier.weight(1f).testTag("keyword"),
                        placeholder = { Text("e.g. lottery") },
                        singleLine = true,
                    )
                    TextButton(
                        onClick = { viewModel.addKeyword(newKeyword); newKeyword = "" },
                        enabled = newKeyword.isNotBlank(),
                    ) { Text(tr("Add")) }
                }
            }
            items(keywords, key = { "k:" + it.keyword }) { k ->
                ListItem(
                    headlineContent = { Text(k.keyword) },
                    trailingContent = { TextButton(onClick = { viewModel.removeKeyword(k.keyword) }) { Text(tr("Remove")) } },
                )
            }
            item { SectionTitle("Blocked senders") }
            if (senders.isEmpty()) {
                item {
                    Text(
                        "Long-press a conversation and choose Block sender.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            items(senders, key = { "s:" + it.senderKey }) { s ->
                ListItem(
                    headlineContent = { Text(s.label) },
                    supportingContent = { Text(s.senderKey) },
                    trailingContent = { TextButton(onClick = { viewModel.unblock(s.senderKey) }) { Text(tr("Unblock")) } },
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}
