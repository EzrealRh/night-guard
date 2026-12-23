package com.nightguard.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nightguard.app.NightGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class GuardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        // Execute alarm / boot / refresh work via goAsync() instead of calling startForegroundService()
        // from the background, eliminating Android 15 ForegroundServiceDidNotStartInTimeException crashes.
        val appCtx = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(8_500L) {
                    val ctrl = NightGuardApp.controller(appCtx)
                    NightGuardService.handleGuardAction(appCtx, ctrl, action)
                }
            } catch (_: Throwable) {
                // Never crash the receiver process on transient background errors
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
