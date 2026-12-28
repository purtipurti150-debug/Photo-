package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesStore
import com.example.data.repository.BuilderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val preferencesStore: PreferencesStore = PreferencesStore(application)
    val repository: BuilderRepository = BuilderRepository(
        context = application,
        db = database,
        preferencesStore = preferencesStore
    )
}

class VijenderBuilderApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Reconcile any interrupted builds cleanly after process restart
        appScope.launch {
            container.repository.recoverInterruptedBuildsOnStartup()
        }
    }
}
