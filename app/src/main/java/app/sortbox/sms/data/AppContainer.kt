package app.sortbox.sms.data

import android.content.Context
import app.sortbox.sms.notify.MessageNotifier
import app.sortbox.sms.telephony.SmsProviderReader
import app.sortbox.sms.telephony.SmsSender
import app.sortbox.sms.ui.inbox.InboxViewModel

/** Small hand-rolled DI container. Kept intentionally simple for the MVP; revisit with Hilt
 *  only if the dependency graph grows past this. */
class AppContainer(private val context: Context) {
    val database by lazy { SortboxDatabase.get(context) }
    val reader by lazy { SmsProviderReader(context) }
    private val sender by lazy { SmsSender(context) }
    val notifier by lazy {
        MessageNotifier(
            context,
            savedReplies = { settings.quickRepliesByUse() },
            bubblesAllowed = { !settings.appLock.value && settings.lockedTabs.value.isEmpty() },
        )
    }
    private val repository by lazy { MessageRepository(context, reader, sender, notifier, database) }
    private val viewModel by lazy { InboxViewModel(repository, context) }

    val insights by lazy { app.sortbox.sms.insights.InsightsRepository(reader, database.insightStateDao()) }

    val settings by lazy { app.sortbox.sms.settings.Settings(context) }

    val moneyRules by lazy { app.sortbox.sms.money.MoneyRulesStore(context) }

    val backupManager by lazy { app.sortbox.sms.backup.BackupManager(context, database, moneyRules) }

    fun messageRepository(): MessageRepository = repository

    /** Application-scoped, so it survives the [app.sortbox.sms.MainActivity] recreation we do
     *  when the default-SMS-app status changes. */
    fun inboxViewModel(): InboxViewModel = viewModel
}
