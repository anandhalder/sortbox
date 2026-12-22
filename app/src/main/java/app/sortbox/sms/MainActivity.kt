package app.sortbox.sms

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.lifecycleScope
import app.sortbox.core.SmsUris
import app.sortbox.sms.backup.BackupScreen
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.telephony.DefaultSmsApp
import app.sortbox.sms.ui.compose.NewMessageScreen
import app.sortbox.sms.ui.conversation.ConversationScreen
import app.sortbox.sms.ui.inbox.ArchivedScreen
import app.sortbox.sms.ui.inbox.BlockListScreen
import app.sortbox.sms.ui.inbox.InboxScreen
import app.sortbox.sms.ui.inbox.SpamScreen
import app.sortbox.sms.ui.search.SearchScreen
import app.sortbox.sms.ui.inbox.InboxViewModel
import app.sortbox.sms.ui.setup.DefaultAppGate
import kotlinx.coroutines.launch

/** The app's screens. Three screens don't need a navigation library. */
sealed interface Screen {
    data object Inbox : Screen
    data class Conversation(val threadId: Long, val address: String, val draft: String = "") : Screen
    data class NewMessage(val draft: String = "") : Screen
    data object Search : Screen
    data object Archived : Screen
    data object Spam : Screen
    data object BlockList : Screen
    data object Backup : Screen
    data object Upcoming : Screen
    data object Parcels : Screen
    data object Settings : Screen
    data object Starred : Screen
    data object Money : Screen
    data object Hidden : Screen
    data object Folders : Screen
    data object Cleanup : Screen
}

class MainActivity : ComponentActivity() {

    private val container get() = (application as SortboxApp).container
    private val repository: MessageRepository get() = container.messageRepository()
    private val viewModel: InboxViewModel by lazy { container.inboxViewModel() }

    private val isDefault = mutableStateOf(false)
    private val screen = mutableStateOf<Screen>(Screen.Inbox)

