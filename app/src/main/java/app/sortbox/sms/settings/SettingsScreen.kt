package app.sortbox.sms.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderState
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.sortbox.sms.R
import app.sortbox.sms.ui.chrome.AppAlertDialog
import app.sortbox.sms.ui.chrome.AppScaffold
import app.sortbox.sms.ui.chrome.AppTopAppBar
import app.sortbox.sms.ui.tr
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** The settings groups, each on its own page so no page is long. */
private enum class Page(val title: String, val summary: String) {
    APPEARANCE("Appearance", "Theme, style, header and footer"),
    INBOX("Inbox", "First tab, tab position, swipes"),
    CHATS("Chats", "Bubbles, wallpaper, quick replies, undo send"),
    PRIVACY("Privacy", "App lock, hidden balances"),
    NOTIFICATIONS("Notifications", "Promotions"),
    STORAGE("Storage and backup", "Auto-delete old codes and offers, daily backup"),
}

@Composable
fun SettingsScreen(settings: Settings, onBack: () -> Unit) {
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    BackHandler(enabled = page != null) { page = null }
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = { Text(tr(page?.title ?: "Settings")) },
                navigationIcon = {
                    IconButton(onClick = { if (page != null) page = null else onBack() }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        val current = page
        if (current == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
                Page.entries.forEach { p ->
                    ListItem(
                        headlineContent = { Text(tr(p.title)) },
                        supportingContent = { Text(p.summary) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { page = p }.testTag("settings_${p.name}"),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (current) {
                    Page.APPEARANCE -> AppearancePage(settings)
                    Page.INBOX -> InboxPage(settings)
                    Page.CHATS -> ChatsPage(settings)
                    Page.PRIVACY -> PrivacyPage(settings)
                    Page.NOTIFICATIONS -> NotificationsPage(settings)
                    Page.STORAGE -> StoragePage(settings)
                }
            }
        }
    }
}

@Composable
private fun AppearancePage(settings: Settings) {
    val context = LocalContext.current
    // Per-app language (Android 13+). Older phones follow the phone's language.
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        Section(tr("Language"))
        val localeManager = context.getSystemService(android.app.LocaleManager::class.java)
        var language by remember { mutableStateOf(localeManager.applicationLocales.toLanguageTags().substringBefore('-')) }
        Choices(
            options = listOf("" to androidx.compose.ui.res.stringResource(R.string.lang_system), "en" to "English", "hi" to "हिन्दी"),
            selected = language,
            onSelect = { tag ->
                language = tag
                localeManager.applicationLocales = android.os.LocaleList.forLanguageTags(tag)
            },
            tagPrefix = "lang",
        )
    }

    Section(tr("Theme"))
    val theme by settings.theme.collectAsState()
    Choices(
        options = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"),
        selected = theme,
        onSelect = settings::setTheme,
        tagPrefix = "theme",
    )
    Section(tr("Style"))
    val paletteName by settings.palette.collectAsState()
    app.sortbox.sms.ui.chrome.ThemePicker(paletteName, settings::setPalette)

    Section(tr("Header and footer"))
    Text("See-through, frosted bars. Changes show live.", style = MaterialTheme.typography.bodySmall)
    val tint by settings.barTint.collectAsState()
    val blur by settings.barBlur.collectAsState()
    LabeledSlider("Tint", "$tint%", tint.toFloat(), 0f..100f, { settings.setBarTint(it.toInt()) }, "bar_tint")
    LabeledSlider("Blur", "${blur}dp", blur.toFloat(), 0f..64f, { settings.setBarBlur(it.toInt()) }, "bar_blur")
    TextButton(onClick = { settings.setBarTint(25); settings.setBarBlur(40) }) { Text(tr("Reset")) }
}

@Composable
private fun InboxPage(settings: Settings) {
    val landing by settings.landingTab.collectAsState()
    val bottomTabs by settings.bottomTabs.collectAsState()
    val swipeRight by settings.swipeRight.collectAsState()
    val swipeLeft by settings.swipeLeft.collectAsState()
    Section(tr("Open on"))
    Choices(
        options = listOf("PERSONAL" to "Personal", "TRANSACTIONS" to "Transactions", "PROMOTIONS" to "Promotions", "OTP" to "OTPs"),
        selected = landing,
        onSelect = settings::setLandingTab,
        tagPrefix = "landing",
    )
    SwitchRow(tr("Tabs at the bottom"), "Easier to reach with your thumb.", bottomTabs, settings::setBottomTabs, "bottom_tabs_switch")
    val swipeOptions = listOf("NONE" to "Nothing", "ARCHIVE" to "Archive", "READ" to "Mark read", "PIN" to "Pin", "DELETE" to "Delete")
    Section(tr("Swipe right"))
    Choices(swipeOptions, swipeRight, { settings.setSwipe(true, it) }, "swipe_right")
    Section(tr("Swipe left"))
    Choices(swipeOptions, swipeLeft, { settings.setSwipe(false, it) }, "swipe_left")
}

@Composable
private fun ChatsPage(settings: Settings) {
    val context = LocalContext.current
    Section(tr("Undo send"))
    val undoSeconds by settings.undoSeconds.collectAsState()
    Choices(listOf(0 to "Off", 3 to "3 seconds", 5 to "5 seconds"), undoSeconds, settings::setUndoSeconds, "undo")

    val effects by settings.screenEffects.collectAsState()
    SwitchRow(
        tr("Screen effects"),
        "Confetti, balloons, hearts and fireworks for texts like \"Happy birthday\", and big reactions.",
        effects, settings::setScreenEffects, "screen_effects",
    )

    Section(tr("Your bubble colour"))
    val bubbleColor by settings.bubbleColor.collectAsState()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf("default" to MaterialTheme.colorScheme.primaryContainer) + app.sortbox.sms.ui.conversation.BubbleColors).forEach { (name, color) ->
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(if (name == bubbleColor) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .clickable { settings.setBubbleColor(name) }
                    .testTag("bubble_$name"),
            )
        }
    }

    Section(tr("Chat wallpaper"))
    val wallpaper by settings.wallpaper.collectAsState()
    val pickWallpaper = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            settings.setWallpaper("photo", uri.toString())
        }
    }
    Choices(
        options = app.sortbox.sms.ui.conversation.Wallpapers,
        selected = wallpaper,
        onSelect = { name -> if (name == "photo") pickWallpaper.launch(arrayOf("image/*")) else settings.setWallpaper(name) },
        tagPrefix = "wallpaper",
    )

    Section(tr("Quick replies"))
    val quickReplies by settings.quickReplies.collectAsState()
    quickReplies.forEach { reply ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(reply, modifier = Modifier.weight(1f))
            TextButton(onClick = { settings.setQuickReplies(quickReplies - reply) }) { Text(tr("Remove")) }
        }
    }
    var newReply by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = newReply,
            onValueChange = { newReply = it },
            placeholder = { Text(tr("Add a quick reply")) },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("new_quick_reply"),
        )
        TextButton(
            onClick = { settings.setQuickReplies(quickReplies + newReply); newReply = "" },
            enabled = newReply.isNotBlank(),
            modifier = Modifier.testTag("add_quick_reply"),
        ) { Text(tr("Add")) }
    }
}

