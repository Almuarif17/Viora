package com.snapvault.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.snapvault.app.data.db.AppDatabase
import com.snapvault.app.data.prefs.SettingsRepository
import com.snapvault.app.download.DownloadService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import com.snapvault.app.extract.EngineGate
import kotlinx.coroutines.SupervisorJob

class AppContainer(app: Application) {
    val database = AppDatabase.get(app)
    val settings = SettingsRepository(app)
    // Complete process-death recovery before accepting newly queued work.
    val recovery = CoroutineScope(SupervisorJob() + Dispatchers.IO).async { database.downloadDao().markInterruptedAsPaused() }
}
class SnapVaultApp : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Unpack/initialize the engine off the main thread while the user opens the app.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { EngineGate.withEngine(applicationContext) { Unit } }
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(DownloadService.CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW))
    }
}
