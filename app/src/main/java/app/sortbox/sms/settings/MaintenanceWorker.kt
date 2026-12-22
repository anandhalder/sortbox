package app.sortbox.sms.settings

import android.content.Context
import android.net.Uri
import android.provider.Telephony
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.sortbox.core.Category
import app.sortbox.sms.SortboxApp
import app.sortbox.sms.telephony.DefaultSmsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Once a day: deletes old one-time codes and promotions if the user asked, and backs up. */
class MaintenanceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            Maintenance.cleanUp(applicationContext)
        } catch (e: Exception) {
            Log.w("Maintenance", "Cleanup failed", e)
        }
        val backupEnabled = (applicationContext as SortboxApp).container.settings.autoBackupUri.value != null
        val backedUp = Maintenance.autoBackup(applicationContext)
        return if (backupEnabled && !backedUp) Result.retry() else Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "daily-maintenance",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MaintenanceWorker>(1, TimeUnit.DAYS).build(),
            )
        }
    }
}

object Maintenance {
    private const val DAY = 24L * 60 * 60 * 1000

    /** Deletes received OTPs and promotions past their age limits. Returns how many went. */
    suspend fun cleanUp(context: Context, now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        if (!DefaultSmsApp.isDefault(context)) return@withContext 0
        val container = (context.applicationContext as SortboxApp).container
        val settings = container.settings
        val otpDays = settings.otpDays.value
        val promoDays = settings.promoDays.value
        if (otpDays <= 0 && promoDays <= 0) return@withContext 0
        val limits = listOfNotNull(otpDays.takeIf { it > 0 }, promoDays.takeIf { it > 0 })
        val oldest = now - limits.min() * DAY
        val repository = container.messageRepository()
        var deleted = 0
        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX} AND ${Telephony.Sms.DATE} < ?",
                arrayOf(oldest.toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val age = now - c.getLong(3)
                    val category = repository.categoryOf(c.getString(1).orEmpty(), c.getString(2).orEmpty())
                    val expired = when (category) {
                        Category.OTP -> otpDays > 0 && age > otpDays * DAY
                        Category.PROMOTIONS -> promoDays > 0 && age > promoDays * DAY
                        else -> false
                    }
                    if (expired) {
                        deleted += context.contentResolver.delete(
                            Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, c.getLong(0).toString()), null, null,
                        )
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.w("Maintenance", "Missing SMS permission for cleanup", e)
        }
        deleted
    }

    /**
     * Received texts in [category] older than [olderThanDays] days (0 means any age), and only
     * ones already read when [onlyRead]. Used by the Clean up screen to preview and delete.
     */
    suspend fun findOld(
        context: Context,
        category: Category,
        olderThanDays: Int,
        onlyRead: Boolean,
        now: Long = System.currentTimeMillis(),
    ): List<Long> = withContext(Dispatchers.IO) {
        val repository = (context.applicationContext as SortboxApp).container.messageRepository()
        val ids = ArrayList<Long>()
        val read = if (onlyRead) " AND ${Telephony.Sms.READ} = 1" else ""
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
            "${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX} AND ${Telephony.Sms.DATE} <= ?$read",
            arrayOf((now - olderThanDays * DAY).toString()),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (repository.categoryOf(c.getString(1).orEmpty(), c.getString(2).orEmpty()) == category) ids += c.getLong(0)
            }
        }
        ids
    }

    suspend fun deleteMessages(context: Context, ids: List<Long>): Int = withContext(Dispatchers.IO) {
        if (!DefaultSmsApp.isDefault(context)) return@withContext 0
        ids.sumOf { id ->
            context.contentResolver.delete(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null)
        }
    }

    /** Overwrites the user's chosen backup file. Returns false when it's off or fails. */
    suspend fun autoBackup(context: Context): Boolean {
        val container = (context.applicationContext as SortboxApp).container
        val uri = container.settings.autoBackupUri.value ?: return false
        return try {
            container.backupManager.export(Uri.parse(uri), container.settings.autoBackupPassword()?.toCharArray())
            container.settings.setLastBackupAt(System.currentTimeMillis())
            true
        } catch (e: Exception) {
            Log.w("Maintenance", "Automatic backup failed", e)
            false
        }
    }
}
