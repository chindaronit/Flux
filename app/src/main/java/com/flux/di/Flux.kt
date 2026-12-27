package com.flux.di

import android.app.Application
import com.flux.other.HabitTimerNotifications
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class Flux : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var habitTimer: HabitTimerNotifications

    override fun onCreate() {
        super.onCreate()
        habitTimer.observeNotifications()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}