package com.nightguard.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nightguard.app.data.DailyStatRecord
import com.nightguard.app.data.DisciplineLog
import com.nightguard.app.data.NightGuardDb
import com.nightguard.app.data.TimeRules
import com.nightguard.app.service.GuardSnapshot
import com.nightguard.app.ui.components.AppIconAvatar
import com.nightguard.app.ui.components.AppLabelWithBadge
import com.nightguard.app.ui.components.GuardCard
import com.nightguard.app.ui.components.SectionTitle
import com.nightguard.app.ui.components.StatusPill
import com.nightguard.app.ui.theme.NgColors
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun StatsScreen(snapshot: GuardSnapshot) {
    var tab by remember { mutableIntStateOf(0) } // 0=熬夜日历, 1=屏幕时间, 2=纪律记录

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NgColors.BgObsidian)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "统计",
            color = NgColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Segmented control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(NgColors.SurfaceCard)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("熬夜日历", "屏幕时间", "纪律记录").forEachIndexed { idx, label ->
                val selected = tab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) NgColors.SurfaceElevated else Color.Transparent)
                        .clickable { tab = idx }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) NgColors.Amber else NgColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        when (tab) {
            0 -> StayUpCalendarTab(snapshot)
            1 -> ScreenTimeTab(snapshot)
            else -> DisciplineLogTab(snapshot)
        }
    }
}

