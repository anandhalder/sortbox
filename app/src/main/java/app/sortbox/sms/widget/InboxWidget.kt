package app.sortbox.sms.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import app.sortbox.core.Category
import app.sortbox.core.OtpExtractor
import app.sortbox.sms.MainActivity
import app.sortbox.sms.R
import app.sortbox.sms.SortboxApp
import app.sortbox.sms.data.SortedConversation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Home-screen widget: unread texts per tab, the newest personal message and the latest code. */
class InboxWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                render(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Redraws every placed widget. Cheap when none are placed. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, InboxWidget::class.java))
            if (ids.isEmpty()) return
            scope.launch { runCatching { render(context.applicationContext, manager, ids) } }
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val container = (context.applicationContext as SortboxApp).container
            val all = runCatching { container.messageRepository().observeSortedInbox().first() }.getOrElse { return }
            val visible = all.filter { !it.isArchived && !it.isSpam && !it.isHidden }
            val views = build(context, visible, locked = container.settings.appLock.value)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        internal fun build(context: Context, conversations: List<SortedConversation>, locked: Boolean = false): RemoteViews {
            fun unread(category: Category) = conversations.filter { it.category == category }.sumOf { it.unreadCount }
            val personal = conversations.filter { it.category == Category.PERSONAL }.maxByOrNull { it.date }
            val personalUnread = unread(Category.PERSONAL)
            val code = if (locked) null else conversations.filter { it.category == Category.OTP && it.unreadCount > 0 }
                .maxByOrNull { it.date }?.let { OtpExtractor.extract(it.snippet)?.let { otp -> "${it.title}: $otp" } }
            val otpUnread = unread(Category.OTP)

            return RemoteViews(context.packageName, R.layout.widget_inbox).apply {
                setTextViewText(
                    R.id.widget_personal,
                    when {
                        personal == null -> "No messages yet"
                        locked && personalUnread > 0 -> "$personalUnread unread personal messages"
                        locked -> "Locked — open Sortbox to read"
                        personalUnread > 0 -> "$personalUnread unread · ${personal.title}: ${personal.snippet}"
                        else -> "${personal.title}: ${personal.snippet}"
                    },
                )
                val tx = unread(Category.TRANSACTIONS)
                setTextViewText(R.id.widget_transactions, if (tx > 0) "Transactions · $tx unread" else "Transactions · all read")
                setTextViewText(
                    R.id.widget_otp,
                    when {
                        locked && otpUnread > 0 -> "$otpUnread unread code${if (otpUnread == 1) "" else "s"}"
                        locked -> "No new codes"
                        else -> code?.let { "Code $it" } ?: "No new codes"
                    },
                )

                val open = PendingIntent.getActivity(
                    context, 0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                setOnClickPendingIntent(R.id.widget_root, open)
                val compose = PendingIntent.getActivity(
                    context, 1,
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"), context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                setOnClickPendingIntent(R.id.widget_compose, compose)
            }
        }
    }
}
