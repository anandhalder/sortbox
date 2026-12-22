package app.sortbox.sms.insights

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.sortbox.sms.SortboxApp
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Twice a day, reminds the user of bills due within two days and trips within a day. */
class InsightWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as SortboxApp).container
        val notifier = container.notifier
        val due = try {
            container.insights.takeDueReminders()
        } catch (e: SecurityException) {
            android.util.Log.w("InsightWorker", "Missing permission for insight reminders", e)
            return Result.success()
        }
        for (item in due) {
            when (item) {
                is Upcoming.BillDue -> {
                    val days = InsightsRepository.daysUntil(item.bill.dueDate)
                    val whenText = when (days) {
                        0L -> "today"
                        1L -> "tomorrow"
                        else -> "on ${item.bill.dueDate.format(DAY)}"
                    }
                    notifier.notifyReminder(
                        item.key, item.message.threadId, item.message.address,
                        "${item.bill.biller} bill due $whenText",
                        "${formatRupees(item.bill.amount)} due $whenText.",
                    )
                }
                is Upcoming.Delivery -> Unit
                is Upcoming.RenewalDue -> {
                    val r = item.renewal
                    val days = InsightsRepository.daysUntil(r.date)
                    val whenText = when (days) {
                        0L -> "today"
                        1L -> "tomorrow"
                        else -> "on ${r.date.format(DAY)}"
                    }
                    notifier.notifyReminder(
                        item.key, item.message.threadId, item.message.address,
                        "${r.payee} renews $whenText",
                        "${formatRupees(r.amount)} will be taken automatically. Cancel it in your UPI or bank app if you don't need it.",
                    )
                }
                is Upcoming.EventAhead -> {
                    val e = item.event
                    val time = e.time?.let { " at ${it.format(TIME)}" }.orEmpty()
                    notifier.notifyReminder(
                        item.key, item.message.threadId, item.message.address,
                        "${e.title} ${e.date.format(DAY)}$time",
                        listOfNotNull(e.venue, e.bookingId?.let { "Booking $it" }).joinToString(" · "),
                    )
                }
                is Upcoming.TripAhead -> {
                    val trip = item.trip
                    val route = listOfNotNull(trip.from, trip.to).joinToString(" to ")
                    val time = trip.departureTime?.let { " at ${it.format(TIME)}" }.orEmpty()
                    notifier.notifyReminder(
                        item.key, item.message.threadId, item.message.address,
                        "${trip.number} ${trip.departureDate.format(DAY)}$time",
                        listOf(route, trip.pnr?.let { "PNR $it" }).filter { !it.isNullOrBlank() }.joinToString(" · "),
                    )
                }
            }
        }
        return Result.success()
    }

    companion object {
        private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")
        private val TIME = DateTimeFormatter.ofPattern("h:mm a")

        /** Schedules the twice-daily check and runs one now, e.g. after a new text arrives. */
        fun schedule(context: Context) {
            val work = WorkManager.getInstance(context)
            work.enqueueUniquePeriodicWork(
                "insight-reminders",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<InsightWorker>(12, TimeUnit.HOURS).build(),
            )
            runNow(context)
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "insight-reminders-now",
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<InsightWorker>().build(),
            )
        }
    }
}

fun formatRupees(amount: Double): String {
    val whole = amount % 1.0 == 0.0
    val format = java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("en-IN")).apply {
        minimumFractionDigits = if (whole) 0 else 2
        maximumFractionDigits = 2
    }
    return "₹" + format.format(amount)
}
