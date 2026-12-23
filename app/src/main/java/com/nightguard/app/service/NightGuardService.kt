package com.nightguard.app.service

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.nightguard.app.NightGuardApp
import com.nightguard.app.data.TimeRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NightGuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        promoteToForeground(
            title = "夜禁守护中",
            content = "屏幕时间与熬夜监测中",
            isLocked = false
        )
        startMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        // CRITICAL on Android 14/15: always fulfill startForegroundService() in onStartCommand() too,
        // otherwise repeated calls on an already-created Service trigger ForegroundServiceDidNotStartInTimeException.
        val snap = runCatching { NightGuardApp.controller(this).state.value }.getOrNull()
        val active = snap?.activeLock
        val promoted = promoteToForeground(
            title = if (active != null) (if (active.isSleep) "睡眠锁进行中" else "专注锁进行中") else "夜禁守护中",
            content = if (active != null) {
                "预计 ${TimeRules.formatEpochHm(active.endsAtMs)} 解锁 · 点击打开极简桌面"
            } else {
                "屏幕时间与熬夜监测中"
            },
            isLocked = active != null
        )
        if (!promoted) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val action = intent?.action
        scope.launch {
            val ctrl = NightGuardApp.controller(this@NightGuardService)
            handleGuardAction(this@NightGuardService, ctrl, action)
            updateForegroundNotification()
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground(title: String, content: String, isLocked: Boolean): Boolean {
        return runCatching {
            val notif = NotificationHelper.buildServiceNotification(this, title, content, isLocked)
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NotificationHelper.NOTIF_ID_SERVICE, notif, fgsType)
            true
        }.getOrDefault(false)
    }

    private fun startMonitorLoop() {
        loopJob?.cancel()
        loopJob = scope.launch {
            val ctrl = NightGuardApp.controller(this@NightGuardService)
            var ticks = 0
            while (isActive) {
                runCatching {
                    val syncUsage = ticks % 5 == 0
                    ctrl.initializeAndRefresh(includeApps = false, syncUsage = syncUsage)
                    updateForegroundNotification()
                }
                ticks++
                delay(60_000L)
            }
        }
    }

    private fun updateForegroundNotification() {
        val snap = NightGuardApp.controller(this).state.value
        val active = snap.activeLock
        val title: String
        val content: String
        if (active != null) {
            title = if (active.isSleep) "睡眠锁进行中" else "专注锁进行中"
            content = "预计 ${TimeRules.formatEpochHm(active.endsAtMs)} 解锁 · 点击打开极简桌面"
        } else if (snap.health.moduleInstalled && !snap.health.moduleEnabled) {
            title = "夜禁 · 模块已关闭"
            content = "强制锁已暂停 · 熬夜与时长仍在记录"
        } else {
            val todayMs = snap.todayStat?.totalScreenMs ?: 0L
            title = "夜禁守护中"
            content = "今日亮屏 ${TimeRules.formatDurationCompact(todayMs)} · 本月熬夜 ${snap.summary.monthStayUpDays} 天"
        }
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(
            NotificationHelper.NOTIF_ID_SERVICE,
            NotificationHelper.buildServiceNotification(this, title, content, active != null)
        )
    }

    override fun onDestroy() {
        isRunning = false
        loopJob?.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile
        var isRunning: Boolean = false

        suspend fun handleGuardAction(
            context: android.content.Context,
            ctrl: GuardController,
            action: String?
        ) {
            when (action) {
                AlarmScheduler.ACTION_PRE_LOCK_WARN -> {
                    val cfg = ctrl.prefs.loadConfig()
                    if (cfg.sleepEnabled && cfg.preLockWarnEnabled) {
                        val modDisabled = ctrl.state.value.health.let { it.moduleInstalled && !it.moduleEnabled }
                        if (!modDisabled) {
                            NotificationHelper.postAlert(
                                context,
                                NotificationHelper.NOTIF_ID_PRE_WARN,
                                "夜禁 · 锁前预警",
                                "还有 ${cfg.preLockWarnMinutes} 分钟进入睡眠锁（${TimeRules.formatClockHm(cfg.sleepStartMin)}–${TimeRules.formatClockHm(cfg.sleepEndMin)}），请提前收尾。"
                            )
                        }
                    }
                }

                AlarmScheduler.ACTION_STAY_UP_ALERT -> {
                    ctrl.checkAndPostStayUpAlert()
                }
            }
            ctrl.initializeAndRefresh(includeApps = false, syncUsage = true)
        }
    }
}
