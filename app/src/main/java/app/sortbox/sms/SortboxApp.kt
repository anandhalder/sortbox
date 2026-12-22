package app.sortbox.sms

import android.app.Application
import app.sortbox.sms.data.AppContainer

class SortboxApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.ensureChannels()
        app.sortbox.sms.insights.InsightWorker.schedule(this)
        app.sortbox.sms.settings.MaintenanceWorker.schedule(this)
    }
}
