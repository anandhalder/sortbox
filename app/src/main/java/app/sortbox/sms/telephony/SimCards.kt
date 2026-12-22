package app.sortbox.sms.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

/** An active SIM the user can send from. */
data class SimCard(val subscriptionId: Int, val label: String, val slot: Int)

object SimCards {
    /** Active SIMs, in slot order. Empty if the phone permission is missing. */
    fun active(context: Context): List<SimCard> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        val manager = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        return try {
            manager.activeSubscriptionInfoList.orEmpty()
                .sortedBy { it.simSlotIndex }
                .map { info ->
                    val name = info.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: info.carrierName?.toString()
                        ?: "SIM ${info.simSlotIndex + 1}"
                    SimCard(info.subscriptionId, "SIM ${info.simSlotIndex + 1} · $name", info.simSlotIndex)
                }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** The SIM Android uses for texts by default, or -1 to let the system decide. */
    fun defaultSubscriptionId(): Int = SubscriptionManager.getDefaultSmsSubscriptionId()
}
