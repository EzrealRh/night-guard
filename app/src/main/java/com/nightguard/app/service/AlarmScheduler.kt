package com.nightguard.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nightguard.app.data.ActiveLockState
import com.nightguard.app.data.GuardConfig
import com.nightguard.app.data.TimeRules

object AlarmScheduler {
    const val ACTION_PRE_LOCK_WARN = "com.nightguard.app.ACTION_PRE_LOCK_WARN"
    const val ACTION_LOCK_START = "com.nightguard.app.ACTION_LOCK_START"
    const val ACTION_LOCK_END = "com.nightguard.app.ACTION_LOCK_END"
    const val ACTION_STAY_UP_ALERT = "com.nightguard.app.ACTION_STAY_UP_ALERT"
    const val ACTION_DAY_ROLLOVER = "com.nightguard.app.ACTION_DAY_ROLLOVER"
    const val ACTION_REFRESH = "com.nightguard.app.ACTION_REFRESH"

    private const val REQ_PRE_WARN = 301
    private const val REQ_LOCK_START = 302
    private const val REQ_LOCK_END = 303
    private const val REQ_STAY_UP = 304
    private const val REQ_ROLLOVER = 305

    private fun pending(context: Context, reqCode: Int, action: String): PendingIntent {
        val intent = Intent(context, GuardReceiver::class.java).apply { this.action = action }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleExact(am: AlarmManager, triggerMs: Long, pi: PendingIntent) {
        if (triggerMs <= System.currentTimeMillis() + 500L) return
        runCatching {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }.onFailure {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
    }

    fun rescheduleAll(context: Context, config: GuardConfig, activeLock: ActiveLockState?) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()

        // Cancel existing
        listOf(
            REQ_PRE_WARN to ACTION_PRE_LOCK_WARN,
            REQ_LOCK_START to ACTION_LOCK_START,
            REQ_LOCK_END to ACTION_LOCK_END,
            REQ_STAY_UP to ACTION_STAY_UP_ALERT,
            REQ_ROLLOVER to ACTION_DAY_ROLLOVER
        ).forEach { (req, act) -> am.cancel(pending(context, req, act)) }

        if (config.sleepEnabled) {
            val startMs = TimeRules.nextOccurrenceMs(now, config.sleepStartMin)
            scheduleExact(am, startMs, pending(context, REQ_LOCK_START, ACTION_LOCK_START))

            if (config.preLockWarnEnabled) {
                val warnMin = ((config.sleepStartMin - config.preLockWarnMinutes) % 1440 + 1440) % 1440
                val warnMs = TimeRules.nextOccurrenceMs(now, warnMin)
                scheduleExact(am, warnMs, pending(context, REQ_PRE_WARN, ACTION_PRE_LOCK_WARN))
            }
        }

        if (activeLock != null && activeLock.endsAtMs > now) {
            scheduleExact(am, activeLock.endsAtMs, pending(context, REQ_LOCK_END, ACTION_LOCK_END))
        } else if (config.sleepEnabled) {
            val endMs = TimeRules.nextOccurrenceMs(now, config.sleepEndMin)
            scheduleExact(am, endMs, pending(context, REQ_LOCK_END, ACTION_LOCK_END))
        }

        if (config.stayUpAlertEnabled) {
            val alertMs = TimeRules.nextOccurrenceMs(now, config.stayUpStartMin)
            scheduleExact(am, alertMs, pending(context, REQ_STAY_UP, ACTION_STAY_UP_ALERT))
        }

        val rolloverMs = TimeRules.nextOccurrenceMs(now, config.dayRolloverMin)
        scheduleExact(am, rolloverMs, pending(context, REQ_ROLLOVER, ACTION_DAY_ROLLOVER))
    }
}
