package app.sortbox.sms.ui.setup

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Shown until the user sets Sortbox as the default SMS app, which Android requires before we
 *  can read or send messages. */
@Composable
fun DefaultAppGate(onRequestDefault: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Set Sortbox as your default messaging app",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "Android only lets the default SMS app read and sort your messages. " +
                "Nothing leaves your phone.",
            modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onRequestDefault) {
            Text(tr("Continue"))
        }
    }
}
