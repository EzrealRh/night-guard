package com.nightguard.app.service

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.nightguard.app.MainActivity
import com.nightguard.app.data.ActiveLockState
import com.nightguard.app.data.DailyStatRecord
import com.nightguard.app.data.DisciplineLog
import com.nightguard.app.data.GuardConfig
import com.nightguard.app.data.GuardPrefs
import com.nightguard.app.data.HealthStatus
import com.nightguard.app.data.InstalledAppInfo
import com.nightguard.app.data.NightGuardDb
import com.nightguard.app.data.StayUpSummary
import com.nightguard.app.data.TimeRules
import com.nightguard.app.root.RootEngine
import com.nightguard.app.root.SafetyWhitelist
import com.nightguard.app.stats.UsageTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

data class GuardSnapshot(
    val config: GuardConfig = GuardConfig(),
    val activeLock: ActiveLockState? = null,
    val health: HealthStatus = HealthStatus(),
    val todayStat: DailyStatRecord? = null,
    val allDailyStats: List<DailyStatRecord> = emptyList(),
    val summary: StayUpSummary = StayUpSummary(),
    val recentLogs: List<DisciplineLog> = emptyList(),
    val userWhitelist: Set<String> = emptySet(),
    val safetyWhitelist: Set<String> = emptySet(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val emergencyUsedToday: Int = 0,
    val activeLockWhitelistUsage: List<com.nightguard.app.data.AppUsageItem> = emptyList(),
    val statusBanner: String? = null,
    val isBusy: Boolean = false,
    val hasCheckedRoot: Boolean = false
)

class GuardController(private val appContext: Context) {
    val prefs = GuardPrefs(appContext)
    val db = NightGuardDb(appContext)
    private val mutex = Mutex()
    @Volatile private var lastUsageSyncMs: Long = 0L

    private val _state = MutableStateFlow(buildInitialSnapshot())
    val state: StateFlow<GuardSnapshot> = _state.asStateFlow()

    private fun buildInitialSnapshot(): GuardSnapshot {
        val cfg = prefs.loadConfig()
        val todayStatDate = TimeRules.statDateString(System.currentTimeMillis(), cfg.dayRolloverMin)
        return GuardSnapshot(
            config = cfg,
            activeLock = prefs.getActiveLock(),
            userWhitelist = prefs.getUserWhitelist(),
            todayStat = db.getDailyStat(todayStatDate),
            allDailyStats = db.getAllDailyStats(),
            summary = db.computeSummary(todayStatDate),
            recentLogs = db.getRecentLogs(100),
            emergencyUsedToday = prefs.getEmergencyUsedCount(todayStatDate),
            hasCheckedRoot = false
        )
    }

    fun isBatteryUnrestricted(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    suspend fun initializeAndRefresh(
        includeApps: Boolean = true,
        syncUsage: Boolean = true,
        forceUsage: Boolean = false
    ): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val config = prefs.loadConfig()
            val safety = SafetyWhitelist.buildDynamicSafetyWhitelist(appContext)
            val userWhite = prefs.getUserWhitelist()
            val launchable = SafetyWhitelist.getLaunchablePackages(appContext)

            // 1. Grant self permissions via root on first run if missing
            val usageOkBefore = UsageTracker.hasUsageStatsPermission(appContext)
            val notifOkBefore = NotificationHelper.hasNotificationPermission(appContext)
            val batOkBefore = isBatteryUnrestricted()
            if (!usageOkBefore || !notifOkBefore || !batOkBefore) {
                if (RootEngine.checkRoot()) {
                    RootEngine.grantSelfPermissions()
                }
            }

            val health = RootEngine.readHealth(
                usageStatsGranted = UsageTracker.hasUsageStatsPermission(appContext),
                notificationGranted = NotificationHelper.hasNotificationPermission(appContext),
                batteryUnrestricted = isBatteryUnrestricted()
            )

            // 2. Import any daemon / PC unlock events from /data/adb/nightguard/events.log
            if (health.rootGranted) {
                importDaemonEventsLocked(config)
            }

            // 3. Reconcile lock state with module status and current schedule
            reconcileLockLocked(config, health, userWhite, safety, launchable)

            // 4. Refresh usage stats & stay-up history (debounced unless forceUsage)
            val now = System.currentTimeMillis()
            val shouldSyncUsage = syncUsage && health.usageStatsGranted &&
                (forceUsage || lastUsageSyncMs == 0L || (now - lastUsageSyncMs) >= 60_000L)
            if (shouldSyncUsage) {
                UsageTracker.syncHistoryToDb(appContext, db, config)
                lastUsageSyncMs = now
            }

            val todayStatDate = TimeRules.statDateString(now, config.dayRolloverMin)
            val todayStat = db.getDailyStat(todayStatDate)
            val activeLock = prefs.getActiveLock()
            val lockWhitelistUsage = if (activeLock != null && health.usageStatsGranted) {
                UsageTracker.computeRangeAppUsage(appContext, activeLock.startedAtMs, now, limit = 10)
            } else {
                emptyList()
            }

            // 5. Sync config & whitelist files to /data/adb/nightguard/
            if (health.rootGranted) {
                RootEngine.syncStateFiles(
                    config = config,
                    userWhitelist = userWhite,
                    safetyWhitelist = safety,
                    launchablePackages = launchable,
                    activeLock = activeLock,
                    bypassWindowKey = prefs.getBypassWindowKey()
                )
            }

            AlarmScheduler.rescheduleAll(appContext, config, activeLock)

            val apps = if (includeApps || _state.value.installedApps.isEmpty()) {
                loadInstalledApps(userWhite, safety, launchable)
            } else {
                _state.value.installedApps
            }

            _state.value = _state.value.copy(
                config = config,
                activeLock = activeLock,
                health = health,
                todayStat = todayStat,
                allDailyStats = db.getAllDailyStats(),
                summary = db.computeSummary(todayStatDate),
                recentLogs = db.getRecentLogs(100),
                userWhitelist = userWhite,
                safetyWhitelist = safety,
                installedApps = apps,
                emergencyUsedToday = prefs.getEmergencyUsedCount(todayStatDate),
                activeLockWhitelistUsage = lockWhitelistUsage,
                isBusy = false,
                hasCheckedRoot = true
            )
        }
    }

    private suspend fun importDaemonEventsLocked(config: GuardConfig) {
        val cursor = prefs.getEventsCursorLine()
        val (totalLines, newLines) = RootEngine.readNewEvents(cursor)
        if (totalLines < cursor) {
            prefs.setEventsCursorLine(0)
            return
        }
        newLines.forEach { line ->
            val parts = line.split('|')
            if (parts.size < 2) return@forEach
            val ts = parts[0].toLongOrNull() ?: System.currentTimeMillis()
            val eventType = parts[1].trim()
            val detail = parts.getOrNull(2).orEmpty()
            val mode = parts.getOrNull(3).orEmpty()
            val durationSec = parts.getOrNull(4)?.toLongOrNull() ?: 0L
            val statDate = TimeRules.statDateString(ts, config.dayRolloverMin)

            if (!db.hasLogNear(ts, eventType)) {
                val usageSnapshot = if (
                    eventType in setOf(
                        NightGuardDb.EVENT_LOCK_COMPLETED,
                        NightGuardDb.EVENT_PC_ADB_UNLOCK,
                        NightGuardDb.EVENT_MODULE_DISABLED
                    ) && durationSec > 0L
                ) {
                    UsageTracker.computeRangeAppUsage(appContext, ts - durationSec * 1000L, ts, limit = 6)
                } else {
                    emptyList()
                }
                db.insertDisciplineLog(ts, statDate, eventType, detail, mode, durationSec, usageSnapshot)
            }

            // If PC unlock or module disable arrived from daemon, clear local active lock state cleanly
            if (eventType == NightGuardDb.EVENT_PC_ADB_UNLOCK || eventType == NightGuardDb.EVENT_MODULE_DISABLED) {
                val cur = prefs.getActiveLock()
                if (cur != null && cur.isSleep) {
                    prefs.setBypassWindowKey(cur.windowKey)
                } else if (config.sleepEnabled) {
                    TimeRules.currentSleepWindow(ts, config.sleepStartMin, config.sleepEndMin)?.let {
                        prefs.setBypassWindowKey(it.windowKey)
                    }
                }
                prefs.saveActiveLock(null)
            }
        }
        prefs.setEventsCursorLine(totalLines)
    }

    private suspend fun reconcileLockLocked(
        config: GuardConfig,
        health: HealthStatus,
        userWhite: Set<String>,
        safety: Set<String>,
        launchable: Set<String>
    ) {
        val now = System.currentTimeMillis()
        val cur = prefs.getActiveLock()

        // If module is installed AND disabled in KernelSU/Magisk -> never enforce lock, release any active lock!
        if (health.moduleInstalled && !health.moduleEnabled) {
            if (cur != null || health.suspendedCount > 0) {
                if (health.rootGranted) RootEngine.unsuspendAll()
                val durationSec = if (cur != null) ((now - cur.startedAtMs) / 1000L).coerceAtLeast(0L) else 0L
                if (cur != null) {
                    val statDate = TimeRules.statDateString(now, config.dayRolloverMin)
                    val whiteUsage = UsageTracker.computeRangeAppUsage(appContext, cur.startedAtMs, now, limit = 6)
                    if (!db.hasLogNear(now, NightGuardDb.EVENT_MODULE_DISABLED, 15_000L)) {
                        db.insertDisciplineLog(
                            now,
                            statDate,
                            NightGuardDb.EVENT_MODULE_DISABLED,
                            "模块管理器已关闭守护，应用已恢复（熬夜统计继续）",
                            cur.mode,
                            durationSec,
                            whiteUsage
                        )
                    }
                }
                prefs.saveActiveLock(null)
            }
            return
        }

        // Check if current lock expired
        if (cur != null && now >= cur.endsAtMs) {
            finishLockLocked(cur, config, NightGuardDb.EVENT_LOCK_COMPLETED, "锁机时间到达，已自动解封")
            return
        }

        // Check if we should auto-enter recurring sleep lock
        if (config.sleepEnabled) {
            val win = TimeRules.currentSleepWindow(now, config.sleepStartMin, config.sleepEndMin)
            if (win != null && cur == null && prefs.getBypassWindowKey() != win.windowKey) {
                enterLockLocked(
                    mode = ActiveLockState.MODE_SLEEP,
                    startedAtMs = now,
                    endsAtMs = win.endMs,
                    windowKey = win.windowKey,
                    userWhite = userWhite,
                    safety = safety,
                    launchable = launchable,
                    config = config,
                    openPanel = true
                )
            }
        }
    }

    private suspend fun enterLockLocked(
        mode: String,
        startedAtMs: Long,
        endsAtMs: Long,
        windowKey: String,
        userWhite: Set<String>,
        safety: Set<String>,
        launchable: Set<String>,
        config: GuardConfig,
        openPanel: Boolean
    ): Boolean {
        if (!RootEngine.checkRoot()) {
            _state.value = _state.value.copy(statusBanner = "未获得 Root 权限，无法挂起应用")
            return false
        }
        if (RootEngine.isModuleDisabled()) {
            _state.value = _state.value.copy(statusBanner = "模块已在管理器中关闭，当前仅记录熬夜与时长")
            return false
        }
        val candidates = launchable.filterNot { it in safety || SafetyWhitelist.isAlwaysSafeName(it) }.toSet()
        val (ok, blocked) = RootEngine.suspendPackages(candidates, userWhite, safety)
        if (!ok) {
            _state.value = _state.value.copy(statusBanner = "挂起应用失败，请检查 Root 授权")
            return false
        }

        val state = ActiveLockState(mode, startedAtMs, endsAtMs, windowKey)
        prefs.saveActiveLock(state)
        val statDate = TimeRules.statDateString(startedAtMs, config.dayRolloverMin)
        val desc = if (mode == ActiveLockState.MODE_SLEEP) {
            "夜间睡眠锁启动，已挂起 ${blocked.size} 个应用"
        } else {
            val mins = ((endsAtMs - startedAtMs) / 60_000L).coerceAtLeast(1L)
            "手动专注锁 ${mins} 分钟，已挂起 ${blocked.size} 个应用"
        }
        db.insertDisciplineLog(startedAtMs, statDate, NightGuardDb.EVENT_LOCK_STARTED, desc, mode, 0L)
        RootEngine.syncStateFiles(config, userWhite, safety, launchable, state, prefs.getBypassWindowKey())
        AlarmScheduler.rescheduleAll(appContext, config, state)

        if (openPanel) {
            launchLockPanel()
        }
        return true
    }

    private suspend fun finishLockLocked(
        lock: ActiveLockState,
        config: GuardConfig,
        eventType: String,
        detail: String
    ) {
        val now = System.currentTimeMillis()
        RootEngine.unsuspendAll()
        val durationSec = ((now - lock.startedAtMs) / 1000L).coerceAtLeast(0L)
        val statDate = TimeRules.statDateString(now, config.dayRolloverMin)
        val whiteUsage = if (UsageTracker.hasUsageStatsPermission(appContext)) {
            UsageTracker.computeRangeAppUsage(appContext, lock.startedAtMs, now, limit = 8)
        } else {
            emptyList()
        }
        db.insertDisciplineLog(now, statDate, eventType, detail, lock.mode, durationSec, whiteUsage)
        prefs.saveActiveLock(null)
        if (eventType != NightGuardDb.EVENT_LOCK_COMPLETED && lock.isSleep) {
            prefs.setBypassWindowKey(lock.windowKey)
        }
        val safety = SafetyWhitelist.buildDynamicSafetyWhitelist(appContext)
        val launchable = SafetyWhitelist.getLaunchablePackages(appContext)
        RootEngine.syncStateFiles(config, prefs.getUserWhitelist(), safety, launchable, null, prefs.getBypassWindowKey())
        AlarmScheduler.rescheduleAll(appContext, config, null)
    }

    suspend fun startManualLock(durationMinutes: Int): Boolean {
        return startManualLockUntil(System.currentTimeMillis() + durationMinutes.coerceAtLeast(1) * 60_000L)
    }

    suspend fun startManualLockUntil(endsAtMs: Long): Boolean = withContext(Dispatchers.IO) {
        val ok = mutex.withLock {
            val now = System.currentTimeMillis()
            if (endsAtMs <= now + 30_000L) return@withLock false
            val config = prefs.loadConfig()
            val safety = SafetyWhitelist.buildDynamicSafetyWhitelist(appContext)
            val userWhite = prefs.getUserWhitelist()
            val launchable = SafetyWhitelist.getLaunchablePackages(appContext)
            enterLockLocked(
                mode = ActiveLockState.MODE_MANUAL,
                startedAtMs = now,
                endsAtMs = endsAtMs,
                windowKey = "manual_$now",
                userWhite = userWhite,
                safety = safety,
                launchable = launchable,
                config = config,
                openPanel = true
            )
        }
        initializeAndRefresh(includeApps = false, syncUsage = false)
        ok
    }

    suspend fun performEmergencyUnlock(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val result = mutex.withLock {
            val cur = prefs.getActiveLock() ?: return@withLock false to "当前没有进行中的锁定"
            val config = prefs.loadConfig()
            val statDate = TimeRules.statDateString(System.currentTimeMillis(), config.dayRolloverMin)
            val used = prefs.getEmergencyUsedCount(statDate)
            if (used >= config.emergencyDailyLimit) {
                return@withLock false to "今日紧急解锁次数已用完（限 ${config.emergencyDailyLimit} 次/天）"
            }
            prefs.incrementEmergencyUsed(statDate)
            finishLockLocked(cur, config, NightGuardDb.EVENT_EMERGENCY_UNLOCK, "App 内紧急解锁（破戒记录已保存）")
            true to "已紧急解锁，本次破戒已记入统计"
        }
        _state.value = _state.value.copy(statusBanner = result.second)
        initializeAndRefresh(includeApps = false, syncUsage = true, forceUsage = true)
        result
    }

    suspend fun updateConfig(newConfig: GuardConfig) = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.saveConfig(newConfig)
            val old = _state.value.config
            if (old.sleepStartMin != newConfig.sleepStartMin || old.sleepEndMin != newConfig.sleepEndMin) {
                prefs.setBypassWindowKey("")
            }
        }
        // Optimistic immediate UI update for snappy toggles
        _state.value = _state.value.copy(config = newConfig)
        initializeAndRefresh(includeApps = false, syncUsage = true, forceUsage = true)
    }

    suspend fun toggleWhitelistPackage(pkg: String, allowed: Boolean): Boolean = withContext(Dispatchers.IO) {
        val blockedDuringLock = mutex.withLock {
            val cur = prefs.getActiveLock()
            if (cur != null && allowed) {
                _state.value = _state.value.copy(statusBanner = "锁定期内禁止新增白名单应用")
                return@withLock true
            }
            val next = prefs.getUserWhitelist().toMutableSet()
            if (allowed) next.add(pkg) else next.remove(pkg)
            prefs.saveUserWhitelist(next)
            // Optimistic UI update so Switch toggles instantaneously
            val updatedApps = _state.value.installedApps.map {
                if (it.packageName == pkg) it.copy(isUserWhitelisted = allowed) else it
            }.sortedWith(
                compareByDescending<InstalledAppInfo> { it.isUserWhitelisted }
                    .thenBy { it.isSafetyProtected }
                    .thenBy { it.label.lowercase() }
            )
            _state.value = _state.value.copy(userWhitelist = next, installedApps = updatedApps)
            false
        }
        if (blockedDuringLock) return@withContext false
        initializeAndRefresh(includeApps = false, syncUsage = false)
        true
    }

    suspend fun requestRegrantPermissions() = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(isBusy = true)
        RootEngine.grantSelfPermissions()
        initializeAndRefresh(includeApps = false, syncUsage = true, forceUsage = true)
        _state.value = _state.value.copy(statusBanner = "已通过 Root 重新授予权限并刷新数据")
    }

    suspend fun forceUnsuspendCheck() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cur = prefs.getActiveLock()
            if (cur == null) {
                RootEngine.unsuspendAll()
                _state.value = _state.value.copy(statusBanner = "已检查并确保所有应用均处于正常状态")
            } else {
                _state.value = _state.value.copy(statusBanner = "当前仍在锁定期，如需提前解锁请用紧急解锁 / 电脑脚本 / 模块开关")
            }
        }
        initializeAndRefresh(includeApps = false, syncUsage = false)
    }

    fun clearBanner() {
        _state.value = _state.value.copy(statusBanner = null)
    }

    suspend fun checkAndPostStayUpAlert() {
        val config = prefs.loadConfig()
        if (!config.stayUpAlertEnabled || !UsageTracker.hasUsageStatsPermission(appContext)) return
        val now = System.currentTimeMillis()
        val statDate = TimeRules.statDateString(now, config.dayRolloverMin)
        if (prefs.getLastStayUpAlertDate() == statDate) return

        val rec = UsageTracker.computeDailyStat(appContext, LocalDate.parse(statDate), config)
        db.upsertDailyStat(rec)
        if (rec.lateMs >= 60_000L || !isNightQuietEnough(now)) {
            prefs.setLastStayUpAlertDate(statDate)
            val msg = if (rec.isStayUp) {
                "今晚凌晨已累计亮屏 ${TimeRules.formatDurationCompact(rec.lateMs)}，已记为熬夜。快放下手机休息吧。"
            } else {
                "已经过了 ${TimeRules.formatClockHm(config.stayUpStartMin)}，再玩满 ${config.stayUpThresholdMin} 分钟就会记为熬夜。"
            }
            NotificationHelper.postAlert(
                appContext,
                NotificationHelper.NOTIF_ID_STAY_UP,
                "夜禁 · 熬夜提醒",
                msg,
                openLockPanel = prefs.getActiveLock() != null
            )
        }
    }

    private fun isNightQuietEnough(nowMs: Long): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return !pm.isInteractive
    }

    fun launchLockPanel() {
        runCatching {
            val intent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_LAUNCH_LOCK_PANEL, true)
            }
            appContext.startActivity(intent)
        }
    }

    private fun loadInstalledApps(
        userWhite: Set<String>,
        safety: Set<String>,
        launchable: Set<String>
    ): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        return launchable
            .filterNot { it == SafetyWhitelist.SELF_PACKAGE }
            .mapNotNull { pkg ->
                runCatching {
                    val info = pm.getApplicationInfo(pkg, 0)
                    val label = pm.getApplicationLabel(info).toString().ifBlank { pkg }
                    val isSys = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    val isSafe = pkg in safety || SafetyWhitelist.isAlwaysSafeName(pkg)
                    InstalledAppInfo(
                        packageName = pkg,
                        label = label,
                        isSystem = isSys,
                        isSafetyProtected = isSafe,
                        isUserWhitelisted = pkg in userWhite
                    )
                }.getOrNull()
            }
            .sortedWith(
                compareByDescending<InstalledAppInfo> { it.isUserWhitelisted }
                    .thenBy { it.isSafetyProtected }
                    .thenBy { it.label.lowercase() }
            )
    }
}
