package com.nightguard.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class NightGuardDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE daily_stats (
                stat_date TEXT PRIMARY KEY,
                total_screen_ms INTEGER NOT NULL DEFAULT 0,
                unlock_count INTEGER NOT NULL DEFAULT 0,
                late_ms INTEGER NOT NULL DEFAULT 0,
                is_stay_up INTEGER NOT NULL DEFAULT 0,
                latest_late_time_ms INTEGER NOT NULL DEFAULT 0,
                top_apps_json TEXT NOT NULL DEFAULT '[]',
                late_apps_json TEXT NOT NULL DEFAULT '[]',
                has_fine_events INTEGER NOT NULL DEFAULT 1,
                updated_at_ms INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE discipline_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                stat_date TEXT NOT NULL,
                event_type TEXT NOT NULL,
                detail TEXT NOT NULL DEFAULT '',
                lock_mode TEXT NOT NULL DEFAULT '',
                duration_sec INTEGER NOT NULL DEFAULT 0,
                whitelist_apps_json TEXT NOT NULL DEFAULT '[]'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_logs_ts ON discipline_logs(timestamp_ms DESC)")
        db.execSQL("CREATE INDEX idx_logs_date ON discipline_logs(stat_date)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun upsertDailyStat(record: DailyStatRecord) {
        val db = writableDatabase
        val existing = getDailyStat(record.statDate)
        // Preserve fine-grained records if new update only has coarse daily interval stats
        val finalRecord = if (existing != null && existing.hasFineEvents && !record.hasFineEvents) {
            existing
        } else if (existing != null && !existing.hasFineEvents && !record.hasFineEvents &&
            existing.totalScreenMs > record.totalScreenMs
        ) {
            existing
        } else {
            record
        }
        val cv = ContentValues().apply {
            put("stat_date", finalRecord.statDate)
            put("total_screen_ms", finalRecord.totalScreenMs)
            put("unlock_count", finalRecord.unlockCount)
            put("late_ms", finalRecord.lateMs)
            put("is_stay_up", if (finalRecord.isStayUp) 1 else 0)
            put("latest_late_time_ms", finalRecord.latestLateTimeMs)
            put("top_apps_json", encodeApps(finalRecord.topApps))
            put("late_apps_json", encodeApps(finalRecord.lateApps))
            put("has_fine_events", if (finalRecord.hasFineEvents) 1 else 0)
            put("updated_at_ms", System.currentTimeMillis())
        }
        db.insertWithOnConflict("daily_stats", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getDailyStat(statDate: String): DailyStatRecord? {
        readableDatabase.rawQuery(
            "SELECT * FROM daily_stats WHERE stat_date = ?",
            arrayOf(statDate)
        ).use { c ->
            return if (c.moveToFirst()) readDailyStat(c) else null
        }
    }

    fun getAllDailyStats(): List<DailyStatRecord> {
        val list = mutableListOf<DailyStatRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM daily_stats ORDER BY stat_date DESC",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(readDailyStat(c))
        }
        return list
    }

    fun getDailyStatsForMonth(year: Int, month: Int): Map<String, DailyStatRecord> {
        val prefix = String.format("%04d-%02d-", year, month)
        val map = LinkedHashMap<String, DailyStatRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM daily_stats WHERE stat_date LIKE ? ORDER BY stat_date ASC",
            arrayOf("$prefix%")
        ).use { c ->
            while (c.moveToNext()) {
                val rec = readDailyStat(c)
                map[rec.statDate] = rec
            }
        }
        return map
    }

    fun insertDisciplineLog(
        timestampMs: Long,
        statDate: String,
        eventType: String,
        detail: String,
        lockMode: String = "",
        durationSec: Long = 0L,
        whitelistApps: List<AppUsageItem> = emptyList()
    ): Long {
        val cv = ContentValues().apply {
            put("timestamp_ms", timestampMs)
            put("stat_date", statDate)
            put("event_type", eventType)
            put("detail", detail)
            put("lock_mode", lockMode)
            put("duration_sec", durationSec)
            put("whitelist_apps_json", encodeApps(whitelistApps))
        }
        return writableDatabase.insert("discipline_logs", null, cv)
    }

    fun hasLogNear(timestampMs: Long, eventType: String, windowMs: Long = 3_000L): Boolean {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM discipline_logs WHERE event_type = ? AND ABS(timestamp_ms - ?) <= ?",
            arrayOf(eventType, timestampMs.toString(), windowMs.toString())
        ).use { c ->
            return c.moveToFirst() && c.getInt(0) > 0
        }
    }

    fun getRecentLogs(limit: Int = 100): List<DisciplineLog> {
        val list = mutableListOf<DisciplineLog>()
        readableDatabase.rawQuery(
            "SELECT * FROM discipline_logs ORDER BY timestamp_ms DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    DisciplineLog(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        timestampMs = c.getLong(c.getColumnIndexOrThrow("timestamp_ms")),
                        statDate = c.getString(c.getColumnIndexOrThrow("stat_date")),
                        eventType = c.getString(c.getColumnIndexOrThrow("event_type")),
                        detail = c.getString(c.getColumnIndexOrThrow("detail")),
                        lockMode = c.getString(c.getColumnIndexOrThrow("lock_mode")),
                        durationSec = c.getLong(c.getColumnIndexOrThrow("duration_sec")),
                        whitelistApps = decodeApps(c.getString(c.getColumnIndexOrThrow("whitelist_apps_json")))
                    )
                )
            }
        }
        return list
    }

    fun computeSummary(todayStatDate: String): StayUpSummary {
        val all = getAllDailyStats().filter { it.hasFineEvents }
        val totalStayUp = all.count { it.isStayUp }
        val monthPrefix = todayStatDate.take(7)
        val monthStayUp = all.count { it.statDate.startsWith(monthPrefix) && it.isStayUp }

        val byDate = all.associateBy { it.statDate }
        val today = runCatching { LocalDate.parse(todayStatDate) }.getOrDefault(LocalDate.now())
        var streak = 0
        // If today's night hasn't happened / isn't marked stay-up yet, start counting from yesterday
        var cursor = if (byDate[todayStatDate]?.isStayUp == true) today else today.minusDays(1)
        if (byDate[todayStatDate]?.isStayUp == true) {
            streak = 0
        } else {
            while (true) {
                val rec = byDate[cursor.toString()] ?: break
                if (!rec.isStayUp) {
                    streak++
                    cursor = cursor.minusDays(1)
                } else {
                    break
                }
            }
        }

        val logs = getRecentLogs(500)
        val completed = logs.count { it.eventType == EVENT_LOCK_COMPLETED }
        val broken = logs.count {
            it.eventType == EVENT_EMERGENCY_UNLOCK ||
                it.eventType == EVENT_PC_ADB_UNLOCK ||
                it.eventType == EVENT_MODULE_DISABLED
        }
        val denom = completed + broken
        val rate = if (denom == 0) 100 else ((completed * 100f) / denom).toInt().coerceIn(0, 100)

        return StayUpSummary(
            totalStayUpDays = totalStayUp,
            monthStayUpDays = monthStayUp,
            earlySleepStreak = streak,
            trackedDays = all.size,
            lockCompletionRate = rate,
            completedLocks = completed,
            brokenLocks = broken
        )
    }

    private fun readDailyStat(c: android.database.Cursor): DailyStatRecord {
        return DailyStatRecord(
            statDate = c.getString(c.getColumnIndexOrThrow("stat_date")),
            totalScreenMs = c.getLong(c.getColumnIndexOrThrow("total_screen_ms")),
            unlockCount = c.getInt(c.getColumnIndexOrThrow("unlock_count")),
            lateMs = c.getLong(c.getColumnIndexOrThrow("late_ms")),
            isStayUp = c.getInt(c.getColumnIndexOrThrow("is_stay_up")) == 1,
            latestLateTimeMs = c.getLong(c.getColumnIndexOrThrow("latest_late_time_ms")),
            topApps = decodeApps(c.getString(c.getColumnIndexOrThrow("top_apps_json"))),
            lateApps = decodeApps(c.getString(c.getColumnIndexOrThrow("late_apps_json"))),
            hasFineEvents = c.getInt(c.getColumnIndexOrThrow("has_fine_events")) == 1
        )
    }

    companion object {
        private const val DB_NAME = "nightguard.db"
        private const val DB_VERSION = 1

        const val EVENT_LOCK_STARTED = "LOCK_STARTED"
        const val EVENT_LOCK_COMPLETED = "LOCK_COMPLETED"
        const val EVENT_EMERGENCY_UNLOCK = "EMERGENCY_UNLOCK"
        const val EVENT_PC_ADB_UNLOCK = "PC_ADB_UNLOCK"
        const val EVENT_MODULE_DISABLED = "MODULE_DISABLED"
        const val EVENT_MODULE_ENABLED = "MODULE_ENABLED"

        fun encodeApps(items: List<AppUsageItem>): String {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject()
                        .put("pkg", item.packageName)
                        .put("label", item.label)
                        .put("ms", item.durationMs)
                        .put("pct", item.percentage.toDouble())
                )
            }
            return arr.toString()
        }

        fun decodeApps(raw: String?): List<AppUsageItem> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            AppUsageItem(
                                packageName = o.optString("pkg"),
                                label = o.optString("label"),
                                durationMs = o.optLong("ms"),
                                percentage = o.optDouble("pct", 0.0).toFloat()
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