@Composable
private fun StayUpCalendarTab(snapshot: GuardSnapshot) {
    val todayStatDate = remember(snapshot.config.dayRolloverMin) {
        TimeRules.statDateFor(System.currentTimeMillis(), snapshot.config.dayRolloverMin)
    }
    var currentMonth by remember { mutableStateOf(YearMonth.from(todayStatDate)) }
    var selectedDate by remember { mutableStateOf(todayStatDate) }

    val statsByDate = remember(snapshot.allDailyStats) {
        snapshot.allDailyStats.associateBy { it.statDate }
    }
    val selectedRecord = statsByDate[selectedDate.toString()]

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Summary strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryTile("累计熬夜", "${snapshot.summary.totalStayUpDays} 天", NgColors.Coral, Modifier.weight(1f))
                SummaryTile("本月熬夜", "${snapshot.summary.monthStayUpDays} 天", NgColors.Amber, Modifier.weight(1f))
                SummaryTile("连续早睡", "${snapshot.summary.earlySleepStreak} 天", NgColors.Emerald, Modifier.weight(1f))
            }
        }

        // Month calendar
        item {
            GuardCard(contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月", tint = NgColors.TextSecondary)
                    }
                    Text(
                        text = "${currentMonth.year}年${currentMonth.monthValue}月",
                        color = NgColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月", tint = NgColors.TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Week header
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach { d ->
                        Text(
                            text = d,
                            modifier = Modifier.weight(1f),
                            color = NgColors.TextMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                val firstDay = currentMonth.atDay(1)
                val leadingEmpty = firstDay.dayOfWeek.value - 1 // Monday=1
                val daysInMonth = currentMonth.lengthOfMonth()
                val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in 0 until totalCells / 7) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (col in 0..6) {
                                val cellIdx = row * 7 + col
                                val dayNum = cellIdx - leadingEmpty + 1
                                if (dayNum !in 1..daysInMonth) {
                                    Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                } else {
                                    val date = currentMonth.atDay(dayNum)
                                    val rec = statsByDate[date.toString()]
                                    val isSelected = date == selectedDate
                                    val isFuture = date.isAfter(todayStatDate)
                                    val hasFine = rec?.hasFineEvents == true

                                    val isPendingToday = date == todayStatDate && rec?.isStayUp != true &&
                                        System.currentTimeMillis() < TimeRules.stayUpWindowBounds(
                                            date,
                                            snapshot.config.stayUpStartMin,
                                            snapshot.config.dayRolloverMin
                                        ).second
                                    val cellBg = when {
                                        isFuture || !hasFine -> NgColors.SurfaceElevated.copy(alpha = 0.45f)
                                        rec.isStayUp -> NgColors.CoralBg
                                        isPendingToday -> NgColors.SurfaceElevated
                                        else -> NgColors.EmeraldBg
                                    }
                                    val cellText = when {
                                        isFuture -> NgColors.TextMuted.copy(alpha = 0.45f)
                                        !hasFine -> NgColors.TextMuted
                                        rec.isStayUp -> NgColors.Coral
                                        isPendingToday -> NgColors.TextPrimary
                                        else -> NgColors.Emerald
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(cellBg)
                                            .then(
                                                if (isSelected) Modifier.border(1.5.dp, NgColors.Amber, RoundedCornerShape(10.dp))
                                                else Modifier
                                            )
                                            .clickable { selectedDate = date },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "$dayNum",
                                            color = cellText,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected || hasFine) FontWeight.SemiBold else FontWeight.Normal,
                                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)
                ) {
                    LegendDot(NgColors.Emerald, "早睡")
                    LegendDot(NgColors.Coral, "熬夜")
                    LegendDot(Color(0xFF475467), "无精细记录")
                }
            }
        }

        // Selected day details
        item {
            SectionTitle(
                title = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 夜间详情",
                subtitle = "统计区间 ${TimeRules.formatClockHm(snapshot.config.stayUpStartMin)}–${TimeRules.formatClockHm(snapshot.config.dayRolloverMin)}"
            )
            Spacer(modifier = Modifier.height(8.dp))
            GuardCard(contentPadding = 16.dp) {
                if (selectedRecord == null || !selectedRecord.hasFineEvents) {
                    Text(
                        text = if (selectedRecord != null) {
                            "该日仅有日汇总时长（${TimeRules.formatDurationCompact(selectedRecord.totalScreenMs)}），系统已清理凌晨明细。"
                        } else {
                            "该日暂无统计数据。"
                        },
                        color = NgColors.TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                } else {
                    val isSelectedPendingToday = selectedDate == todayStatDate && selectedRecord.isStayUp.not() &&
                        System.currentTimeMillis() < TimeRules.stayUpWindowBounds(
                            selectedDate,
                            snapshot.config.stayUpStartMin,
                            snapshot.config.dayRolloverMin
                        ).second
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = when {
                                selectedRecord.isStayUp -> "已记熬夜"
                                isSelectedPendingToday -> "今晚待判定"
                                else -> "早睡达标"
                            },
                            textColor = when {
                                selectedRecord.isStayUp -> NgColors.Coral
                                isSelectedPendingToday -> NgColors.TextSecondary
                                else -> NgColors.Emerald
                            },
                            bgColor = when {
                                selectedRecord.isStayUp -> NgColors.CoralBg
                                isSelectedPendingToday -> NgColors.SurfaceElevated
                                else -> NgColors.EmeraldBg
                            }
                        )
                        Text(
                            text = when {
                                selectedRecord.latestLateTimeMs > 0L -> "最晚活跃 ${TimeRules.formatEpochHm(selectedRecord.latestLateTimeMs)}"
                                isSelectedPendingToday -> "${TimeRules.formatClockHm(snapshot.config.stayUpStartMin)} 后开始统计"
                                else -> "凌晨未亮屏玩手机"
                            },
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "凌晨累计使用：${TimeRules.formatDurationCompact(selectedRecord.lateMs)} · 当天总时长：${TimeRules.formatDurationCompact(selectedRecord.totalScreenMs)}",
                        color = NgColors.TextPrimary,
                        fontSize = 13.sp
                    )
                    if (selectedRecord.lateApps.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("熬夜时段主要应用", color = NgColors.TextMuted, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            selectedRecord.lateApps.take(5).forEach { app ->
                                key(app.packageName) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconAvatar(app.packageName, app.label, size = 28.dp, cornerRadius = 8.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    AppLabelWithBadge(
                                        packageName = app.packageName,
                                        label = app.label,
                                        color = NgColors.TextPrimary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = TimeRules.formatDurationZh(app.durationMs),
                                        color = NgColors.Coral,
                                        fontSize = 13.sp,
                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                    )
                                }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenTimeTab(snapshot: GuardSnapshot) {
    var rangeDays by remember { mutableIntStateOf(7) } // 7 or 30
    val todayDate = remember(snapshot.config.dayRolloverMin) {
        TimeRules.statDateFor(System.currentTimeMillis(), snapshot.config.dayRolloverMin)
    }
    val statsByDate = remember(snapshot.allDailyStats) {
        snapshot.allDailyStats.associateBy { it.statDate }
    }
    val series = remember(rangeDays, todayDate, statsByDate) {
        (rangeDays - 1 downTo 0).map { offset ->
            val d = todayDate.minusDays(offset.toLong())
            d to statsByDate[d.toString()]
        }
    }
    var selectedIdx by remember(rangeDays, todayDate) { mutableIntStateOf(series.lastIndex.coerceAtLeast(0)) }
    val selectedPair = series.getOrNull(selectedIdx.coerceIn(0, (series.size - 1).coerceAtLeast(0)))
    val selectedRec = selectedPair?.second
    val maxMs = (series.maxOfOrNull { it.second?.totalScreenMs ?: 0L } ?: 0L).coerceAtLeast(3600_000L)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GuardCard(contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = selectedPair?.first?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "今日",
                            color = NgColors.TextMuted,
                            fontSize = 12.sp
                        )
                        Text(
                            text = TimeRules.formatDurationCompact(selectedRec?.totalScreenMs ?: 0L),
                            color = NgColors.TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(NgColors.SurfaceElevated)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf(7 to "7天", 30 to "30天").forEach { (days, label) ->
                            val active = rangeDays == days
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) NgColors.AmberBg else Color.Transparent)
                                    .clickable { rangeDays = days }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) NgColors.Amber else NgColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Interactive bar row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (rangeDays == 7) 10.dp else 3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    series.forEachIndexed { idx, (date, rec) ->
                        val ratio = ((rec?.totalScreenMs ?: 0L).toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                        val isSel = idx == selectedIdx
                        val barColor = when {
                            isSel -> NgColors.Amber
                            rec?.isStayUp == true -> NgColors.Coral.copy(alpha = 0.72f)
                            (rec?.totalScreenMs ?: 0L) > 0L -> NgColors.Emerald.copy(alpha = 0.62f)
                            else -> NgColors.SurfaceElevated
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedIdx = idx },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((96f * maxOf(ratio, 0.05f)).dp)
                                    .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                    .background(barColor)
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            val showLabel = rangeDays == 7 || idx % 6 == 0 || idx == series.lastIndex
                            Text(
                                text = if (showLabel) "${date.dayOfMonth}" else "",
                                color = if (isSel) NgColors.Amber else NgColors.TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "解锁 ${selectedRec?.unlockCount ?: 0} 次 · 凌晨使用 ${TimeRules.formatDurationCompact(selectedRec?.lateMs ?: 0L)} · 点击柱子切换日期",
                    color = NgColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        item {
            SectionTitle(title = "应用使用排行", subtitle = "共 ${selectedRec?.topApps?.size ?: 0} 个")
        }

        val apps = selectedRec?.topApps.orEmpty()
        if (apps.isEmpty()) {
            item {
                GuardCard(contentPadding = 16.dp) {
                    Text("该日暂无应用时长数据。", color = NgColors.TextMuted, fontSize = 13.sp)
                }
            }
        } else {
            items(apps, key = { "${selectedPair?.first}_${it.packageName}" }) { app ->
                GuardCard(contentPadding = 12.dp, cornerRadius = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconAvatar(app.packageName, app.label, size = 38.dp, cornerRadius = 11.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AppLabelWithBadge(
                                    packageName = app.packageName,
                                    label = app.label,
                                    color = NgColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = TimeRules.formatDurationZh(app.durationMs),
                                    color = NgColors.TextSecondary,
                                    fontSize = 13.sp,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { app.percentage.coerceIn(0.03f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(99.dp)),
                                color = NgColors.Amber.copy(alpha = 0.85f),
                                trackColor = NgColors.SurfaceElevated,
                                gapSize = 0.dp,
                                drawStopIndicator = {}
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisciplineLogTab(snapshot: GuardSnapshot) {
    val summary = snapshot.summary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GuardCard(contentPadding = 18.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasLockRecords = (summary.completedLocks + summary.brokenLocks) > 0
                    Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(
                                color = NgColors.SurfaceElevated,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = stroke
                            )
                            if (hasLockRecords) {
                                val sweep = 360f * (summary.lockCompletionRate / 100f)
                                drawArc(
                                    color = if (summary.lockCompletionRate >= 80) NgColors.Emerald else NgColors.Amber,
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    style = stroke
                                )
                            }
                        }
                        Text(
                            text = if (hasLockRecords) "${summary.lockCompletionRate}%" else "—",
                            color = if (hasLockRecords) NgColors.TextPrimary else NgColors.TextMuted,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                    Spacer(modifier = Modifier.width(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("锁机完成率", color = NgColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "按时完成 ${summary.completedLocks} 次 · 中途解除/破戒 ${summary.brokenLocks} 次",
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "关闭模块或电脑解锁也会记入日志",
                            color = NgColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        item {
            SectionTitle(title = "最近记录", subtitle = "${snapshot.recentLogs.size} 条")
        }

        if (snapshot.recentLogs.isEmpty()) {
            item {
                GuardCard(contentPadding = 16.dp) {
                    Text(
                        text = "还没有锁机或解锁记录。今晚进入睡眠锁或手动开启专注锁后，这里会自动留痕。",
                        color = NgColors.TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        } else {
            items(snapshot.recentLogs, key = { it.id }) { log ->
                DisciplineLogCard(log)
            }
        }
    }
}

@Composable
private fun DisciplineLogCard(log: DisciplineLog) {
    val (badgeText, badgeColor, badgeBg) = when (log.eventType) {
        NightGuardDb.EVENT_LOCK_COMPLETED -> Triple("按时完成", NgColors.Emerald, NgColors.EmeraldBg)
        NightGuardDb.EVENT_LOCK_STARTED -> Triple("已进锁", NgColors.Amber, NgColors.AmberBg)
        NightGuardDb.EVENT_EMERGENCY_UNLOCK -> Triple("紧急破戒", NgColors.Coral, NgColors.CoralBg)
        NightGuardDb.EVENT_PC_ADB_UNLOCK -> Triple("电脑解锁", NgColors.Amber, NgColors.AmberBg)
        NightGuardDb.EVENT_MODULE_DISABLED -> Triple("模块关闭", NgColors.SlateBlue, NgColors.SlateBlueBg)
        NightGuardDb.EVENT_MODULE_ENABLED -> Triple("模块启用", NgColors.Emerald, NgColors.EmeraldBg)
        else -> Triple(log.eventType, NgColors.TextSecondary, NgColors.SurfaceElevated)
    }

    GuardCard(contentPadding = 14.dp, cornerRadius = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(badgeText, badgeColor, badgeBg)
            Text(
                text = TimeRules.formatEpochMdHm(log.timestampMs),
                color = NgColors.TextMuted,
                fontSize = 11.sp,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
        if (log.detail.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = log.detail, color = NgColors.TextPrimary, fontSize = 13.sp)
        }
        if (log.durationSec > 0L) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "持续时长：${TimeRules.formatDurationCompact(log.durationSec * 1000L)}",
                color = NgColors.TextMuted,
                fontSize = 12.sp
            )
        }
        if (log.whitelistApps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "期间白名单使用：" + log.whitelistApps.take(4).joinToString(" · ") {
                    "${it.label} ${TimeRules.formatDurationZh(it.durationMs)}"
                },
                color = NgColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun SummaryTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    GuardCard(modifier = modifier, contentPadding = 12.dp, cornerRadius = 16.dp) {
        Text(text = label, color = NgColors.TextMuted, fontSize = 11.sp)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            color = color,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, color = NgColors.TextSecondary, fontSize = 11.sp)
    }
}