    private val requestDefaultSmsRole =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            refreshDefaultStatus()
        }

    /** True while the app lock is showing. */
    private val locked = mutableStateOf(false)
    private var afterCredential: (() -> Unit)? = null
    private val confirmCredential =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) afterCredential?.invoke()
            afterCredential = null
        }

    /**
     * Asks for the fingerprint, face or screen lock, then runs [onSuccess]. With no screen lock
     * set there's nothing to check against, so it just runs.
     */
    fun authenticate(title: String, onSuccess: () -> Unit) {
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        if (keyguard?.isDeviceSecure != true) { onSuccess(); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val builder = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(title)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            builder.build().authenticate(
                android.os.CancellationSignal(),
                mainExecutor,
                object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }
                },
            )
        } else {
            @Suppress("DEPRECATION")
            val intent = keyguard.createConfirmDeviceCredentialIntent(title, null) ?: run { onSuccess(); return }
            afterCredential = onSuccess
            confirmCredential.launch(intent)
        }
    }

    private fun unlockApp() {
        authenticate("Unlock Sortbox") {
            app.sortbox.sms.security.AppLock.onUnlocked()
            locked.value = false
        }
    }

    private fun refreshLock() {
        val enabled = container.settings.appLock.value
        locked.value = app.sortbox.sms.security.AppLock.needsUnlock(enabled)
        // Keep chats out of the recent-apps preview and screenshots while the lock is on.
        if (enabled) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onStart() {
        super.onStart()
        refreshLock()
        lifecycleScope.launch {
            container.settings.appLock.collect { enabled ->
                if (enabled) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        app.sortbox.sms.security.AppLock.onBackground()
    }

    private val requestRuntimePermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        isDefault.value = isDefaultSmsApp()
        screen.value = savedInstanceState?.let(::restoreScreen) ?: Screen.Inbox
        if (savedInstanceState == null) {
            viewModel.openLandingTab()
            handleIntent(intent)
        }

        setContent {
            SortboxTheme(container.settings) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val isDefaultApp by isDefault
                    val isLocked by locked
                    if (isDefaultApp && isLocked) {
                        app.sortbox.sms.security.LockScreen(onUnlock = ::unlockApp)
                    } else if (isDefaultApp) {
                        LaunchedEffect(Unit) { askForNotificationPermission() }
                        AppNavigation()
                    } else {
                        DefaultAppGate(onRequestDefault = ::requestBecomeDefaultSmsApp)
                    }
                }
            }
        }
    }

    /** Screens under the current one, so Back returns to where you came from. */
    private val backStack = ArrayDeque<Screen>()
    private var goingBack = false
    private var pendingOpenJob: kotlinx.coroutines.Job? = null

    private fun navigate(to: Screen) {
        pendingOpenJob?.cancel()
        backStack.addLast(screen.value)
        goingBack = false
        screen.value = to
    }

    private fun back() {
        pendingOpenJob?.cancel()
        goingBack = true
        screen.value = backStack.removeLastOrNull() ?: Screen.Inbox
    }

    @Composable
    private fun AppNavigation() {
        val current by screen
        BackHandler(enabled = current != Screen.Inbox) { back() }
        // Opening a screen slides it in from the right; going back slides it away again.
        AnimatedContent(
            targetState = current,
            contentKey = { it::class },
            transitionSpec = {
                val dir = if (goingBack) -1 else 1
                (slideInHorizontally(tween(300)) { w -> dir * w } + fadeIn(tween(300))) togetherWith
                    (slideOutHorizontally(tween(300)) { w -> -dir * w / 4 } + fadeOut(tween(200)))
            },
            label = "screen",
        ) { s ->
            ScreenContent(s)
        }
    }

    @Composable
    private fun ScreenContent(s: Screen) {
        when (s) {
            Screen.Inbox -> InboxScreen(
                viewModel = viewModel,
                onOpenConversation = { navigate(Screen.Conversation(it.threadId, it.address)) },
                onNewMessage = { navigate(Screen.NewMessage()) },
                onSearch = { navigate(Screen.Search) },
                onArchived = { navigate(Screen.Archived) },
                onSpam = { navigate(Screen.Spam) },
                onBlockList = { navigate(Screen.BlockList) },
                onBackup = { navigate(Screen.Backup) },
                onParcels = { navigate(Screen.Parcels) },
                remindersContent = { padding ->
                    app.sortbox.sms.insights.UpcomingList(
                        insights = container.insights,
                        onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                        contentPadding = padding,
                    )
                },
                financeContent = { padding ->
                    app.sortbox.sms.money.MoneyContent(
                        reader = container.reader,
                        rules = container.moneyRules,
                        maskBalances = container.settings.maskBalances.collectAsState().value,
                        onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                        contentPadding = padding,
                    )
                },
                onSettings = { navigate(Screen.Settings) },
                onStarred = { navigate(Screen.Starred) },
                onHidden = { authenticate("Show hidden chats") { navigate(Screen.Hidden) } },
                onFolders = { navigate(Screen.Folders) },
                onCleanup = { navigate(Screen.Cleanup) },
                lockedTabs = container.settings.lockedTabs.collectAsState().value,
                onAuthenticate = ::authenticate,
                bottomTabs = container.settings.bottomTabs.collectAsState().value,
                swipeRight = container.settings.swipeRight.collectAsState().value,
                swipeLeft = container.settings.swipeLeft.collectAsState().value,
            )
            is Screen.Conversation -> ConversationScreen(
                repository = repository,
                settings = container.settings,
                threadId = s.threadId,
                address = s.address,
                initialDraft = s.draft,
                onBack = ::back,
            )
            is Screen.NewMessage -> NewMessageScreen(
                repository = repository,
                onBack = ::back,
                onRecipientChosen = { address -> openConversation(address, s.draft) },
            )
            Screen.Search -> SearchScreen(
                repository = repository,
                onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                onBack = ::back,
            )
            Screen.Archived -> ArchivedScreen(
                viewModel = viewModel,
                onOpen = { navigate(Screen.Conversation(it.threadId, it.address)) },
                onBack = ::back,
            )
            Screen.Spam -> SpamScreen(
                viewModel = viewModel,
                onOpen = { navigate(Screen.Conversation(it.threadId, it.address)) },
                onBack = ::back,
            )
            Screen.BlockList -> BlockListScreen(viewModel = viewModel, onBack = ::back)
            Screen.Backup -> BackupScreen(backupManager = container.backupManager, onBack = ::back)
            Screen.Cleanup -> app.sortbox.sms.ui.cleanup.CleanupScreen(onBack = ::back)
            Screen.Folders -> app.sortbox.sms.ui.folders.FoldersScreen(
                repository = repository,
                settings = container.settings,
                onBack = ::back,
            )
            Screen.Hidden -> app.sortbox.sms.ui.inbox.HiddenScreen(
                viewModel = viewModel,
                onOpen = { navigate(Screen.Conversation(it.threadId, it.address)) },
                onBack = ::back,
            )
            Screen.Money -> app.sortbox.sms.money.MoneyScreen(
                reader = container.reader,
                rules = container.moneyRules,
                maskBalances = container.settings.maskBalances.value,
                onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                onBack = ::back,
            )
            Screen.Starred -> app.sortbox.sms.ui.starred.StarredScreen(
                repository = repository,
                onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                onBack = ::back,
            )
            Screen.Settings -> app.sortbox.sms.settings.SettingsScreen(settings = container.settings, onBack = ::back)
            Screen.Upcoming -> app.sortbox.sms.insights.UpcomingScreen(
                insights = container.insights,
                onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                onBack = ::back,
            )
            Screen.Parcels -> app.sortbox.sms.insights.ParcelsScreen(
                insights = container.insights,
                onOpen = { threadId, address -> navigate(Screen.Conversation(threadId, address)) },
                onBack = ::back,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshDefaultStatus()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        saveScreenTo(screen.value, outState)
        val stackBundles = ArrayList<Bundle>(backStack.size)
        for (entry in backStack) {
            stackBundles += Bundle().also { saveScreenTo(entry, it) }
        }
        outState.putParcelableArrayList(KEY_BACK_STACK, stackBundles)
    }

    private fun saveScreenTo(s: Screen, out: Bundle) {
        when (s) {
            Screen.Inbox -> out.putString(KEY_SCREEN, "inbox")
            Screen.Search -> out.putString(KEY_SCREEN, "search")
            Screen.Archived -> out.putString(KEY_SCREEN, "archived")
            Screen.Spam -> out.putString(KEY_SCREEN, "spam")
            Screen.BlockList -> out.putString(KEY_SCREEN, "block_list")
            Screen.Backup -> out.putString(KEY_SCREEN, "backup")
            Screen.Upcoming -> out.putString(KEY_SCREEN, "upcoming")
            Screen.Parcels -> out.putString(KEY_SCREEN, "parcels")
            Screen.Settings -> out.putString(KEY_SCREEN, "settings")
            Screen.Starred -> out.putString(KEY_SCREEN, "starred")
            Screen.Money -> out.putString(KEY_SCREEN, "money")
            Screen.Hidden -> out.putString(KEY_SCREEN, "hidden")
            Screen.Folders -> out.putString(KEY_SCREEN, "folders")
            Screen.Cleanup -> out.putString(KEY_SCREEN, "cleanup")
            is Screen.Conversation -> {
                out.putString(KEY_SCREEN, "conversation")
                out.putLong(EXTRA_THREAD_ID, s.threadId)
                out.putString(EXTRA_ADDRESS, s.address)
                out.putString(KEY_DRAFT, s.draft)
            }
            is Screen.NewMessage -> {
                out.putString(KEY_SCREEN, "new")
                out.putString(KEY_DRAFT, s.draft)
            }
        }
    }

    private fun restoreScreen(state: Bundle): Screen? {
        backStack.clear()
        val stackBundles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            state.getParcelableArrayList(KEY_BACK_STACK, Bundle::class.java)
        } else {
            @Suppress("DEPRECATION")
            state.getParcelableArrayList(KEY_BACK_STACK)
        }
        stackBundles?.mapNotNull(::restoreSingleScreen)?.forEach(backStack::addLast)
        return restoreSingleScreen(state)
    }

    private fun restoreSingleScreen(state: Bundle): Screen? = when (state.getString(KEY_SCREEN)) {
        "inbox" -> Screen.Inbox
        "search" -> Screen.Search
        "archived" -> Screen.Archived
        "spam" -> Screen.Spam
        "block_list" -> Screen.BlockList
        "backup" -> Screen.Backup
        "upcoming" -> Screen.Upcoming
        "parcels" -> Screen.Parcels
        "settings" -> Screen.Settings
        "starred" -> Screen.Starred
        "money" -> Screen.Money
        "hidden" -> Screen.Hidden
        "folders" -> Screen.Folders
        "cleanup" -> Screen.Cleanup
        "conversation" -> state.getString(EXTRA_ADDRESS)?.let {
            Screen.Conversation(state.getLong(EXTRA_THREAD_ID), it, state.getString(KEY_DRAFT).orEmpty())
        }
        "new" -> Screen.NewMessage(state.getString(KEY_DRAFT).orEmpty())
        else -> null
    }

    /** Opens a thread from a notification, or a compose request (`smsto:`) from another app. */
    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_VIEW_THREAD -> {
                val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1)
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                if (threadId >= 0 && address != null) {
                    pendingOpenJob?.cancel()
                    backStack.clear()
                    backStack.addLast(Screen.Inbox)
                    screen.value = Screen.Conversation(threadId, address)
                }
            }
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> {
                val link = intent.dataString?.let(SmsUris::parse) ?: return
                val body = intent.getStringExtra("sms_body")
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: link.body.orEmpty()
                // Several recipients make a group text, sent as MMS.
                if (link.recipients.isNotEmpty()) {
                    openConversation(link.recipients.joinToString(","), body)
                } else {
                    navigate(Screen.NewMessage(body))
                }
            }
        }
    }

    private fun openConversation(address: String, draft: String) {
        pendingOpenJob?.cancel()
        pendingOpenJob = lifecycleScope.launch {
            val threadId = repository.threadIdFor(address)
            backStack.addLast(screen.value)
            goingBack = false
            screen.value = Screen.Conversation(threadId, address, draft)
        }
    }

    /** Notifications (Android 13+) and phone state, which lists SIMs for the dual-SIM picker. */
    private fun askForNotificationPermission() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.READ_PHONE_STATE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) requestRuntimePermissions.launch(wanted.toTypedArray())
    }

    private fun refreshDefaultStatus() {
        isDefault.value = isDefaultSmsApp()
        viewModel.refreshDefaultAppState()
    }

    private fun isDefaultSmsApp(): Boolean = DefaultSmsApp.isDefault(this)

    private fun requestBecomeDefaultSmsApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService<RoleManager>()
            val intent = roleManager?.createRequestRoleIntent(RoleManager.ROLE_SMS)
            if (intent != null) {
                requestDefaultSmsRole.launch(intent)
                return
            }
        }
        val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
            .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
        requestDefaultSmsRole.launch(intent)
    }

    companion object {
        const val ACTION_VIEW_THREAD = "app.sortbox.sms.action.VIEW_THREAD"
        const val EXTRA_THREAD_ID = "thread_id"
        const val EXTRA_ADDRESS = "address"
        private const val KEY_SCREEN = "screen"
        private const val KEY_DRAFT = "draft"
        private const val KEY_BACK_STACK = "back_stack"

        fun viewThreadIntent(context: Context, threadId: Long, address: String): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_VIEW_THREAD)
                .putExtra(EXTRA_THREAD_ID, threadId)
                .putExtra(EXTRA_ADDRESS, address)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
