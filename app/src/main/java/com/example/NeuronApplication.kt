package com.example

import android.app.Application
import com.example.background.NeuronWorkScheduler
import com.example.core.database.NeuronDatabase
import com.example.core.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NeuronApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        runCatching { NeuronWorkScheduler.schedulePeriodicUpdateCheck(this) }
        appScope.launch {
            NeuronDatabase.ensureDefaultsSeeded(container.database)
        }
    }
}
