package com.nightguard.app.data

import android.content.Context
import android.content.SharedPreferences
import com.nightguard.app.root.SafetyWhitelist

class GuardPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("nightguard_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): GuardConfig = GuardConfig(
        sleepEnabled = prefs.getBoolean(KEY_SLEEP_ENABLED, true),
        sleepStartMin = prefs.getInt(KEY_SLEEP_START_MIN, 23 * 60 + 30),
        sleepEndMin = prefs.getInt(KEY_SLEEP_END_MIN, 7 * 60),
        preLockWarnEnabled = prefs.getBoolean(KEY_PRE_LOCK_WARN_ENABLED, true),
        preLockWarnMinutes = prefs.getInt(KEY_PRE_LOCK_WARN_MINUTES, 10),
        stayUpStartMin = prefs.getInt(KEY_STAY_UP_START_MIN, 30),
        stayUpThresholdMin = prefs.getInt(KEY_STAY_UP_THRESHOLD_MIN, 5),
        dayRolloverMin = prefs.getInt(KEY_DAY_ROLLOVER_MIN, 5 * 60),
        stayUpAlertEnabled = prefs.getBoolean(KEY_STAY_UP_ALERT_ENABLED, true),
        emergencyCooldownSec = prefs.getInt(KEY_EMERGENCY_COOLDOWN_SEC, 180),
        emergencyDailyLimit = prefs.getInt(KEY_EMERGENCY_DAILY_LIMIT, 1)
    )

    fun saveConfig(config: GuardConfig) {
        prefs.edit()
            .putBoolean(KEY_SLEEP_ENABLED, config.sleepEnabled)
            .putInt(KEY_SLEEP_START_MIN, config.sleepStartMin)
            .putInt(KEY_SLEEP_END_MIN, config.sleepEndMin)
            .putBoolean(KEY_PRE_LOCK_WARN_ENABLED, config.preLockWarnEnabled)
            .putInt(KEY_PRE_LOCK_WARN_MINUTES, config.preLockWarnMinutes)
            .putInt(KEY_STAY_UP_START_MIN, config.stayUpStartMin)
            .putInt(KEY_STAY_UP_THRESHOLD_MIN, config.stayUpThresholdMin)
            .putInt(KEY_DAY_ROLLOVER_MIN, config.dayRolloverMin)
            .putBoolean(KEY_STAY_UP_ALERT_ENABLED, config.stayUpAlertEnabled)
            .putInt(KEY_EMERGENCY_COOLDOWN_SEC, config.emergencyCooldownSec)
            .putInt(KEY_EMERGENCY_DAILY_LIMIT, config.emergencyDailyLimit)
            .apply()
    }

    fun getUserWhitelist(): Set<String> {
        if (!prefs.contains(KEY_WHITELIST_INIT)) {
            val defaults = SafetyWhitelist.DEFAULT_USER_WHITELIST
            prefs.edit()
                .putBoolean(KEY_WHITELIST_INIT, true)
                .putStringSet(KEY_USER_WHITELIST, defaults.toSet())
                .apply()
            return defaults
        }
        return prefs.getStringSet(KEY_USER_WHITELIST, emptySet())?.toCollection(LinkedHashSet()) ?: LinkedHashSet()
    }

    fun saveUserWhitelist(pkgs: Set<String>) {
        prefs.edit()
            .putBoolean(KEY_WHITELIST_INIT, true)
            .putStringSet(KEY_USER_WHITELIST, pkgs.toSet())
            .apply()
    }

    fun getActiveLock(): ActiveLockState? {
        val mode = prefs.getString(KEY_LOCK_MODE, null) ?: return null
        val endsAt = prefs.getLong(KEY_LOCK_ENDS_AT, 0L)
        if (endsAt <= 0L) return null
        return ActiveLockState(
            mode = mode,
            startedAtMs = prefs.getLong(KEY_LOCK_STARTED_AT, 0L),
            endsAtMs = endsAt,
            windowKey = prefs.getString(KEY_LOCK_WINDOW_KEY, "") ?: "",
            sessionId = prefs.getLong(KEY_LOCK_SESSION_ID, 0L)
        )
    }

    fun saveActiveLock(state: ActiveLockState?) {
        prefs.edit().apply {
            if (state == null) {
                remove(KEY_LOCK_MODE)
                remove(KEY_LOCK_STARTED_AT)
                remove(KEY_LOCK_ENDS_AT)
                remove(KEY_LOCK_WINDOW_KEY)
                remove(KEY_LOCK_SESSION_ID)
            } else {
                putString(KEY_LOCK_MODE, state.mode)
                putLong(KEY_LOCK_STARTED_AT, state.startedAtMs)
                putLong(KEY_LOCK_ENDS_AT, state.endsAtMs)
                putString(KEY_LOCK_WINDOW_KEY, state.windowKey)
                putLong(KEY_LOCK_SESSION_ID, state.sessionId)
            }
        }.apply()
    }

    fun getBypassWindowKey(): String = prefs.getString(KEY_BYPASS_WINDOW_KEY, "") ?: ""

    fun setBypassWindowKey(key: String) {
        prefs.edit().putString(KEY_BYPASS_WINDOW_KEY, key).apply()
    }

    fun getEmergencyUsedCount(statDate: String): Int {
        val savedDate = prefs.getString(KEY_EMERGENCY_DATE, "") ?: ""
        return if (savedDate == statDate) prefs.getInt(KEY_EMERGENCY_COUNT, 0) else 0
    }

    fun incrementEmergencyUsed(statDate: String) {
        val count = getEmergencyUsedCount(statDate) + 1
        prefs.edit()
            .putString(KEY_EMERGENCY_DATE, statDate)
            .putInt(KEY_EMERGENCY_COUNT, count)
            .apply()
    }

    fun getEventsCursorLine(): Int = prefs.getInt(KEY_EVENTS_CURSOR_LINE, 0)

    fun setEventsCursorLine(lineCount: Int) {
        prefs.edit().putInt(KEY_EVENTS_CURSOR_LINE, lineCount).apply()
    }

    fun getLastStayUpAlertDate(): String = prefs.getString(KEY_LAST_STAY_UP_ALERT_DATE, "") ?: ""

    fun setLastStayUpAlertDate(date: String) {
        prefs.edit().putString(KEY_LAST_STAY_UP_ALERT_DATE, date).apply()
    }

    fun getLastBackfillEpochMs(): Long = prefs.getLong(KEY_LAST_BACKFILL_MS, 0L)

    fun setLastBackfillEpochMs(ms: Long) {
        prefs.edit().putLong(KEY_LAST_BACKFILL_MS, ms).apply()
    }

    companion object {
        private const val KEY_SLEEP_ENABLED = "sleep_enabled"
        private const val KEY_SLEEP_START_MIN = "sleep_start_min"
        private const val KEY_SLEEP_END_MIN = "sleep_end_min"
        private const val KEY_PRE_LOCK_WARN_ENABLED = "pre_lock_warn_enabled"
        private const val KEY_PRE_LOCK_WARN_MINUTES = "pre_lock_warn_minutes"
        private const val KEY_STAY_UP_START_MIN = "stay_up_start_min"
        private const val KEY_STAY_UP_THRESHOLD_MIN = "stay_up_threshold_min"
        private const val KEY_DAY_ROLLOVER_MIN = "day_rollover_min"
        private const val KEY_STAY_UP_ALERT_ENABLED = "stay_up_alert_enabled"
        private const val KEY_EMERGENCY_COOLDOWN_SEC = "emergency_cooldown_sec"
        private const val KEY_EMERGENCY_DAILY_LIMIT = "emergency_daily_limit"

        private const val KEY_WHITELIST_INIT = "whitelist_init"
        private const val KEY_USER_WHITELIST = "user_whitelist"

        private const val KEY_LOCK_MODE = "lock_mode"
        private const val KEY_LOCK_STARTED_AT = "lock_started_at"
        private const val KEY_LOCK_ENDS_AT = "lock_ends_at"
        private const val KEY_LOCK_WINDOW_KEY = "lock_window_key"
        private const val KEY_LOCK_SESSION_ID = "lock_session_id"

        private const val KEY_BYPASS_WINDOW_KEY = "bypass_window_key"
        private const val KEY_EMERGENCY_DATE = "emergency_date"
        private const val KEY_EMERGENCY_COUNT = "emergency_count"
        private const val KEY_EVENTS_CURSOR_LINE = "events_cursor_line"
        private const val KEY_LAST_STAY_UP_ALERT_DATE = "last_stay_up_alert_date"
        private const val KEY_LAST_BACKFILL_MS = "last_backfill_ms"
    }
}
