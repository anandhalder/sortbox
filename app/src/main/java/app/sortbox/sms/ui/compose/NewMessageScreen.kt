package app.sortbox.sms.ui.compose

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.InputChip
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.sortbox.sms.R
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.telephony.ContactMatch
import kotlinx.coroutines.delay

/** Pick who to text: search contacts by name or number, or type any number. "Add" on a
 *  row collects several people for a group text. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewMessageScreen(
    repository: MessageRepository,
    onBack: () -> Unit,
    onRecipientChosen: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<ContactMatch>()) }
    var group by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // With people already picked, tapping a row adds them; otherwise it opens the chat.
    val choose: (String) -> Unit = { number ->
        val key = app.sortbox.core.SenderKeys.of(number)
        if (group.isEmpty()) onRecipientChosen(number)
        else if (group.none { app.sortbox.core.SenderKeys.of(it) == key }) { group = group + number; query = "" }
    }
    val add: (String) -> Unit = { number ->
        val key = app.sortbox.core.SenderKeys.of(number)
        if (group.none { app.sortbox.core.SenderKeys.of(it) == key }) group = group + number
        query = ""
    }

    LaunchedEffect(query) {
        delay(150)
        matches = repository.searchContacts(query.trim())
    }

    val typedNumber = query.trim().takeIf { q ->
        q.count { it.isDigit() } >= 3 && q.all { it.isDigit() || it in "+-() " }
    }

    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(if (group.isEmpty()) "New message" else "New group") },
                actions = {
                    if (group.size >= 2) {
                        TextButton(
                            onClick = { onRecipientChosen(group.joinToString(",")) },
                            modifier = Modifier.testTag("start_group"),
                        ) { Text(tr("Next")) }
                    } else if (group.size == 1) {
                        TextButton(onClick = { onRecipientChosen(group.single()) }) { Text(tr("Next")) }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (group.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    group.forEach { number ->
                        InputChip(
                            selected = true,
                            onClick = { group = group - number },
                            label = { Text(number) },
                            trailingIcon = { Text("✕") },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("recipient"),
                label = { Text("To") },
                placeholder = { Text(tr("Name or phone number")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { typedNumber?.let(choose) }),
            )
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (typedNumber != null) {
                    item(key = "typed") {
                        ListItem(
                            headlineContent = { Text(if (group.isEmpty()) "Send to $typedNumber" else "Add $typedNumber") },
                            trailingContent = {
                                if (group.isEmpty()) {
                                    TextButton(onClick = { add(typedNumber) }, modifier = Modifier.testTag("add_typed")) { Text(tr("Add")) }
                                }
                            },
                            modifier = Modifier.clickable { choose(typedNumber) },
                        )
                    }
                }
                items(matches, key = { "${it.name}|${it.number}" }) { match ->
                    ListItem(
                        headlineContent = { Text(match.name) },
                        supportingContent = { Text(match.number) },
                        trailingContent = { TextButton(onClick = { add(match.number) }) { Text(tr("Add")) } },
                        modifier = Modifier.clickable { choose(match.number) },
                    )
                }
            }
        }
    }
}
