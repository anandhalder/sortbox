package app.sortbox.sms.security

import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock

/**
 * Tracks whether the app lock should show. The app relocks after it has been in the
 * background for [GRACE_MILLIS], so a quick trip to the photo or file picker doesn't
 * ask again.
 */
object AppLock {
    const val GRACE_MILLIS = 30_000L
    @Volatile private var unlocked = false
    @Volatile private var backgroundSince = 0L

    fun isDeviceSecure(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    @Synchronized
    fun needsUnlock(enabled: Boolean): Boolean {
        if (!enabled) return false
        if (unlocked && backgroundSince > 0 && SystemClock.elapsedRealtime() - backgroundSince > GRACE_MILLIS) {
            unlocked = false
        }
        backgroundSince = 0
        return !unlocked
    }

    @Synchronized
    fun onUnlocked() {
        unlocked = true
        backgroundSince = 0
    }

    @Synchronized
    fun onBackground() {
        backgroundSince = SystemClock.elapsedRealtime()
        unlockedTabs.clear()
    }

    /** Locked tabs opened since the app last went to the background. */
    private val unlockedTabs = HashSet<String>()

    @Synchronized
    fun isTabUnlocked(tab: String): Boolean = tab in unlockedTabs

    @Synchronized
    fun unlockTab(tab: String) { unlockedTabs += tab }

    /** Forces the next check to lock, e.g. right after the lock is switched on. */
    @Synchronized
    fun lockNow() {
        unlocked = false
        backgroundSince = 0
        unlockedTabs.clear()
    }
}