@Composable
private fun PrivacyPage(settings: Settings) {
    val context = LocalContext.current
    val deviceSecure = remember { app.sortbox.sms.security.AppLock.isDeviceSecure(context) }
    val maskBalances by settings.maskBalances.collectAsState()
    val appLock by settings.appLock.collectAsState()
    SwitchRow(
        tr("App lock"),
        if (deviceSecure) "Ask for your fingerprint or screen lock when opening Sortbox and hidden chats."
        else "Set a screen lock in Android settings to use this.",
        appLock, settings::setAppLock, "app_lock", enabled = deviceSecure || appLock,
    )
    SwitchRow(tr("Hide balances"), "Account balances in Finance show only after a tap.", maskBalances, settings::setMaskBalances, "mask_balances")
}

@Composable
private fun NotificationsPage(settings: Settings) {
    val promoNotifications by settings.promoNotifications.collectAsState()
    SwitchRow(
        tr("Notify for promotions"),
        "Promotions never make a sound. Turn this off to skip them entirely.",
        promoNotifications, settings::setPromoNotifications, "promo_notify",
    )
    Text("To mute one chat, long-press it in the inbox and pick Mute.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun StoragePage(settings: Settings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val otpDays by settings.otpDays.collectAsState()
    val promoDays by settings.promoDays.collectAsState()
    val backupUri by settings.autoBackupUri.collectAsState()
    val lastBackup by settings.lastBackupAt.collectAsState()
    val backupEncrypted by settings.backupEncrypted.collectAsState()
    var passwordDialog by remember { mutableStateOf(false) }
    if (passwordDialog) {
        val pwState = rememberTextFieldState()
        AppAlertDialog(
            onDismissRequest = { passwordDialog = false },
            title = { Text(tr("Backup password")) },
            text = {
                OutlinedSecureTextField(
                    state = pwState,
                    label = { Text(tr("Password")) },
                    supportingText = { Text(tr("You'll need it to restore. It can't be recovered.")) },
                )
            },
            confirmButton = {
                TextButton(enabled = pwState.text.length >= 4, onClick = { settings.setAutoBackupPassword(pwState.text.toString()); passwordDialog = false }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { passwordDialog = false }) { Text(tr("Cancel")) } },
        )
    }
    val pickBackupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            settings.setAutoBackupUri(uri.toString())
            scope.launch { Maintenance.autoBackup(context) }
        }
    }

    Section(tr("Delete old one-time codes"))
    Choices(listOf(0 to "Never", 1 to "After 1 day", 7 to "After 7 days"), otpDays, settings::setOtpDays, "otp")
    Section(tr("Delete old promotions"))
    Choices(listOf(0 to "Never", 30 to "After 30 days", 90 to "After 90 days"), promoDays, settings::setPromoDays, "promo")
    Text("Checked once a day. Personal messages and transactions are never deleted.", style = MaterialTheme.typography.bodySmall)
    HorizontalDivider()

    Section(tr("Automatic daily backup"))
    if (backupUri == null) {
        Text("Off. Pick a file, for example in Google Drive, and Sortbox will update it every day.")
        OutlinedButton(onClick = { pickBackupFile.launch("sortbox-auto-backup.json") }) { Text(tr("Choose backup file")) }
    } else {
        Text(
            if (lastBackup > 0) "On. Last backup ${DateFormat.getDateTimeInstance().format(Date(lastBackup))}." else "On.",
            modifier = Modifier.testTag("backup_status"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { scope.launch { Maintenance.autoBackup(context) } }) { Text(tr("Back up now")) }
            TextButton(onClick = { settings.setAutoBackupUri(null) }) { Text(tr("Turn off")) }
        }
        if (backupEncrypted) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Encrypted with your password.", modifier = Modifier.weight(1f))
                TextButton(onClick = { settings.setAutoBackupPassword(null) }) { Text(tr("Remove password")) }
            }
        } else {
            TextButton(onClick = { passwordDialog = true }) { Text(tr("Encrypt with a password")) }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(summary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    tag: String,
) {
    Column {
        Row {
            Text(label, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.bodySmall)
        }
        // Controlled slider: the persisted setting is the source of truth, so push it into the state.
        val sliderState = remember(range) { SliderState(value = value, trackRange = range) }
        sliderState.value = value
        Slider(state = sliderState, onValueChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, tagPrefix: String) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label) },
                modifier = Modifier.testTag("${tagPrefix}_${value.toString().ifEmpty { "system" }}"),
            )
        }
    }
}
