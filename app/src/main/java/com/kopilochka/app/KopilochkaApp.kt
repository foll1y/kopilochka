package com.kopilochka.app

import android.app.Application
import android.content.Intent
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.worker.RatesSyncWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class KopilochkaApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var databaseSeeder: DatabaseSeeder
    @Inject lateinit var prefsRepo: UserPreferencesRepository
    @Inject lateinit var repository: KopilochkaRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            databaseSeeder.ensureSeeded()
            runCatching {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val installed = packageManager.queryIntentActivities(intent, 0)
                    .mapNotNull { it.activityInfo?.packageName }
                    .toSet()
                repository.autoBindInstalledPackages(installed)
            }
            val interval = prefsRepo.current().autoSyncIntervalMinutes
            RatesSyncWorker.schedule(this@KopilochkaApp, interval, replaceExisting = false)
        }
    }
}
