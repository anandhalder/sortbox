package app.sortbox.sms.telephony

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.FileProvider
import app.sortbox.core.mms.MmsMessage
import app.sortbox.core.mms.MmsPart
import app.sortbox.core.mms.MmsPdu
import app.sortbox.core.mms.MmsType
import app.sortbox.sms.SortboxApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Downloads and sends MMS through the platform's MMS service. The PDUs travel through files
 * in our cache that we share with the phone process via [FileProvider].
 */
object MmsTransport {
    private const val TAG = "MmsTransport"
    private const val AUTHORITY = "app.sortbox.sms.mms"
    private const val MAX_IMAGE_BYTES = 280_000
    private val nextRequestCode = AtomicInteger(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Starts fetching a message the carrier told us about in a WAP push. */
    fun download(context: Context, notification: MmsMessage, subscriptionId: Int?) {
        val location = notification.contentLocation ?: return
        val file = pduFile(context, "in")
        val uri = shareFile(context, file, write = true)
        val result = Intent(context, MmsResultReceiver::class.java)
            .setAction(MmsResultReceiver.ACTION_DOWNLOADED)
            .putExtra(MmsResultReceiver.EXTRA_FILE, file.absolutePath)
            .putExtra(MmsResultReceiver.EXTRA_TRANSACTION, notification.transactionId)
            .putExtra(MmsResultReceiver.EXTRA_SUB, subscriptionId ?: -1)
        try {
            smsManager(context, subscriptionId).downloadMultimediaMessage(
                context, location, uri, null, broadcast(context, result),
            )
        } catch (e: Exception) {
            Log.w(TAG, "MMS download failed to start", e)
            revokeFile(context, file)
            file.delete()
        }
    }

    /** Called when the download finishes: stores the message, acknowledges it and notifies. */
    internal suspend fun onDownloaded(context: Context, file: File, transactionId: String?, subscriptionId: Int?) {
        val bytes = file.takeIf { it.exists() }?.readBytes() ?: return
        file.delete()
        val message = try { MmsPdu.parse(bytes) } catch (e: Exception) { Log.w(TAG, "Bad MMS PDU", e); return }
        if (message.type != MmsType.RETRIEVE_CONF) return
        val threadId = MmsStore(context).insertIncoming(message, ownNumbers(context), subscriptionId) ?: return
        transactionId?.let { acknowledge(context, it, subscriptionId) }
        (context.applicationContext as SortboxApp).container.messageRepository().notifyIncomingMms(threadId)
    }

    /** Sends [text] and any [images] to one or more recipients as one MMS. */
    fun send(
        context: Context,
        threadId: Long,
        recipients: List<String>,
        text: String,
        images: List<Uri>,
        subscriptionId: Int?,
    ) {
        val parts = buildList {
            if (text.isNotBlank()) add(MmsPart("text/plain", text.toByteArray(), "text.txt", 106))
            images.forEachIndexed { i, image ->
                compressImage(context, image)?.let { add(MmsPart("image/jpeg", it, "image$i.jpg")) }
            }
        }
        if (parts.isEmpty()) return
        val store = MmsStore(context)
        val messageUri = store.insertOutgoing(threadId, recipients, parts, subscriptionId) ?: return
        try {
            val pdu = MmsPdu.encodeSendReq(UUID.randomUUID().toString().take(12), recipients, parts)
            val file = pduFile(context, "out").apply { writeBytes(pdu) }
            val result = Intent(context, MmsResultReceiver::class.java)
                .setAction(MmsResultReceiver.ACTION_SENT)
                .setData(messageUri)
                .putExtra(MmsResultReceiver.EXTRA_FILE, file.absolutePath)
            smsManager(context, subscriptionId).sendMultimediaMessage(
                context, shareFile(context, file, write = false), null, null, broadcast(context, result),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Sending MMS failed", e)
            store.moveToBox(messageUri, Telephony.Mms.MESSAGE_BOX_FAILED)
        }
    }

    private fun acknowledge(context: Context, transactionId: String, subscriptionId: Int?) {
        try {
            val file = pduFile(context, "ack").apply { writeBytes(MmsPdu.encodeNotifyResp(transactionId)) }
            val result = Intent(context, MmsResultReceiver::class.java)
                .setAction(MmsResultReceiver.ACTION_ACK_SENT)
                .putExtra(MmsResultReceiver.EXTRA_FILE, file.absolutePath)
            smsManager(context, subscriptionId).sendMultimediaMessage(
                context, shareFile(context, file, write = false), null, null, broadcast(context, result),
            )
        } catch (e: Exception) {
            Log.w(TAG, "MMS acknowledgement failed", e)
        }
    }

    /** Scales a picture down until it fits what carriers accept (about 300 KB). */
    private fun compressImage(context: Context, uri: Uri): ByteArray? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        bitmap?.let { fitJpeg(it) }
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read image $uri", e)
        null
    }

    private fun fitJpeg(source: Bitmap): ByteArray {
        var bitmap = source
        var quality = 85
        try {
            while (true) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= MAX_IMAGE_BYTES || (quality <= 40 && bitmap.width < 400)) return out.toByteArray()
                if (quality > 50) {
                    quality -= 15
                } else {
                    val next = Bitmap.createScaledBitmap(bitmap, bitmap.width * 3 / 4, bitmap.height * 3 / 4, true)
                    if (next !== bitmap) bitmap.recycle()
                    bitmap = next
                }
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun ownNumbers(context: Context): Set<String> = try {
        val subs = context.getSystemService(SubscriptionManager::class.java)
        @Suppress("MissingPermission")
        val infos = subs?.activeSubscriptionInfoList.orEmpty()
        infos.mapNotNull { info ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                @Suppress("MissingPermission")
                subs?.getPhoneNumber(info.subscriptionId)
            } else {
                @Suppress("DEPRECATION")
                info.number
            }
        }.filter { it.isNotBlank() }.toSet()
    } catch (_: SecurityException) {
        emptySet()
    }

    private fun pduFile(context: Context, prefix: String): File {
        val dir = File(context.cacheDir, "mms").apply { mkdirs() }
        return File(dir, "$prefix-${System.nanoTime()}.pdu")
    }

    private fun shareFile(context: Context, file: File, write: Boolean): Uri {
        if (!file.exists()) file.createNewFile()
        val uri = FileProvider.getUriForFile(context, AUTHORITY, file)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or (if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        // The MMS service runs in the phone process; let it read or write the PDU file.
        for (pkg in listOf("com.android.phone", "com.android.mms.service")) {
            try { context.grantUriPermission(pkg, uri, flags) } catch (_: Exception) {}
        }
        return uri
    }

    internal fun revokeFile(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, AUTHORITY, file)
            context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: Exception) {
        }
    }

