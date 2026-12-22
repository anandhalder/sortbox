package app.sortbox.sms.ui.folders

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.sortbox.sms.ui.chrome.AppCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.core.Category
import app.sortbox.core.FolderMatcher
import app.sortbox.core.RuleType
import app.sortbox.sms.R
import app.sortbox.sms.data.FolderEntity
import app.sortbox.sms.data.FolderRuleEntity
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.security.AppLock
import app.sortbox.sms.settings.Settings
import kotlinx.coroutines.launch

/** Make your own tabs from sender IDs, words or patterns, and lock any tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(repository: MessageRepository, settings: Settings, onBack: () -> Unit) {
    val folders by repository.observeFolders().collectAsState(initial = emptyList())
    val rules by repository.observeFolderRules().collectAsState(initial = emptyList())
    val lockedTabs by settings.lockedTabs.collectAsState()
    val scope = rememberCoroutineScope()
    val deviceSecure = AppLock.isDeviceSecure(LocalContext.current)
    var newName by remember { mutableStateOf("") }

    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Custom tabs and locks")) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Lock tabs", style = MaterialTheme.typography.titleMedium)
            Text(
                if (deviceSecure) "A locked tab asks for your fingerprint or screen lock each time you open the app."
                else "Set a screen lock in Android settings to lock tabs.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Category.PERSONAL to "Personal", Category.TRANSACTIONS to "Transactions", Category.OTP to "OTPs").forEach { (c, label) ->
                    FilterChip(
                        selected = c.name in lockedTabs,
                        enabled = deviceSecure || c.name in lockedTabs,
                        onClick = { settings.setTabLocked(c.name, c.name !in lockedTabs) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("lock_${c.name}"),
                    )
                }
            }
            HorizontalDivider()

            Text("Your tabs", style = MaterialTheme.typography.titleMedium)
            Text(
                "Chats that match a tab's rules move into it. Rules look at the sender and the newest message.",
                style = MaterialTheme.typography.bodySmall,
            )
            folders.forEach { folder ->
                FolderCard(
                    folder = folder,
                    rules = rules.filter { it.folderId == folder.id },
                    locked = "folder:${folder.id}" in lockedTabs,
                    canLock = deviceSecure,
                    onLock = { settings.setTabLocked("folder:${folder.id}", it) },
                    onAddRule = { type, pattern -> scope.launch { repository.addFolderRule(folder.id, type, pattern) } },
                    onRemoveRule = { id -> scope.launch { repository.deleteFolderRule(id) } },
                    onDelete = {
                        settings.setTabLocked("folder:${folder.id}", false)
                        scope.launch { repository.deleteFolder(folder.id) }
                    },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(24) },
                    placeholder = { Text(tr("New tab name, e.g. Work")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("new_folder_name"),
                )
                TextButton(
                    onClick = {
                        val name = newName
                        newName = ""
                        scope.launch { repository.addFolder(name) }
                    },
                    enabled = newName.isNotBlank(),
                    modifier = Modifier.testTag("add_folder"),
                ) { Text(tr("Add tab")) }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: FolderEntity,
    rules: List<FolderRuleEntity>,
    locked: Boolean,
    canLock: Boolean,
    onLock: (Boolean) -> Unit,
    onAddRule: (RuleType, String) -> Unit,
    onRemoveRule: (Long) -> Unit,
    onDelete: () -> Unit,
) {
    var type by remember { mutableStateOf(RuleType.KEYWORD) }
    var pattern by remember { mutableStateOf("") }
    val invalidRegex = type == RuleType.REGEX && pattern.isNotBlank() && FolderMatcher.compile(pattern) == null
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(folder.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("Lock", style = MaterialTheme.typography.bodySmall)
                Switch(checked = locked, enabled = canLock || locked, onCheckedChange = onLock, modifier = Modifier.padding(start = 8.dp))
            }
            if (rules.isEmpty()) Text("No rules yet.", style = MaterialTheme.typography.bodySmall)
            rules.forEach { rule ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${label(rule.type)}: ${rule.pattern}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { onRemoveRule(rule.id) }) { Text(tr("Remove")) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuleType.entries.forEach { t ->
                    FilterChip(
                        selected = t == type,
                        onClick = { type = t },
                        label = { Text(label(t.name)) },
                        modifier = Modifier.testTag("rule_type_${t.name}"),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    placeholder = {
                        Text(
                            when (type) {
                                RuleType.SENDER -> "Sender ID or number, e.g. HDFCBK"
                                RuleType.KEYWORD -> "Word in the message, e.g. invoice"
                                RuleType.REGEX -> "Pattern, e.g. \\b(standup|sprint)\\b"
                            },
                        )
                    },
                    isError = invalidRegex,
                    supportingText = if (invalidRegex) ({ Text(tr("Not a valid pattern")) }) else null,
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("rule_pattern"),
                )
                TextButton(
                    onClick = { onAddRule(type, pattern); pattern = "" },
                    enabled = pattern.isNotBlank() && !invalidRegex,
                    modifier = Modifier.testTag("add_rule"),
                ) { Text(tr("Add")) }
            }
            TextButton(onClick = onDelete) { Text(tr("Delete tab")) }
        }
    }
}

private fun label(type: String) = when (type) {
    "SENDER" -> "Sender"
    "KEYWORD" -> "Word"
    else -> "Pattern"
}
