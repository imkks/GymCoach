package com.evertrail.gymcoach

import android.app.Application
import com.evertrail.gymcoach.core.di.AppContainer
import com.evertrail.gymcoach.tracker.RestTimerService

class GymCoachApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        RestTimerService.ensureChannels(this)
    }
}
