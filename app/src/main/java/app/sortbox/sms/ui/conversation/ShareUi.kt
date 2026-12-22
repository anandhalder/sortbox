package app.sortbox.sms.ui.conversation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.util.Locale

/**
 * Picks one phone number from Contacts and returns "Name\nNumber". The system grants access to
 * just the picked entry, so this works even without permission to read the address book.
 */
internal class PickPhoneNumber(private val context: Context) : ActivityResultContract<Unit, String?>() {
    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

    override fun parseResult(resultCode: Int, intent: Intent?): String? {
        val uri = intent?.data?.takeIf { resultCode == Activity.RESULT_OK } ?: return null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                listOf(c.getString(0).orEmpty(), c.getString(1).orEmpty())
                    .filter { it.isNotBlank() }.joinToString("\n").ifEmpty { null }
            }
        }.getOrNull()
    }
}

/**
 * Finds where you are once and adds a map link. The link opens in any phone's maps app or
 * browser; nothing is sent anywhere by Sortbox itself.
 */
@android.annotation.SuppressLint("MissingPermission")
internal fun shareLocation(context: Context, onText: (String) -> Unit) {
    val manager = context.getSystemService(LocationManager::class.java) ?: return
    val provider = when {
        manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
        manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        else -> null
    }
    if (provider == null) {
        Toast.makeText(context, "Turn on Location to share where you are", Toast.LENGTH_SHORT).show()
        return
    }
    Toast.makeText(context, "Finding your location…", Toast.LENGTH_SHORT).show()
    LocationManagerCompat.getCurrentLocation(
        manager,
        provider,
        null as android.os.CancellationSignal?,
        ContextCompat.getMainExecutor(context),
        androidx.core.util.Consumer<Location?> { fix ->
            // No fresh fix (indoors, say): fall back to the last known one.
            val location = fix ?: runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            if (location == null) {
                Toast.makeText(context, "Couldn't find your location. Try again outdoors.", Toast.LENGTH_SHORT).show()
            } else {
                onText("📍 My location: " + mapLink(location.latitude, location.longitude))
            }
        },
    )
}

internal fun mapLink(lat: Double, lng: Double): String =
    "https://maps.google.com/?q=" + String.format(Locale.US, "%.6f,%.6f", lat, lng)
