package com.nightguard.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nightguard.app.data.GuardConfig
import com.nightguard.app.data.TimeRules
import com.nightguard.app.service.GuardSnapshot
import com.nightguard.app.ui.components.AppIconAvatar
import com.nightguard.app.ui.components.AppLabelWithBadge
import com.nightguard.app.ui.components.GuardCard
import com.nightguard.app.ui.components.NumberPickerDialog
import com.nightguard.app.ui.components.QuickDurationChip
import com.nightguard.app.ui.components.SectionTitle
import com.nightguard.app.ui.components.StatusPill
import com.nightguard.app.ui.components.TimeOfDayPickerDialog
import com.nightguard.app.ui.theme.NgColors

@Composable
fun HomeScreen(
    snapshot: GuardSnapshot,
    nowMs: Long,
    onStartManualLockMinutes: (Int) -> Unit,
    onLockUntilMorning: () -> Unit,
    onOpenLockPanel: () -> Unit,
    onUpdateConfig: (GuardConfig) -> Unit,
    onGoStats: () -> Unit,
    onRegrantPermissions: () -> Unit
) {
    val active = snapshot.activeLock
    val health = snapshot.health
    val config = snapshot.config
    val moduleDisabled = health.moduleInstalled && !health.moduleEnabled

    var showCustomMinutes by remember { mutableStateOf(false) }
    var showSleepStartPicker by remember { mutableStateOf(false) }
    var showSleepEndPicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NgColors.BgObsidian),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "夜禁",
                        color = NgColors.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "睡眠守卫 · 屏幕自律",
                        color = NgColors.TextMuted,
                        fontSize = 12.sp
                    )
                }

                when {
                    active != null -> StatusPill("锁机中", NgColors.Amber, NgColors.AmberBg)
                    moduleDisabled -> StatusPill("模块已关闭", NgColors.SlateBlue, NgColors.SlateBlueBg)
                    !snapshot.hasCheckedRoot -> StatusPill("检测中", NgColors.TextSecondary, NgColors.SurfaceElevated)
                    health.rootGranted -> StatusPill("守护就绪", NgColors.Emerald, NgColors.EmeraldBg)
                    else -> StatusPill("未获 Root", NgColors.Coral, NgColors.CoralBg)
                }
            }
        }

        // Permission alert if missing (wait until first root check completes to avoid cold-start flash)
        if (snapshot.hasCheckedRoot && (!health.usageStatsGranted || !health.rootGranted)) {
            item {
                GuardCard(
                    containerColor = NgColors.CoralBg,
                    borderColor = NgColors.Coral.copy(alpha = 0.4f),
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = NgColors.Coral,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (!health.rootGranted) "未检测到 Root 授权，锁机暂不可用" else "缺少使用情况访问权限，无法统计时长",
                                color = NgColors.TextPrimary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRegrantPermissions,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NgColors.Coral,
                                contentColor = Color(0xFF2C0909)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("一键授权", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Hero Status Card
        item {
            when {
                active != null -> {
                    val rem = (active.endsAtMs - nowMs).coerceAtLeast(0L)
                    GuardCard(
                        containerColor = NgColors.AmberBg.copy(alpha = 0.72f),
                        borderColor = NgColors.Amber.copy(alpha = 0.42f),
                        contentPadding = 18.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = NgColors.Amber, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (active.isSleep) "夜间睡眠锁进行中" else "专注锁进行中",
                                    color = NgColors.Amber,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "至 ${TimeRules.formatEpochHm(active.endsAtMs)}",
                                color = NgColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = TimeRules.formatCountdownHms(rem),
                            color = NgColors.TextPrimary,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "非白名单应用已挂起，微信、支付宝、电话可正常使用",
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onOpenLockPanel,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NgColors.Amber,
                                contentColor = Color(0xFF1A1205)
                            )
                        ) {
                            Text("打开极简白名单桌面", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                moduleDisabled -> {
                    GuardCard(
                        containerColor = NgColors.SlateBlueBg,
                        borderColor = NgColors.SlateBlue.copy(alpha = 0.35f),
                        contentPadding = 18.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PauseCircleOutline, contentDescription = null, tint = NgColors.SlateBlue)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "模块已关闭 · 仅记录熬夜与时长",
                                color = NgColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "你在 KernelSU/Magisk 模块管理器中关闭了夜禁模块，强制挂起已暂停；屏幕时间与熬夜天数仍会照常记录。",
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }

                else -> {
                    val isStayUpTonight = snapshot.todayStat?.isStayUp == true
                    val lateMs = snapshot.todayStat?.lateMs ?: 0L
                    GuardCard(
                        containerColor = if (isStayUpTonight) NgColors.CoralBg.copy(alpha = 0.7f) else NgColors.EmeraldBg.copy(alpha = 0.55f),
                        borderColor = if (isStayUpTonight) NgColors.Coral.copy(alpha = 0.35f) else NgColors.Emerald.copy(alpha = 0.3f),
                        contentPadding = 18.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.NightlightRound,
                                    contentDescription = null,
                                    tint = if (isStayUpTonight) NgColors.Coral else NgColors.Emerald,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isStayUpTonight) "今晚已记熬夜" else "状态良好 · 未锁定",
                                    color = NgColors.TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "连续早睡 ${snapshot.summary.earlySleepStreak} 天",
                                color = NgColors.Emerald,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = when {
                                isStayUpTonight -> "凌晨 ${TimeRules.formatClockHm(config.stayUpStartMin)} 后已用 ${TimeRules.formatDurationCompact(lateMs)}（阈值 ${config.stayUpThresholdMin} 分钟）"
                                config.sleepEnabled -> "下次睡眠锁将于 ${TimeRules.formatClockHm(config.sleepStartMin)} 自动进入 · 提前 ${config.preLockWarnMinutes} 分钟提醒"
                                else -> "睡眠锁已关闭，你仍可随时手动开启定时专注锁"
                            },
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        // 3 KPI tiles
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricBox(
                    modifier = Modifier.weight(1f),
                    label = "今日亮屏",
                    value = TimeRules.formatDurationCompact(snapshot.todayStat?.totalScreenMs ?: 0L),
                    valueColor = NgColors.TextPrimary,
                    onClick = onGoStats
                )
                MetricBox(
                    modifier = Modifier.weight(1f),
                    label = "解锁次数",
                    value = "${snapshot.todayStat?.unlockCount ?: 0} 次",
                    valueColor = NgColors.TextPrimary,
                    onClick = onGoStats
                )
                MetricBox(
                    modifier = Modifier.weight(1f),
                    label = "本月熬夜",
                    value = "${snapshot.summary.monthStayUpDays} 天",
                    valueColor = if (snapshot.summary.monthStayUpDays > 0) NgColors.Coral else NgColors.Emerald,
                    onClick = onGoStats
                )
            }
        }

        // Quick Manual Focus Lock
        if (active == null) {
            item {
                SectionTitle(
                    title = "一键专注锁",
                    subtitle = if (moduleDisabled) "模块关闭时暂停" else "挂起非白名单应用"
                )
                Spacer(modifier = Modifier.height(8.dp))
                GuardCard(contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickDurationChip("30 分钟", Modifier.weight(1f)) { onStartManualLockMinutes(30) }
                        QuickDurationChip("1 小时", Modifier.weight(1f)) { onStartManualLockMinutes(60) }
                        QuickDurationChip("2 小时", Modifier.weight(1f)) { onStartManualLockMinutes(120) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickDurationChip(
                            label = "锁到明早 ${TimeRules.formatClockHm(config.sleepEndMin)}",
                            modifier = Modifier.weight(1.6f),
                            accent = NgColors.Emerald,
                            onClick = onLockUntilMorning
                        )
                        QuickDurationChip(
                            label = "自定义",
                            modifier = Modifier.weight(1f),
                            accent = NgColors.TextPrimary,
                            onClick = { showCustomMinutes = true }
                        )
                    }
                }
            }
        }

        // Sleep schedule card
        item {
            SectionTitle(title = "每日睡眠锁")
            Spacer(modifier = Modifier.height(8.dp))
            GuardCard(contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = NgColors.Amber, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "自动时间段锁定",
                                color = NgColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "熬夜判定：${TimeRules.formatClockHm(config.stayUpStartMin)} 后满 ${config.stayUpThresholdMin} 分钟",
                                color = NgColors.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Switch(
                        checked = config.sleepEnabled,
                        onCheckedChange = { onUpdateConfig(config.copy(sleepEnabled = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF1A1205),
                            checkedTrackColor = NgColors.Amber,
                            uncheckedTrackColor = NgColors.SurfaceElevated
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TimeSlotChip(
                        modifier = Modifier.weight(1f),
                        label = "开始锁定",
                        time = TimeRules.formatClockHm(config.sleepStartMin),
                        onClick = { showSleepStartPicker = true }
                    )
                    TimeSlotChip(
                        modifier = Modifier.weight(1f),
                        label = "自动解锁",
                        time = TimeRules.formatClockHm(config.sleepEndMin),
                        onClick = { showSleepEndPicker = true }
                    )
                }
            }
        }

        // Top 5 today apps preview
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onGoStats)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("今日使用排行", color = NgColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("全部统计", color = NgColors.TextMuted, fontSize = 12.sp)
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = NgColors.TextMuted, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            GuardCard(contentPadding = 14.dp) {
                val top = snapshot.todayStat?.topApps?.take(5).orEmpty()
                if (top.isEmpty()) {
                    Text(
                        text = if (health.usageStatsGranted) "暂无今日使用记录，稍后自动同步" else "授权使用情况权限后即可展示",
                        color = NgColors.TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        top.forEachIndexed { idx, app ->
                            key(app.packageName) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconAvatar(app.packageName, app.label, size = 36.dp, cornerRadius = 10.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppLabelWithBadge(
                                            packageName = app.packageName,
                                            label = app.label,
                                            color = NgColors.TextPrimary,
                                            fontSize = 14.sp,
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
                                        color = if (idx == 0) NgColors.Amber else NgColors.Emerald.copy(alpha = 0.8f),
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
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showCustomMinutes) {
        NumberPickerDialog(
            title = "自定义专注锁时长",
            unit = "分钟",
            initialValue = 45,
            minValue = 5,
            maxValue = 720,
            step = 5,
            onDismiss = { showCustomMinutes = false },
            onConfirm = { mins ->
                showCustomMinutes = false
                onStartManualLockMinutes(mins)
            }
        )
    }

    if (showSleepStartPicker) {
        TimeOfDayPickerDialog(
            title = "设定睡眠锁开始时间",
            initialMinOfDay = config.sleepStartMin,
            onDismiss = { showSleepStartPicker = false },
            onConfirm = { m ->
                showSleepStartPicker = false
                onUpdateConfig(config.copy(sleepStartMin = m))
            }
        )
    }

    if (showSleepEndPicker) {
        TimeOfDayPickerDialog(
            title = "设定睡眠锁结束时间",
            initialMinOfDay = config.sleepEndMin,
            onDismiss = { showSleepEndPicker = false },
            onConfirm = { m ->
                showSleepEndPicker = false
                onUpdateConfig(config.copy(sleepEndMin = m))
            }
        )
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GuardCard(
        modifier = modifier.clickable(onClick = onClick),
        contentPadding = 12.dp,
        cornerRadius = 16.dp
    ) {
        Text(text = label, color = NgColors.TextMuted, fontSize = 11.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TimeSlotChip(
    label: String,
    time: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(NgColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column {
            Text(text = label, color = NgColors.TextMuted, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = time,
                color = NgColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}
