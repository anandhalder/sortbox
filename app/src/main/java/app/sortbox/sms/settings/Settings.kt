package app.sortbox.sms.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The user's app settings, kept in SharedPreferences and exposed as flows for the UI. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM),
    )
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    /** Colour style of the whole app; see `ui.chrome.AppPalette`. */
    private val _palette = MutableStateFlow(prefs.getString(KEY_PALETTE, "FROST") ?: "FROST")
    val palette: StateFlow<String> = _palette.asStateFlow()
    fun setPalette(name: String) { prefs.edit().putString(KEY_PALETTE, name).apply(); _palette.value = name }

    /** Delete one-time codes older than this many days; 0 keeps them. */
    private val _otpDays = MutableStateFlow(prefs.getInt(KEY_OTP_DAYS, 0))
    val otpDays: StateFlow<Int> = _otpDays.asStateFlow()

    /** Delete promotions older than this many days; 0 keeps them. */
    private val _promoDays = MutableStateFlow(prefs.getInt(KEY_PROMO_DAYS, 0))
    val promoDays: StateFlow<Int> = _promoDays.asStateFlow()

    /** The file the daily backup overwrites, or null when automatic backup is off. */
    private val _autoBackupUri = MutableStateFlow(prefs.getString(KEY_BACKUP_URI, null))
    val autoBackupUri: StateFlow<String?> = _autoBackupUri.asStateFlow()

    private val _lastBackupAt = MutableStateFlow(prefs.getLong(KEY_LAST_BACKUP, 0L))
    val lastBackupAt: StateFlow<Long> = _lastBackupAt.asStateFlow()

    /** Ask for the fingerprint or screen lock when opening the app. */
    private val _appLock = MutableStateFlow(prefs.getBoolean(KEY_APP_LOCK, false))
    val appLock: StateFlow<Boolean> = _appLock.asStateFlow()

    fun setAppLock(on: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK, on).apply()
        _appLock.value = on
        if (on) app.sortbox.sms.security.AppLock.lockNow()
    }

    /** Password for automatic backups, sealed with a Keystore key. Null means unencrypted. */
    fun autoBackupPassword(): String? = prefs.getString(KEY_BACKUP_PASSWORD, null)?.let(app.sortbox.sms.security.Secrets::open)

    private val _backupEncrypted = MutableStateFlow(prefs.getString(KEY_BACKUP_PASSWORD, null) != null)
    val backupEncrypted: StateFlow<Boolean> = _backupEncrypted.asStateFlow()

    fun setAutoBackupPassword(password: String?) {
        val sealed = password?.takeIf { it.isNotEmpty() }?.let(app.sortbox.sms.security.Secrets::seal)
        prefs.edit().putString(KEY_BACKUP_PASSWORD, sealed).apply()
        _backupEncrypted.value = sealed != null
    }

    /** Canned replies offered from the composer. */
    private val _quickReplies = MutableStateFlow(
        prefs.getString(KEY_QUICK_REPLIES, null)?.split('\n')?.filter { it.isNotBlank() } ?: DEFAULT_QUICK_REPLIES,
    )
    val quickReplies: StateFlow<List<String>> = _quickReplies.asStateFlow()

    fun setQuickReplies(replies: List<String>) {
        val clean = replies.map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.distinct()
        prefs.edit().putString(KEY_QUICK_REPLIES, clean.joinToString("\n")).apply()
        _quickReplies.value = clean
    }

    fun addQuickReply(reply: String) = setQuickReplies(_quickReplies.value + reply)

    /** How often each saved reply was used, so the most used come first. */
    private val _quickReplyUses = MutableStateFlow(
        prefs.all.mapNotNull { (key, value) ->
            if (key.startsWith(PREFIX_QR_USE) && value is Int) key.removePrefix(PREFIX_QR_USE) to value else null
        }.toMap(),
    )
    val quickReplyUses: StateFlow<Map<String, Int>> = _quickReplyUses.asStateFlow()

    fun recordQuickReplyUse(reply: String) {
        if (reply !in _quickReplies.value) return
        val count = (_quickReplyUses.value[reply] ?: 0) + 1
        prefs.edit().putInt(PREFIX_QR_USE + reply, count).apply()
        _quickReplyUses.value = _quickReplyUses.value + (reply to count)
    }

    /** Saved replies, most used first; ties keep the user's own order. */
    fun quickRepliesByUse(): List<String> =
        _quickReplies.value.sortedByDescending { _quickReplyUses.value[it] ?: 0 }

    /** Threads the user marked safe after a spam warning, so the warning stays hidden. */
    fun isMarkedSafe(threadId: Long): Boolean = threadId.toString() in prefs.getStringSet(KEY_SAFE_THREADS, emptySet()).orEmpty()

    fun markSafe(threadId: Long) {
        val set = prefs.getStringSet(KEY_SAFE_THREADS, emptySet()).orEmpty() + threadId.toString()
        prefs.edit().putStringSet(KEY_SAFE_THREADS, set).apply()
    }

    /** Colour of your own chat bubbles: "default" follows the theme. */
    private val _bubbleColor = MutableStateFlow(prefs.getString(KEY_BUBBLE, "default") ?: "default")
    val bubbleColor: StateFlow<String> = _bubbleColor.asStateFlow()
    fun setBubbleColor(name: String) { prefs.edit().putString(KEY_BUBBLE, name).apply(); _bubbleColor.value = name }

    /** Chat background: "none", a built-in pattern, or "photo" with [wallpaperUri]. */
    private val _wallpaper = MutableStateFlow(prefs.getString(KEY_WALLPAPER, "none") ?: "none")
    val wallpaper: StateFlow<String> = _wallpaper.asStateFlow()
    private val _wallpaperUri = MutableStateFlow(prefs.getString(KEY_WALLPAPER_URI, null))
    val wallpaperUri: StateFlow<String?> = _wallpaperUri.asStateFlow()
    fun setWallpaper(name: String, uri: String? = null) {
        prefs.edit().putString(KEY_WALLPAPER, name).putString(KEY_WALLPAPER_URI, uri).apply()
        _wallpaper.value = name
        _wallpaperUri.value = uri
    }

    /** Show notifications for promotions at all. They are always silent; off means none. */
    private val _promoNotifications = MutableStateFlow(prefs.getBoolean(KEY_PROMO_NOTIFY, true))
    val promoNotifications: StateFlow<Boolean> = _promoNotifications.asStateFlow()
    fun setPromoNotifications(on: Boolean) { prefs.edit().putBoolean(KEY_PROMO_NOTIFY, on).apply(); _promoNotifications.value = on }

    /** Tabs that need the fingerprint or screen lock: category names, or "folder:<id>". */
    private val _lockedTabs = MutableStateFlow(prefs.getStringSet(KEY_LOCKED_TABS, emptySet()).orEmpty().toSet())
    val lockedTabs: StateFlow<Set<String>> = _lockedTabs.asStateFlow()
    fun setTabLocked(tab: String, locked: Boolean) {
        val next = if (locked) _lockedTabs.value + tab else _lockedTabs.value - tab
        prefs.edit().putStringSet(KEY_LOCKED_TABS, next).apply()
        _lockedTabs.value = next
    }

    /** The tab the inbox opens on. */
    private val _landingTab = MutableStateFlow(prefs.getString(KEY_LANDING, "PERSONAL") ?: "PERSONAL")
    val landingTab: StateFlow<String> = _landingTab.asStateFlow()
    fun setLandingTab(tab: String) { prefs.edit().putString(KEY_LANDING, tab).apply(); _landingTab.value = tab }

    /** Tabs as a bottom bar, in thumb reach, instead of along the top. */
    private val _bottomTabs = MutableStateFlow(prefs.getBoolean(KEY_BOTTOM_TABS, true))
    val bottomTabs: StateFlow<Boolean> = _bottomTabs.asStateFlow()
    fun setBottomTabs(on: Boolean) { prefs.edit().putBoolean(KEY_BOTTOM_TABS, on).apply(); _bottomTabs.value = on }

    /**
     * Your reactions, by message id. They stay on this phone: SMS has no real reactions, and
     * sending "Reacted ❤️ to …" texts cluttered both inboxes.
     */
    private val _localReactions = MutableStateFlow(
        prefs.all.mapNotNull { (key, value) ->
            val id = key.removePrefix(PREFIX_REACTION).takeIf { key.startsWith(PREFIX_REACTION) }?.toLongOrNull()
            if (id != null && value is String) id to value else null
        }.toMap(),
    )
    val localReactions: StateFlow<Map<Long, String>> = _localReactions.asStateFlow()

    /** Sets your reaction on a message; the same emoji again takes it off. */
    fun toggleReaction(messageId: Long, emoji: String) {
        val current = _localReactions.value[messageId]
        if (current == emoji) {
            prefs.edit().remove(PREFIX_REACTION + messageId).apply()
            _localReactions.value = _localReactions.value - messageId
        } else {
            prefs.edit().putString(PREFIX_REACTION + messageId, emoji).apply()
            _localReactions.value = _localReactions.value + (messageId to emoji)
        }
    }

    /** Full-screen effects (confetti, balloons, hearts, fireworks, big reactions) in chats. */
    private val _screenEffects = MutableStateFlow(prefs.getBoolean(KEY_SCREEN_EFFECTS, true))
    val screenEffects: StateFlow<Boolean> = _screenEffects.asStateFlow()
    fun setScreenEffects(on: Boolean) { prefs.edit().putBoolean(KEY_SCREEN_EFFECTS, on).apply(); _screenEffects.value = on }

    /** The newest received message in a chat that has had its effect checked, so each plays once. */
    fun effectSeen(threadId: Long): Long = prefs.getLong(PREFIX_FX_SEEN + threadId, -1L)
    fun setEffectSeen(threadId: Long, messageId: Long) { prefs.edit().putLong(PREFIX_FX_SEEN + threadId, messageId).apply() }

    /** Header and footer glass: colour tint in percent (0 clear, 100 solid) and blur radius in dp. */
    private val _barTint = MutableStateFlow(prefs.getInt(KEY_BAR_TINT, 25))
    val barTint: StateFlow<Int> = _barTint.asStateFlow()
    fun setBarTint(percent: Int) { prefs.edit().putInt(KEY_BAR_TINT, percent).apply(); _barTint.value = percent }
    private val _barBlur = MutableStateFlow(prefs.getInt(KEY_BAR_BLUR, 40))
    val barBlur: StateFlow<Int> = _barBlur.asStateFlow()
    fun setBarBlur(dp: Int) { prefs.edit().putInt(KEY_BAR_BLUR, dp).apply(); _barBlur.value = dp }

    /** What swiping a chat right or left does: NONE, ARCHIVE, READ, PIN or DELETE. */
    private val _swipeRight = MutableStateFlow(prefs.getString(KEY_SWIPE_RIGHT, "ARCHIVE") ?: "ARCHIVE")
    val swipeRight: StateFlow<String> = _swipeRight.asStateFlow()
    private val _swipeLeft = MutableStateFlow(prefs.getString(KEY_SWIPE_LEFT, "READ") ?: "READ")
    val swipeLeft: StateFlow<String> = _swipeLeft.asStateFlow()
    fun setSwipe(right: Boolean, action: String) {
        prefs.edit().putString(if (right) KEY_SWIPE_RIGHT else KEY_SWIPE_LEFT, action).apply()
        if (right) _swipeRight.value = action else _swipeLeft.value = action
    }

    /** Seconds a sent text waits, with an Undo button, before it goes out. 0 sends at once. */
    private val _undoSeconds = MutableStateFlow(prefs.getInt(KEY_UNDO, 0))
    val undoSeconds: StateFlow<Int> = _undoSeconds.asStateFlow()
    fun setUndoSeconds(seconds: Int) { prefs.edit().putInt(KEY_UNDO, seconds).apply(); _undoSeconds.value = seconds }

    /** Hide account balances on the Money screen until tapped. */
    private val _maskBalances = MutableStateFlow(prefs.getBoolean(KEY_MASK, true))
    val maskBalances: StateFlow<Boolean> = _maskBalances.asStateFlow()
    fun setMaskBalances(on: Boolean) { prefs.edit().putBoolean(KEY_MASK, on).apply(); _maskBalances.value = on }

    fun setTheme(mode: ThemeMode) { prefs.edit().putString(KEY_THEME, mode.name).apply(); _theme.value = mode }
    fun setOtpDays(days: Int) { prefs.edit().putInt(KEY_OTP_DAYS, days).apply(); _otpDays.value = days }
    fun setPromoDays(days: Int) { prefs.edit().putInt(KEY_PROMO_DAYS, days).apply(); _promoDays.value = days }
    fun setAutoBackupUri(uri: String?) { prefs.edit().putString(KEY_BACKUP_URI, uri).apply(); _autoBackupUri.value = uri }
    fun setLastBackupAt(millis: Long) { prefs.edit().putLong(KEY_LAST_BACKUP, millis).apply(); _lastBackupAt.value = millis }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_PALETTE = "palette"
        const val KEY_OTP_DAYS = "otp_days"
        const val KEY_PROMO_DAYS = "promo_days"
        const val KEY_BACKUP_URI = "backup_uri"
        const val KEY_LAST_BACKUP = "last_backup"
        const val KEY_APP_LOCK = "app_lock"
        const val KEY_BACKUP_PASSWORD = "backup_password"
        const val KEY_PROMO_NOTIFY = "promo_notify"
        const val KEY_LOCKED_TABS = "locked_tabs"
        const val KEY_LANDING = "landing_tab"
        const val KEY_BOTTOM_TABS = "bottom_tabs"
        const val KEY_BAR_TINT = "bar_tint"
        const val KEY_BAR_BLUR = "bar_blur"
        const val KEY_SWIPE_RIGHT = "swipe_right"
        const val KEY_SWIPE_LEFT = "swipe_left"
        const val KEY_UNDO = "undo_seconds"
        const val KEY_MASK = "mask_balances"
        const val KEY_BUBBLE = "bubble_color"
        const val KEY_WALLPAPER = "wallpaper"
        const val KEY_WALLPAPER_URI = "wallpaper_uri"
        const val KEY_QUICK_REPLIES = "quick_replies"
        const val PREFIX_QR_USE = "qr_use:"
        const val KEY_SCREEN_EFFECTS = "screen_effects"
        const val PREFIX_REACTION = "react:"
        const val PREFIX_FX_SEEN = "fx_seen:"
        const val KEY_SAFE_THREADS = "safe_threads"
        val DEFAULT_QUICK_REPLIES = listOf("On my way", "Can't talk now, will call you later", "In a meeting", "Okay 👍", "Thank you!")
    }
}
