package app.sortbox.sms.telephony

import android.app.Service
import android.content.Intent
import android.os.IBinder
import app.sortbox.core.SmsUris
import app.sortbox.sms.SortboxApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Sends the quick replies other apps ask for, such as "Respond via message" on an incoming call. */
class HeadlessSmsSendService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val link = intent?.dataString?.let(SmsUris::parse)
        val body = intent?.getStringExtra(Intent.EXTRA_TEXT)
        if (link == null || body.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val repository = (application as SortboxApp).container.messageRepository()
        scope.launch {
            try {
                link.recipients.forEach { repository.send(it, body) }
            } catch (e: Exception) {
                android.util.Log.w("HeadlessSmsSendService", "Failed to send quick reply", e)
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