    private fun broadcast(context: Context, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            nextRequestCode.getAndIncrement() and 0x7FFFFFFF,
            intent,
            // The MMS service adds result extras, so the intent has to be mutable.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    private fun smsManager(context: Context, subscriptionId: Int?): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subscriptionId != null && subscriptionId >= 0) base.createForSubscriptionId(subscriptionId) else base
        } else if (subscriptionId != null && subscriptionId >= 0) {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }

    internal fun launch(block: suspend () -> Unit) = scope.launch { block() }
}

/** Results from the MMS service: a finished download, or a sent message. */
class MmsResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val file = intent.getStringExtra(EXTRA_FILE)?.let(::File)
        val ok = resultCode == Activity.RESULT_OK
        val appContext = context.applicationContext
        val pending = goAsync()
        MmsTransport.launch {
            try {
                when (intent.action) {
                    ACTION_DOWNLOADED -> {
                        if (file != null) MmsTransport.revokeFile(appContext, file)
                        if (ok && file != null) {
                            MmsTransport.onDownloaded(
                                appContext, file,
                                intent.getStringExtra(EXTRA_TRANSACTION),
                                intent.getIntExtra(EXTRA_SUB, -1).takeIf { it >= 0 },
                            )
                        } else {
                            Log.w("MmsResultReceiver", "MMS download failed: $resultCode")
                            file?.delete()
                        }
                    }
                    ACTION_SENT -> {
                        if (file != null) {
                            MmsTransport.revokeFile(appContext, file)
                            file.delete()
                        }
                        intent.data?.let {
                            MmsStore(appContext).moveToBox(
                                it,
                                if (ok) Telephony.Mms.MESSAGE_BOX_SENT else Telephony.Mms.MESSAGE_BOX_FAILED,
                            )
                        }
                    }
                    ACTION_ACK_SENT -> if (file != null) {
                        MmsTransport.revokeFile(appContext, file)
                        file.delete()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DOWNLOADED = "app.sortbox.sms.action.MMS_DOWNLOADED"
        const val ACTION_SENT = "app.sortbox.sms.action.MMS_SENT"
        const val ACTION_ACK_SENT = "app.sortbox.sms.action.MMS_ACK_SENT"
        const val EXTRA_FILE = "file"
        const val EXTRA_TRANSACTION = "transaction"
        const val EXTRA_SUB = "subscription"
    }
}
