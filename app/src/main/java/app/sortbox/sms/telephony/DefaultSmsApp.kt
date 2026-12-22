package app.sortbox.sms.telephony

import android.app.role.RoleManager
import android.content.Context
import android.os.Build
import android.provider.Telephony

object DefaultSmsApp {
    /**
     * Whether this app is the default SMS app. On Android 10 and later this asks the role
     * service directly: `Telephony.Sms.getDefaultSmsPackage` can return a stale answer for the
     * rest of the process's life when the role changes while the app is running.
     */
    fun isDefault(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true
        } else {
            Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        }
}
