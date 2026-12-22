package app.sortbox.sms.notify

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.content.ContextCompat
import app.sortbox.core.Category
import app.sortbox.sms.MainActivity
import app.sortbox.sms.R
import app.sortbox.sms.telephony.MessageRow

/**
 * Posts one notification per conversation, with Reply, Mark as read and, for one-time codes,
 * Copy code. Each inbox tab has its own channel, so the user can silence Promotions in system
 * settings while keeping Personal and OTP loud.
 */
class MessageNotifier(
    private val context: Context,
    /** The user's saved replies, most used first, offered as one-tap choices on Reply. */
    private val savedReplies: () -> List<String> = { emptyList() },
    /** False while an app or tab lock is on: a bubble would show the chat without asking. */
    private val bubblesAllowed: () -> Boolean = { false },
) {

    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                channel(CHANNEL_PERSONAL, context.getString(R.string.tab_personal), NotificationManagerCompat.IMPORTANCE_HIGH),
                channel(CHANNEL_OTP, context.getString(R.string.channel_otp), NotificationManagerCompat.IMPORTANCE_HIGH),
                channel(CHANNEL_TRANSACTIONS, context.getString(R.string.tab_transactions), NotificationManagerCompat.IMPORTANCE_DEFAULT),
                channel(CHANNEL_PROMOTIONS, context.getString(R.string.tab_promotions), NotificationManagerCompat.IMPORTANCE_LOW),
                channel(CHANNEL_REMINDERS, context.getString(R.string.channel_reminders), NotificationManagerCompat.IMPORTANCE_DEFAULT),
                channel(CHANNEL_DELIVERIES, context.getString(R.string.channel_deliveries), NotificationManagerCompat.IMPORTANCE_DEFAULT),
            ),
        )
    }

    private fun channel(id: String, name: String, importance: Int) =
        NotificationChannelCompat.Builder(id, importance).setName(name).build()

    fun notifyConversation(
        threadId: Long,
        address: String,
        title: String,
        messages: List<MessageRow>,
        category: Category,
        otp: String?,
    ) {
        if (messages.isEmpty() || !canPost()) return

        // Chats with people are Android "conversations": they get the Conversations section of the
        // shade, can be made Priority, and can open as a bubble. That needs a long-lived shortcut.
        val isPerson = category == Category.PERSONAL && app.sortbox.core.SenderId.parse(address).isPhoneNumber
        val avatar = if (isPerson) avatarIcon(title) else null
        val sender = Person.Builder().setName(title).setKey(address).setIcon(avatar).build()
        val me = Person.Builder().setName("You").build()
        val style = NotificationCompat.MessagingStyle(me)
        messages.forEach { style.addMessage(it.body, it.date, sender) }

        val id = notificationId(threadId)
        val builder = NotificationCompat.Builder(context, channelFor(category))
            .setSmallIcon(R.drawable.ic_stat_message)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setWhen(messages.last().date)
            .setContentIntent(openThreadIntent(threadId, address))
            .addAction(replyAction(threadId, address, messages.last().body))
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_stat_message,
                    "Mark as read",
                    actionIntent(NotificationActionReceiver.ACTION_MARK_READ, threadId, address, mutable = false),
                ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    .setShowsUserInterface(false)
                    .build(),
            )

        if (avatar != null) {
            val shortcutId = "thread_$threadId"
            val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
                .setShortLabel(title)
                .setLongLived(true)
                .setPerson(sender)
                .setIcon(avatar)
                .setLocusId(LocusIdCompat(shortcutId))
                .setIntent(MainActivity.viewThreadIntent(context, threadId, address))
                .build()
            runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }
            builder.setShortcutId(shortcutId).setLocusId(LocusIdCompat(shortcutId))
            if (bubblesAllowed()) builder.setBubbleMetadata(bubble(threadId, address, avatar))
        }

        if (otp != null) {
            val copy = actionIntent(NotificationActionReceiver.ACTION_COPY_OTP, threadId, address, mutable = false) {
                putExtra(NotificationActionReceiver.EXTRA_OTP, otp)
            }
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_stat_message, "Copy $otp", copy)
                    .setShowsUserInterface(false)
                    .build(),
            )
        }

        try {
            manager.notify(TAG, id, builder.build())
        } catch (e: SecurityException) {
            // Notification permission was revoked between the check and the post.
        }
    }

    /** A reminder for a bill due soon or a trip coming up. Tapping it opens the text it came from. */
    fun notifyReminder(key: String, threadId: Long, address: String, title: String, text: String) {
        if (!canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openThreadIntent(threadId, address))
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(REMINDER_TAG, key.hashCode(), notification)
        } catch (_: SecurityException) {
            // Notification permission was revoked between the check and the post.
        }
    }

    /**
     * One notification per parcel, updated in place as texts arrive: Ordered, Shipped, Out for
     * delivery, Delivered, with a progress bar.
     */
    fun notifyDelivery(threadId: Long, address: String, shipment: app.sortbox.core.Shipment) {
        if (!canPost()) return
        val steps = listOf(
            app.sortbox.core.ShipmentStatus.ORDERED to "Ordered",
            app.sortbox.core.ShipmentStatus.SHIPPED to "Shipped",
            app.sortbox.core.ShipmentStatus.OUT_FOR_DELIVERY to "Out for delivery",
            app.sortbox.core.ShipmentStatus.DELIVERED to "Delivered",
        )
        val step = steps.indexOfFirst { it.first == shipment.status }
        val status = if (step >= 0) steps[step].second else "Cancelled"
        val detail = listOfNotNull(
            shipment.expected?.takeIf { shipment.status != app.sortbox.core.ShipmentStatus.DELIVERED }
                ?.let { "Arriving " + it.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")) },
            shipment.orderId?.let { "Order $it" },
        ).joinToString(" · ")
        val builder = NotificationCompat.Builder(context, CHANNEL_DELIVERIES)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("${shipment.merchant}: $status")
            .setContentText(detail.ifEmpty { "Tap to see the text" })
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openThreadIntent(threadId, address))
            .setOnlyAlertOnce(shipment.status != app.sortbox.core.ShipmentStatus.OUT_FOR_DELIVERY)
            .setAutoCancel(shipment.status == app.sortbox.core.ShipmentStatus.DELIVERED)
        if (step >= 0) builder.setProgress(steps.lastIndex, step, false)
        try {
            manager.notify(DELIVERY_TAG, shipment.key.lowercase().hashCode(), builder.build())
        } catch (_: SecurityException) {
        }
    }

    /** For hidden chats: says a message arrived, without who or what, and opens the app. */
    fun notifyDiscreet(threadId: Long) {
        if (!canPost()) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_PERSONAL)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("Sortbox")
            .setContentText("New message")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(TAG, notificationId(threadId), notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(threadId: Long) {
        manager.cancel(TAG, notificationId(threadId))
    }

    /** A deleted chat: drop its notification and its conversation shortcut. */
    fun forget(threadId: Long) {
        cancel(threadId)
        runCatching { ShortcutManagerCompat.removeLongLivedShortcuts(context, listOf("thread_$threadId")) }
    }

    private fun canPost(): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** Opens the chat in a floating bubble. Bubbles need a mutable PendingIntent. */
    private fun bubble(threadId: Long, address: String, icon: IconCompat): NotificationCompat.BubbleMetadata {
        val intent = Intent(context, app.sortbox.sms.BubbleActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(android.net.Uri.parse("sortbox://thread/$threadId"))
            .putExtra(MainActivity.EXTRA_THREAD_ID, threadId)
            .putExtra(MainActivity.EXTRA_ADDRESS, address)
        val pending = PendingIntent.getActivity(
            context,
            notificationId(threadId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
        )
        return NotificationCompat.BubbleMetadata.Builder(pending, icon)
            .setDesiredHeight(600)
            .setSuppressNotification(false)
            .build()
    }

    /** A round letter avatar, coloured by name, for the shortcut, bubble and notification. */
    private fun avatarIcon(name: String): IconCompat {
        val size = 192
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val palette = intArrayOf(0xFF1A73E8.toInt(), 0xFF188038.toInt(), 0xFFD93025.toInt(), 0xFF9334E6.toInt(), 0xFFE37400.toInt(), 0xFF00897B.toInt())
        val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[(name.hashCode() and Int.MAX_VALUE) % palette.size]
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, fill)
        val letter = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#"
        val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = size * 0.45f
            textAlign = android.graphics.Paint.Align.CENTER
        }
        canvas.drawText(letter, size / 2f, size / 2f - (text.descent() + text.ascent()) / 2f, text)
        return IconCompat.createWithBitmap(bitmap)
    }

    private fun replyAction(threadId: Long, address: String, lastBody: String): NotificationCompat.Action {
        // One-tap choices for people (not businesses): smart replies first, then the top saved ones.
        val choices = if (!app.sortbox.core.SenderId.parse(address).isPhoneNumber) emptyList()
        else (app.sortbox.core.SmartReplies.suggest(address, lastBody) + savedReplies().take(2)).distinct().take(5)
        val input = RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY)
            .setLabel("Reply")
            .setChoices(choices.toTypedArray<CharSequence>())
            .build()
        return NotificationCompat.Action.Builder(
            R.drawable.ic_send,
            "Reply",
            actionIntent(NotificationActionReceiver.ACTION_REPLY, threadId, address, mutable = true),
        ).addRemoteInput(input)
            .setAllowGeneratedReplies(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()
    }

    private fun openThreadIntent(threadId: Long, address: String): PendingIntent {
        val intent = MainActivity.viewThreadIntent(context, threadId, address)
        return PendingIntent.getActivity(
            context,
            notificationId(threadId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(
        action: String,
        threadId: Long,
        address: String,
        mutable: Boolean,
        extras: Intent.() -> Unit = {},
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
            .putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
            .apply(extras)
        // Inline reply writes the typed text into the intent, so that one must be mutable.
        val mutability = if (mutable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else if (mutable) {
            0
        } else {
            PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId(threadId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutability,
        )
    }

    private fun channelFor(category: Category) = when (category) {
        Category.PERSONAL -> CHANNEL_PERSONAL
        Category.OTP -> CHANNEL_OTP
        Category.TRANSACTIONS -> CHANNEL_TRANSACTIONS
        Category.PROMOTIONS -> CHANNEL_PROMOTIONS
    }

    private fun notificationId(threadId: Long): Int = (threadId xor (threadId ushr 32)).toInt()

    private companion object {
        const val TAG = "thread"
        const val CHANNEL_PERSONAL = "personal"
        const val CHANNEL_OTP = "otp"
        const val CHANNEL_TRANSACTIONS = "transactions"
        const val CHANNEL_PROMOTIONS = "promotions"
        const val CHANNEL_DELIVERIES = "deliveries"
        const val DELIVERY_TAG = "delivery"
        const val CHANNEL_REMINDERS = "reminders"
        private const val REMINDER_TAG = "reminder"
    }
}
