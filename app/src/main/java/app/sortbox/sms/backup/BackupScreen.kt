package app.sortbox.sms.backup

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.sortbox.sms.ui.chrome.AppScaffold
import androidx.compose.material3.Text
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.sms.R
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Back up to, or restore from, a file the user picks (Drive, Downloads, a USB stick...). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(backupManager: BackupManager, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }

    fun run(action: suspend () -> String) {
        busy = true
        status = null
        scope.launch {
            status = try {
                action()
            } catch (_: PasswordRequiredException) {
                "This backup is password-protected. Type its password above and try again."
            } catch (_: app.sortbox.core.WrongPasswordException) {
                "Wrong password, or the file is damaged."
            } catch (e: Exception) {
                "Failed: ${e.message ?: e.javaClass.simpleName}"
            }
            busy = false
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val pw = password
            run {
                val count = backupManager.export(uri, pw.toCharArray().takeIf { it.isNotEmpty() })
                if (pw.isEmpty()) "Backed up $count messages." else "Backed up $count messages, encrypted with your password."
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val r = backupManager.import(uri, password.toCharArray().takeIf { it.isNotEmpty() })
            "Restored ${r.messagesAdded} messages (${r.messagesSkipped} were already here) and ${r.settingsRestored} settings."
        }
    }

    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr("Backup and restore")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Saves all your texts, sorting rules and blocks to one file. Store it anywhere, " +
                    "such as Google Drive or Downloads, and restore it on this or a new phone. " +
                    "Restoring twice won't create duplicates.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(tr("Password (optional)")) },
                supportingText = { Text("Encrypts the backup. You'll need it to restore; it can't be recovered.") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("backup_password"),
            )
            Button(
                onClick = {
                    val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    exportLauncher.launch("sortbox-backup-$stamp.json")
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Back up now")) }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Restore from a file")) }
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
