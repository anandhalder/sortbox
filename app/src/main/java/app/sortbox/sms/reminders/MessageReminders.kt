package app.sortbox.sms.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.sortbox.sms.SortboxApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** "Remind me about this message" at [at]: a notification then, and a card in Reminders until done. */
data class MessageReminder(
    val id: Long,
    val threadId: Long,
    val address: String,
    val title: String,
    val body: String,
    val at: Long,
)

/**
 * Message reminders, kept in a small private preferences file (just a snippet of the text, not
 * the whole chat) with one alarm each, like scheduled messages.
 */
object MessageReminders {
    private const val PREFS = "message_reminders"
    private const val KEY = "items"
    private const val EXTRA_ID = "reminder_id"

    private val _items = MutableStateFlow<List<MessageReminder>?>(null)

    /** All reminders, soonest first. */
    fun items(context: Context): StateFlow<List<MessageReminder>?> {
        if (_items.value == null) _items.value = load(context)
        return _items.asStateFlow()
    }

    fun add(context: Context, threadId: Long, address: String, title: String, body: String, at: Long) {
        val reminder = MessageReminder(System.currentTimeMillis(), threadId, address, title, body.take(280), at)
        save(context, load(context) + reminder)
        arm(context, reminder)
    }

    fun remove(context: Context, id: Long) {
        disarm(context, id)
        save(context, load(context).filterNot { it.id == id })
    }

    /** The alarm went off: notify, and keep the card in Reminders until it's marked done. */
    internal fun fire(context: Context, id: Long) {
        val reminder = load(context).firstOrNull { it.id == id } ?: return
        (context.applicationContext as SortboxApp).container.notifier.notifyReminder(
            key = "msg:$id",
            threadId = reminder.threadId,
            address = reminder.address,
            title = "Reminder: ${reminder.title}",
            text = reminder.body,
        )
    }

    /** Alarms don't survive a reboot: arm future ones again and fire any that came due meanwhile. */
    fun rearmAll(context: Context) {
        val now = System.currentTimeMillis()
        load(context).forEach { if (it.at <= now) fire(context, it.id) else arm(context, it) }
    }

    private fun arm(context: Context, reminder: MessageReminder) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = pendingIntent(context, reminder.id)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.at, pending)
                return
            } catch (_: SecurityException) {
                // Permission was revoked between check and schedule; fall back to inexact.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.at, pending)
    }

    private fun disarm(context: Context, id: Long) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context, id))
    }

    private fun pendingIntent(context: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id.toInt(),
            Intent(context, MessageReminderReceiver::class.java).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun load(context: Context): List<MessageReminder> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                MessageReminder(
                    id = o.getLong("id"),
                    threadId = o.getLong("threadId"),
                    address = o.getString("address"),
                    title = o.getString("title"),
                    body = o.getString("body"),
                    at = o.getLong("at"),
                )
            }
        }.getOrDefault(emptyList()).sortedBy { it.at }
    }

    private fun save(context: Context, items: List<MessageReminder>) {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id).put("threadId", it.threadId).put("address", it.address)
                    .put("title", it.title).put("body", it.body).put("at", it.at),
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
        _items.value = items.sortedBy { it.at }
    }

    internal fun idFrom(intent: Intent): Long = intent.getLongExtra(EXTRA_ID, -1)
}

class MessageReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = MessageReminders.idFrom(intent)
        if (id >= 0) MessageReminders.fire(context.applicationContext, id)
    }
}
