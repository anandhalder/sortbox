package app.sortbox.sms.notify

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.app.RemoteInput
import app.sortbox.sms.SortboxApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the Reply, Mark as read and Copy code buttons on a message notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1)
        val address = intent.getStringExtra(EXTRA_ADDRESS) ?: return
        if (threadId < 0) return
        val repository = (context.applicationContext as SortboxApp).container.messageRepository()

        when (intent.action) {
            ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(KEY_REPLY)?.toString()?.trim()
                if (text.isNullOrEmpty()) return
                (context.applicationContext as SortboxApp).container.settings.recordQuickReplyUse(text)
                runAsync { repository.send(address, text); repository.markRead(threadId) }
            }
            ACTION_MARK_READ -> runAsync { repository.markRead(threadId) }
            ACTION_COPY_OTP -> {
                val otp = intent.getStringExtra(EXTRA_OTP) ?: return
                copyToClipboard(context, otp)
            }
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                block()
            } catch (e: Exception) {
                android.util.Log.w("NotificationAction", "Action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private fun copyToClipboard(context: Context, otp: String) {
        val clip = ClipData.newPlainText("One-time code", otp)
        // Keep the code out of the clipboard preview on Android 13 and later.
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        // Android 13 and later show their own "Copied" confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "Copied $otp", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_REPLY = "app.sortbox.sms.action.REPLY"
        const val ACTION_MARK_READ = "app.sortbox.sms.action.MARK_READ"
        const val ACTION_COPY_OTP = "app.sortbox.sms.action.COPY_OTP"
        const val EXTRA_THREAD_ID = "thread_id"
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_OTP = "otp"
        const val KEY_REPLY = "reply_text"
    }
}
