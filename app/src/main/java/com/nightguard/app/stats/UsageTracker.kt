package com.nightguard.app.stats

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import com.nightguard.app.data.AppUsageItem
import com.nightguard.app.data.DailyStatRecord
import com.nightguard.app.data.GuardConfig
import com.nightguard.app.data.NightGuardDb
import com.nightguard.app.data.TimeRules
import com.nightguard.app.root.SafetyWhitelist
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

object UsageTracker {
    private val labelCache = ConcurrentHashMap<String, String>()

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getAppLabel(context: Context, packageName: String): String {
        labelCache[packageName]?.let { return it }
        val label = runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
        }.getOrNull() ?: knownFriendlyName(packageName) ?: friendlyFallbackFromPackage(packageName)
        labelCache[packageName] = label
        return label
    }

    private fun friendlyFallbackFromPackage(pkg: String): String {
        val parts = pkg.split('.').filter { it.isNotBlank() }
        val generic = setOf("android", "app", "mobile", "client", "main", "web", "lite", "cn")
        return parts.lastOrNull { it.lowercase() !in generic }
            ?.replaceFirstChar { it.uppercase() }
            ?: parts.lastOrNull()
            ?: pkg
    }

    private fun knownFriendlyName(pkg: String): String? = when (pkg) {
        "com.tencent.mm" -> "微信"
        "com.eg.android.AlipayGphone" -> "支付宝"
        "com.android.contacts" -> "电话与联系人"
        "com.android.mms" -> "短信"
        "com.android.deskclock" -> "时钟"
        "com.miui.calculator" -> "计算器"
        "com.android.settings" -> "设置"
        else -> null
    }

    /**
     * Reconstruct foreground app intervals intersected with screen-interactive state
     * from UsageEvents inside [startMs, endMs).
     */
    private fun collectRange(
        context: Context,
        startMs: Long,
        endMs: Long,
        ignoredPackages: Set<String> = emptySet(),
        clampToNow: Boolean = true
    ): RangeUsage {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return RangeUsage(0L, 0, 0L, emptyMap())
        val effectiveEnd = if (clampToNow) minOf(endMs, System.currentTimeMillis()) else endMs
        if (effectiveEnd <= startMs) return RangeUsage(0L, 0, 0L, emptyMap())

        // Look slightly before startMs so an app already open at startMs is accounted for
        val queryStart = (startMs - 4 * 3600_000L).coerceAtLeast(0L)
        val events = runCatching { usm.queryEvents(queryStart, effectiveEnd) }.getOrNull()
            ?: return RangeUsage(0L, 0, 0L, emptyMap())

        val ev = UsageEvents.Event()
        val durations = HashMap<String, Long>()
        var screenOn = true
        var lastInteractiveSaw = false
        var activePkg: String? = null
        var activeSince = 0L
        var unlockCount = 0
        var latestActiveMs = 0L

        fun flush(untilMs: Long) {
            val pkg = activePkg ?: return
            if (!screenOn) return
            val s = maxOf(activeSince, startMs)
            val e = minOf(untilMs, effectiveEnd)
            if (e > s && pkg !in ignoredPackages && pkg != "com.miui.home" && pkg != "com.android.systemui") {
                val delta = e - s
                // Ignore absurd single-segment gaps (> 6h) caused by missing events
                if (delta in 1L..(6 * 3600_000L)) {
                    durations[pkg] = (durations[pkg] ?: 0L) + delta
                    if (e > latestActiveMs) latestActiveMs = e
                }
            }
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            val t = ev.timeStamp
            if (t > effectiveEnd) break
            when (ev.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    lastInteractiveSaw = true
                    screenOn = true
                    if (activePkg != null) activeSince = t
                }

                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    lastInteractiveSaw = true
                    flush(t)
                    screenOn = false
                }

                UsageEvents.Event.KEYGUARD_HIDDEN -> {
                    if (t in startMs until effectiveEnd) unlockCount++
                    if (!lastInteractiveSaw) screenOn = true
                    if (activePkg != null) activeSince = t
                }

                UsageEvents.Event.KEYGUARD_SHOWN -> {
                    flush(t)
                    screenOn = false
                }

                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val pkg = ev.packageName ?: continue
                    if (activePkg != null && activePkg != pkg) {
                        flush(t)
                    }
                    activePkg = pkg
                    activeSince = t
                }

                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val pkg = ev.packageName ?: continue
                    if (activePkg == pkg) {
                        flush(t)
                        activePkg = null
                        activeSince = 0L
                    }
                }
            }
        }

        // If still in foreground at effectiveEnd (e.g., user is currently looking at the app)
        if (activePkg != null && screenOn) {
            flush(effectiveEnd)
        }

        val totalMs = durations.values.sum()
        return RangeUsage(
            totalMs = totalMs,
            unlockCount = unlockCount,
            latestActiveMs = latestActiveMs,
            perPackageMs = durations
        )
    }

    private fun toTopItems(context: Context, perPkg: Map<String, Long>, totalMs: Long, limit: Int = 20): List<AppUsageItem> {
        val denom = totalMs.coerceAtLeast(1L).toFloat()
        return perPkg.entries
            .filter { it.value >= 1_000L }
            .sortedByDescending { it.value }
            .take(limit)
            .map { (pkg, ms) ->
                AppUsageItem(
                    packageName = pkg,
                    label = getAppLabel(context, pkg),
                    durationMs = ms,
                    percentage = (ms / denom).coerceIn(0f, 1f)
                )
            }
    }

    fun computeDailyStat(
        context: Context,
        statDate: LocalDate,
        config: GuardConfig
    ): DailyStatRecord {
        val (dayStart, dayEnd) = TimeRules.statDayBounds(statDate, config.dayRolloverMin)
        val dayRange = collectRange(context, dayStart, dayEnd)

        val (lateStart, lateEnd) = TimeRules.stayUpWindowBounds(statDate, config.stayUpStartMin, config.dayRolloverMin)
        val lateRange = collectRange(
            context = context,
            startMs = lateStart,
            endMs = lateEnd,
            ignoredPackages = SafetyWhitelist.STAY_UP_EXCLUDED_PACKAGES
        )

        val thresholdMs = config.stayUpThresholdMin * 60_000L
        return DailyStatRecord(
            statDate = statDate.toString(),
            totalScreenMs = dayRange.totalMs,
            unlockCount = dayRange.unlockCount,
            lateMs = lateRange.totalMs,
            isStayUp = lateRange.totalMs >= thresholdMs,
            latestLateTimeMs = if (lateRange.totalMs >= 10_000L) lateRange.latestActiveMs else 0L,
            topApps = toTopItems(context, dayRange.perPackageMs, dayRange.totalMs, limit = 25),
            lateApps = toTopItems(context, lateRange.perPackageMs, lateRange.totalMs, limit = 10),
            hasFineEvents = true
        )
    }

    fun computeRangeAppUsage(
        context: Context,
        startMs: Long,
        endMs: Long,
        limit: Int = 10
    ): List<AppUsageItem> {
        val range = collectRange(context, startMs, endMs)
        return toTopItems(context, range.perPackageMs, range.totalMs, limit = limit)
    }

    fun syncHistoryToDb(
        context: Context,
        db: NightGuardDb,
        config: GuardConfig,
        daysBackFine: Int = 8,
        daysBackCoarse: Int = 30
    ) {
        if (!hasUsageStatsPermission(context)) return
        val now = System.currentTimeMillis()
        val today = TimeRules.statDateFor(now, config.dayRolloverMin)

        // 1. Fine-grained event sync for the past ~8 days (Android retains ~7-10 days of events)
        for (offset in 0..daysBackFine) {
            val d = today.minusDays(offset.toLong())
            val rec = computeDailyStat(context, d, config)
            // Keep previously stored non-zero records if Android already purged older events
            val existing = db.getDailyStat(rec.statDate)
            if (existing == null || !existing.hasFineEvents || rec.totalScreenMs > 0L || rec.lateMs > 0L || offset <= 1) {
                db.upsertDailyStat(rec)
            }
        }

        // 2. Coarse daily totals for 30-day bar chart (doesn't mark stay-up because no night events exist)
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
        val startMs = today.minusDays(daysBackCoarse.toLong())
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val dailyList = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, now)
        }.getOrNull().orEmpty()

        val grouped = HashMap<String, HashMap<String, Long>>()
        dailyList.forEach { stat ->
            if (stat.totalTimeInForeground <= 0L) return@forEach
            val pkg = stat.packageName ?: return@forEach
            if (pkg == "com.miui.home" || pkg == "com.android.systemui") return@forEach
            val mid = (stat.firstTimeStamp + stat.lastTimeStamp) / 2L
            val d = TimeRules.statDateString(mid, config.dayRolloverMin)
            val map = grouped.getOrPut(d) { HashMap() }
            map[pkg] = maxOf(map[pkg] ?: 0L, stat.totalTimeInForeground)
        }

        grouped.forEach { (dateStr, pkgMap) ->
            val existing = db.getDailyStat(dateStr)
            if (existing != null && existing.hasFineEvents) return@forEach
            val total = pkgMap.values.sum()
            if (total <= 0L) return@forEach
            db.upsertDailyStat(
                DailyStatRecord(
                    statDate = dateStr,
                    totalScreenMs = total,
                    unlockCount = 0,
                    lateMs = 0L,
                    isStayUp = false,
                    latestLateTimeMs = 0L,
                    topApps = toTopItems(context, pkgMap, total, limit = 15),
                    lateApps = emptyList(),
                    hasFineEvents = false
                )
            )
        }
    }

    private data class RangeUsage(
        val totalMs: Long,
        val unlockCount: Int,
        val latestActiveMs: Long,
        val perPackageMs: Map<String, Long>
    )
}
