package com.nightguard.app.data

data class GuardConfig(
    val sleepEnabled: Boolean = true,
    val sleepStartMin: Int = 23 * 60 + 30,
    val sleepEndMin: Int = 7 * 60,
    val preLockWarnEnabled: Boolean = true,
    val preLockWarnMinutes: Int = 10,
    val stayUpStartMin: Int = 30,
    val stayUpThresholdMin: Int = 5,
    val dayRolloverMin: Int = 5 * 60,
    val stayUpAlertEnabled: Boolean = true,
    val emergencyCooldownSec: Int = 180,
    val emergencyDailyLimit: Int = 1
)

data class ActiveLockState(
    val mode: String, // "SLEEP" or "MANUAL"
    val startedAtMs: Long,
    val endsAtMs: Long,
    val windowKey: String,
    val sessionId: Long = 0L
) {
    val isSleep: Boolean get() = mode == MODE_SLEEP

    companion object {
        const val MODE_SLEEP = "SLEEP"
        const val MODE_MANUAL = "MANUAL"
    }
}

data class AppUsageItem(
    val packageName: String,
    val label: String,
    val durationMs: Long,
    val percentage: Float = 0f
)

data class DailyStatRecord(
    val statDate: String,
    val totalScreenMs: Long,
    val unlockCount: Int,
    val lateMs: Long,
    val isStayUp: Boolean,
    val latestLateTimeMs: Long,
    val topApps: List<AppUsageItem>,
    val lateApps: List<AppUsageItem>,
    val hasFineEvents: Boolean = true
)

data class DisciplineLog(
    val id: Long,
    val timestampMs: Long,
    val statDate: String,
    val eventType: String,
    val detail: String,
    val lockMode: String,
    val durationSec: Long,
    val whitelistApps: List<AppUsageItem> = emptyList()
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isSafetyProtected: Boolean,
    val isUserWhitelisted: Boolean
)

data class HealthStatus(
    val rootGranted: Boolean = false,
    val moduleInstalled: Boolean = false,
    val moduleEnabled: Boolean = false,
    val moduleVersion: String = "",
    val daemonAlive: Boolean = false,
    val usageStatsGranted: Boolean = false,
    val notificationGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val suspendedCount: Int = 0
)

data class StayUpSummary(
    val totalStayUpDays: Int = 0,
    val monthStayUpDays: Int = 0,
    val earlySleepStreak: Int = 0,
    val trackedDays: Int = 0,
    val lockCompletionRate: Int = 100,
    val completedLocks: Int = 0,
    val brokenLocks: Int = 0
)
