package app.sortbox.sms.ui.conversation

import app.sortbox.sms.ui.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import app.sortbox.sms.ui.chrome.AppAlertDialog
import androidx.compose.material3.Checkbox
import app.sortbox.sms.ui.chrome.AppDropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.sortbox.sms.telephony.MessageRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Smart reply chips for the last text. Tap puts the reply in the box; long-press sends it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ReplySuggestions(suggestions: List<String>, onPick: (String) -> Unit, onSend: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        suggestions.forEach { reply ->
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
            Text(
                reply,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(shape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                    .combinedClickable(
                        onClick = { onPick(reply) },
                        onLongClick = { onSend(reply) },
                        onLongClickLabel = "Send now",
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("smart_reply"),
            )
        }
    }
}

/**
 * The user's saved replies, most used first. Tap adds the reply to the message box (after
 * anything already typed); long-press sends it straight away.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun QuickReplySheet(
    replies: List<String>,
    onDismiss: () -> Unit,
    onInsert: (String) -> Unit,
    onSend: (String) -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("quick_reply_sheet")) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(tr("Quick replies"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp))
            Text(
                "Tap to add to your message. Long-press to send now.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            if (replies.isEmpty()) {
                Text(
                    "No saved replies yet. Long-press a message you sent and pick Save as quick reply.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(24.dp),
                )
            }
            replies.forEach { reply ->
                Text(
                    reply,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { onInsert(reply) },
                            onLongClick = { onSend(reply) },
                            onLongClickLabel = "Send now",
                        )
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .testTag("quick_reply_item"),
                )
            }
            Text(
                "Edit the list in Settings › Chats.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

/** Shown over a thread whose last text looks like a scam. */
@Composable
internal fun SpamBanner(reason: String, onReport: () -> Unit, onSafe: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().testTag("spam_banner"),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
            Text("Likely spam", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                "$reason. Don't share codes or pay anyone from this text.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onSafe) { Text(tr("It's safe")) }
                TextButton(onClick = onReport) { Text(tr("Report spam")) }
            }
        }
    }
}

@Composable
internal fun ReportSpamDialog(sender: String, onDismiss: () -> Unit, onReport: (alsoTrai: Boolean) -> Unit) {
    var alsoTrai by remember { mutableStateOf(true) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Report spam?")) },
        text = {
            Column {
                Text("$sender will be blocked and their texts will go to Spam.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoTrai, onCheckedChange = { alsoTrai = it }, modifier = Modifier.testTag("report_trai"))
                    Text("Also report to TRAI by texting 1909 (you review the text before it's sent)")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onReport(alsoTrai) }, modifier = Modifier.testTag("report_confirm")) { Text(tr("Report")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/**
 * Opens a text to 1909, TRAI's complaint number, in the format it asks for: the spam text,
 * the sender and the date it came. The user sends it themselves.
 */
internal fun reportToTrai(context: Context, message: MessageRow) {
    val date = SimpleDateFormat("dd/MM/yy", Locale.US).format(Date(message.date))
    val body = "${message.body.take(100)}, ${message.address}, $date"
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:1909"))
        .putExtra("sms_body", body)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
