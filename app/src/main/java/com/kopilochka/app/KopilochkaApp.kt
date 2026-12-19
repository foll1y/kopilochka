package com.kopilochka.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.preferences.UserPreferencesRepository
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            databaseSeeder.ensureSeeded()
            val interval = prefsRepo.current().autoSyncIntervalMinutes
            RatesSyncWorker.schedule(this@KopilochkaApp, interval)
        }
    }
}
