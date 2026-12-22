package app.sortbox.sms.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.sortbox.sms.SortboxApp
import app.sortbox.sms.data.ScheduledMessageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Sends scheduled texts. Each one gets an alarm; exact when the system allows it, otherwise
 * within a few minutes of the chosen time (Android batches inexact alarms in Doze).
 */
object ScheduledSender {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun arm(context: Context, message: ScheduledMessageEntity) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = pendingIntent(context, message.id)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, message.sendAt, pending)
                return
            } catch (_: SecurityException) {
                // Permission was revoked between check and schedule; fall back to inexact.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, message.sendAt, pending)
    }

    fun disarm(context: Context, id: Long) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context, id))
    }

    /** Sends one scheduled text now and removes it from the queue. */
    suspend fun sendNow(context: Context, id: Long) {
        val container = (context.applicationContext as SortboxApp).container
        val dao = container.database.scheduledDao()
        val message = dao.get(id) ?: return
        container.messageRepository().send(message.address, message.body, message.subscriptionId)
        dao.delete(id)
    }

    /** Alarms don't survive a reboot; arm them again, sending any that came due meanwhile. */
    suspend fun rearmAll(context: Context) {
        val container = (context.applicationContext as SortboxApp).container
        val now = System.currentTimeMillis()
        container.database.scheduledDao().getAll().forEach {
            if (it.sendAt <= now) sendNow(context, it.id) else arm(context, it)
        }
    }

    private fun pendingIntent(context: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id.toInt(),
            Intent(context, ScheduledSendReceiver::class.java).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    internal fun launch(block: suspend () -> Unit) = scope.launch { block() }

    const val EXTRA_ID = "scheduled_id"
}

class ScheduledSendReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        ScheduledSender.launch {
            try {
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    ScheduledSender.rearmAll(context.applicationContext)
                    app.sortbox.sms.reminders.MessageReminders.rearmAll(context.applicationContext)
                } else {
                    val id = intent.getLongExtra(ScheduledSender.EXTRA_ID, -1)
                    if (id >= 0) ScheduledSender.sendNow(context.applicationContext, id)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
