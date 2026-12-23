package com.nightguard.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SleepWindowBounds(
    val startMs: Long,
    val endMs: Long,
    val windowKey: String
)

object TimeRules {
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val hmFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val mdFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)

    fun zone(): ZoneId = ZoneId.systemDefault()

    fun statDateFor(epochMs: Long, rolloverMin: Int): LocalDate {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zone())
        val minOfDay = zdt.hour * 60 + zdt.minute
        return if (minOfDay < rolloverMin) zdt.toLocalDate().minusDays(1) else zdt.toLocalDate()
    }

    fun statDateString(epochMs: Long, rolloverMin: Int): String =
        statDateFor(epochMs, rolloverMin).format(dateFormatter)

    fun statDayBounds(statDate: LocalDate, rolloverMin: Int): Pair<Long, Long> {
        val z = zone()
        val start = statDate.atTime(rolloverMin / 60, rolloverMin % 60).atZone(z).toInstant().toEpochMilli()
        val end = statDate.plusDays(1).atTime(rolloverMin / 60, rolloverMin % 60).atZone(z).toInstant().toEpochMilli()
        return start to end
    }

    fun stayUpWindowBounds(statDate: LocalDate, stayUpStartMin: Int, rolloverMin: Int): Pair<Long, Long> {
        val z = zone()
        val endDay = statDate.plusDays(1)
        val startDay = if (stayUpStartMin < rolloverMin) endDay else statDate
        val start = startDay.atTime(stayUpStartMin / 60, stayUpStartMin % 60).atZone(z).toInstant().toEpochMilli()
        val end = endDay.atTime(rolloverMin / 60, rolloverMin % 60).atZone(z).toInstant().toEpochMilli()
        return start to end
    }

    fun currentSleepWindow(nowMs: Long, startMin: Int, endMin: Int): SleepWindowBounds? {
        if (startMin == endMin) return null
        val z = zone()
        val nowZdt = Instant.ofEpochMilli(nowMs).atZone(z)
        val today = nowZdt.toLocalDate()
        val curMin = nowZdt.hour * 60 + nowZdt.minute

        val (startDate, endDate) = if (startMin > endMin) {
            // Cross-midnight window e.g. 23:30 -> 07:00
            when {
                curMin >= startMin -> today to today.plusDays(1)
                curMin < endMin -> today.minusDays(1) to today
                else -> return null
            }
        } else {
            // Same-day window e.g. 13:00 -> 15:00
            if (curMin in startMin until endMin) today to today else return null
        }

        val startMs = startDate.atTime(startMin / 60, startMin % 60).atZone(z).toInstant().toEpochMilli()
        val endMs = endDate.atTime(endMin / 60, endMin % 60).atZone(z).toInstant().toEpochMilli()
        return SleepWindowBounds(startMs, endMs, startDate.format(dateFormatter))
    }

    fun nextOccurrenceMs(nowMs: Long, minOfDay: Int): Long {
        val z = zone()
        val nowZdt = Instant.ofEpochMilli(nowMs).atZone(z)
        var candidate = nowZdt.toLocalDate().atTime(minOfDay / 60, minOfDay % 60).atZone(z)
        if (!candidate.toInstant().toEpochMilli().let { it > nowMs + 1000L }) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }

    fun nextSleepWindowEndMs(nowMs: Long, endMin: Int): Long = nextOccurrenceMs(nowMs, endMin)

    fun formatClockHm(minOfDay: Int): String {
        val normalized = ((minOfDay % 1440) + 1440) % 1440
        return LocalTime.of(normalized / 60, normalized % 60).format(hmFormatter)
    }

    fun formatEpochHm(epochMs: Long): String {
        if (epochMs <= 0L) return "--:--"
        return Instant.ofEpochMilli(epochMs).atZone(zone()).format(hmFormatter)
    }

    fun formatEpochMdHm(epochMs: Long): String {
        if (epochMs <= 0L) return "--"
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zone())
        return "${zdt.format(mdFormatter)} ${zdt.format(hmFormatter)}"
    }

    fun formatDateMd(statDate: String): String {
        return runCatching { LocalDate.parse(statDate).format(mdFormatter) }.getOrDefault(statDate)
    }

    fun formatDurationCompact(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        return when {
            hours > 0 && mins > 0 -> "${hours}小时${mins}分"
            hours > 0 -> "${hours}小时"
            mins > 0 -> "${mins}分"
            ms >= 10_000L -> "<1分"
            else -> "0分"
        }
    }

    fun formatDurationZh(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        return when {
            hours > 0 && mins > 0 -> "${hours}小时${mins}分"
            hours > 0 -> "${hours}小时"
            mins > 0 -> "${mins}分"
            ms > 0L -> "<1分"
            else -> "0分"
        }
    }

    fun formatCountdownHms(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.CHINA, "%02d:%02d:%02d", h, m, s)
    }

    fun formatCountdownMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return String.format(Locale.CHINA, "%02d:%02d", m, s)
    }
}
