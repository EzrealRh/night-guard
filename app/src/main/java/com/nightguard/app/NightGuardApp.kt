package com.nightguard.app

import android.app.Application
import android.content.Context
import com.nightguard.app.service.GuardController
import com.nightguard.app.service.NotificationHelper

class NightGuardApp : Application() {
    lateinit var guardController: GuardController
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        guardController = GuardController(this)
        // Do NOT call startForegroundService() from Application.onCreate() on Android 14/15;
        // GuardReceiver uses goAsync() directly and MainActivity starts the monitor service safely.
    }

    companion object {
        fun controller(context: Context): GuardController =
            (context.applicationContext as NightGuardApp).guardController
    }
}
