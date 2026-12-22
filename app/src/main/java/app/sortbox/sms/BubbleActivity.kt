package app.sortbox.sms

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import app.sortbox.sms.ui.conversation.ConversationScreen

/**
 * One chat in a floating bubble (Android 11+). The system shows it from a conversation
 * notification. Bubbles are only offered when no app lock or tab lock is on, so this needs no
 * unlock step of its own.
 */
class BubbleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val threadId = intent.getLongExtra(MainActivity.EXTRA_THREAD_ID, -1)
        val address = intent.getStringExtra(MainActivity.EXTRA_ADDRESS)
        if (threadId < 0 || address == null) { finish(); return }
        val container = (application as SortboxApp).container
        setContent {
            SortboxTheme(container.settings) {
                Surface(Modifier.fillMaxSize()) {
                    ConversationScreen(
                        repository = container.messageRepository(),
                        settings = container.settings,
                        threadId = threadId,
                        address = address,
                        initialDraft = "",
                        onBack = ::finish,
                    )
                }
            }
        }
    }
}
