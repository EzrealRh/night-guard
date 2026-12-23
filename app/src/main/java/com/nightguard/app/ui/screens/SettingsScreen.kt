package com.nightguard.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nightguard.app.data.GuardConfig
import com.nightguard.app.data.TimeRules
import com.nightguard.app.service.GuardSnapshot
import com.nightguard.app.ui.components.GuardCard
import com.nightguard.app.ui.components.NumberPickerDialog
import com.nightguard.app.ui.components.SectionTitle
import com.nightguard.app.ui.components.StatusPill
import com.nightguard.app.ui.components.TimeOfDayPickerDialog
import com.nightguard.app.ui.theme.NgColors

private enum class SettingsPicker {
    NONE, SLEEP_START, SLEEP_END, PRE_WARN_MIN, STAY_UP_START, STAY_UP_THRESHOLD, ROLLOVER
}

@Composable
fun SettingsScreen(
    snapshot: GuardSnapshot,
    onUpdateConfig: (GuardConfig) -> Unit,
    onRegrantPermissions: () -> Unit,
    onForceUnsuspendCheck: () -> Unit
) {
    val cfg = snapshot.config
    val health = snapshot.health
    var picker by remember { mutableStateOf(SettingsPicker.NONE) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NgColors.BgObsidian),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "设置",
                color = NgColors.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Sleep lock schedule
        item {
            SectionTitle(title = "睡眠锁规则")
            Spacer(modifier = Modifier.height(6.dp))
            GuardCard(contentPadding = 16.dp) {
                SwitchRow(
                    title = "启用定时睡眠锁",
                    subtitle = "到点自动挂起非白名单应用",
                    checked = cfg.sleepEnabled,
                    onCheckedChange = { onUpdateConfig(cfg.copy(sleepEnabled = it)) }
                )
                RowDivider()
                ValueRow("开始时间", TimeRules.formatClockHm(cfg.sleepStartMin)) { picker = SettingsPicker.SLEEP_START }
                RowDivider()
                ValueRow("结束时间", TimeRules.formatClockHm(cfg.sleepEndMin)) { picker = SettingsPicker.SLEEP_END }
                RowDivider()
                SwitchRow(
                    title = "锁前预警通知",
                    subtitle = "提前 ${cfg.preLockWarnMinutes} 分钟提醒收尾",
                    checked = cfg.preLockWarnEnabled,
                    onCheckedChange = { onUpdateConfig(cfg.copy(preLockWarnEnabled = it)) }
                )
                RowDivider()
                ValueRow("预警提前量", "${cfg.preLockWarnMinutes} 分钟") { picker = SettingsPicker.PRE_WARN_MIN }
            }
        }

        // Stay-up-late rules
        item {
            SectionTitle(title = "熬夜判定规则")
            Spacer(modifier = Modifier.height(6.dp))
            GuardCard(contentPadding = 16.dp) {
                ValueRow("熬夜开始时间", TimeRules.formatClockHm(cfg.stayUpStartMin)) { picker = SettingsPicker.STAY_UP_START }
                RowDivider()
                ValueRow("判定阈值", "≥ ${cfg.stayUpThresholdMin} 分钟") { picker = SettingsPicker.STAY_UP_THRESHOLD }
                RowDivider()
                ValueRow("每日统计切点", TimeRules.formatClockHm(cfg.dayRolloverMin)) { picker = SettingsPicker.ROLLOVER }
                RowDivider()
                SwitchRow(
                    title = "熬夜提醒通知",
                    subtitle = "过了 ${TimeRules.formatClockHm(cfg.stayUpStartMin)} 仍在亮屏时提醒",
                    checked = cfg.stayUpAlertEnabled,
                    onCheckedChange = { onUpdateConfig(cfg.copy(stayUpAlertEnabled = it)) }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "注：排除电话通话和闹钟；微信、支付宝刷久了同样计入熬夜。",
                    color = NgColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        // System & Module health
        item {
            SectionTitle(title = "系统与模块状态")
            Spacer(modifier = Modifier.height(6.dp))
            GuardCard(contentPadding = 16.dp) {
                HealthRow("Root 权限", health.rootGranted, if (health.rootGranted) "已授权" else "未授权")
                RowDivider()
                HealthRow(
                    "KernelSU/Magisk 模块",
                    health.moduleInstalled && health.moduleEnabled,
                    when {
                        !health.moduleInstalled -> "未安装"
                        health.moduleEnabled -> "运行中 ${health.moduleVersion}"
                        else -> "已关闭（仅统计）"
                    }
                )
                RowDivider()
                HealthRow("守护进程心跳", health.daemonAlive, if (health.daemonAlive) "在线" else "未运行")
                RowDivider()
                HealthRow("使用情况访问", health.usageStatsGranted, if (health.usageStatsGranted) "已授权" else "缺失")
                RowDivider()
                HealthRow("通知权限", health.notificationGranted, if (health.notificationGranted) "已授权" else "缺失")
                RowDivider()
                HealthRow("电池优化白名单", health.batteryUnrestricted, if (health.batteryUnrestricted) "已豁免" else "受限")
                RowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("当前记录的挂起应用", color = NgColors.TextPrimary, fontSize = 14.sp)
                    Text("${health.suspendedCount} 个", color = NgColors.TextSecondary, fontSize = 13.sp, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRegrantPermissions,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NgColors.Amber, contentColor = Color(0xFF1A1205))
                    ) {
                        Text("一键修复授权", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onForceUnsuspendCheck,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NgColors.BorderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NgColors.TextPrimary)
                    ) {
                        Text("检查残留挂起", fontSize = 12.sp)
                    }
                }
            }
        }

        // Escape hatch guide
        item {
            SectionTitle(title = "三重解锁说明")
            Spacer(modifier = Modifier.height(6.dp))
            GuardCard(contentPadding = 16.dp) {
                Text(
                    text = "1. App 内紧急解锁：冷却 ${cfg.emergencyCooldownSec / 60} 分钟 + 连点 3 次确认（无需输入长文），每日限 ${cfg.emergencyDailyLimit} 次，记为破戒。\n" +
                        "2. 电脑双击脚本：运行 pc-tools/一键解锁夜禁.bat，通过 ADB 一键解封并记为电脑解锁。\n" +
                        "3. 模块管理器开关：在 KernelSU / MMRL 里关闭「夜禁 NightGuard」模块即可停止强制锁并自动恢复所有应用；熬夜与屏幕时间仍会照常记录。",
                    color = NgColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 20.sp
                )
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }

    when (picker) {
        SettingsPicker.SLEEP_START -> TimeOfDayPickerDialog(
            title = "睡眠锁开始时间",
            initialMinOfDay = cfg.sleepStartMin,
            onDismiss = { picker = SettingsPicker.NONE },
            onConfirm = { m ->
                picker = SettingsPicker.NONE
                onUpdateConfig(cfg.copy(sleepStartMin = m))
            }
        )

        SettingsPicker.SLEEP_END -> TimeOfDayPickerDialog(
            title = "睡眠锁结束时间",
            initialMinOfDay = cfg.sleepEndMin,
            onDismiss = { picker = SettingsPicker.NONE },
            onConfirm = { m ->
                picker = SettingsPicker.NONE
                onUpdateConfig(cfg.copy(sleepEndMin = m))
            }
        )

        SettingsPicker.PRE_WARN_MIN -> NumberPickerDialog(
            title = "锁前预警提前量",
            unit = "分钟",
            initialValue = cfg.preLockWarnMinutes,
            minValue = 5,
            maxValue = 60,
            step = 5,
            onDismiss = { picker = SettingsPicker.NONE },
            onConfirm = { m ->
                picker = SettingsPicker.NONE
                onUpdateConfig(cfg.copy(preLockWarnMinutes = m))
            }
        )

        SettingsPicker.STAY_UP_START -> TimeOfDayPickerDialog(
            title = "熬夜开始时间",
            initialMinOfDay = cfg.stayUpStartMin,
            onDismiss = { picker = SettingsPicker.NONE },
            onConfirm = { m ->
                picker = SettingsPicker.NONE
                onUpdateConfig(cfg.copy(stayUpStartMin = m))
            }
        )

        SettingsPicker.STAY_UP_THRESHOLD -> NumberPickerDialog(
            title = "熬夜判定阈值",
            unit = "分钟",
            initialValue = cfg.stayUpThresholdMin,
            minValue = 1,
            maxValue = 60,
            step = 1,
            onDismiss = { picker = SettingsPicker.NONE },
            onConfirm = { m ->
                picker = SettingsPicker.NONE
                onUpdateConfig(cfg.copy(stayUpThresholdMin = m))
            }
        )

        SettingsPicker.ROLLOVER -> TimeOfDayPickerDialog(
            title = "每日统计切点",
            initialMinOfDay = cfg.dayRolloverMin,
            minuteStep = 30,
            onDismiss = { picker = SettingsPicker.NONE },
            onConfirm = { m ->
                picker = SettingsPicker.NONE
                onUpdateConfig(cfg.copy(dayRolloverMin = m))
            }
        )

        SettingsPicker.NONE -> Unit
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = NgColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = NgColors.TextMuted, fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF1A1205),
                checkedTrackColor = NgColors.Amber,
                uncheckedTrackColor = NgColors.SurfaceElevated
            )
        )
    }
}

@Composable
private fun ValueRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, color = NgColors.TextPrimary, fontSize = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = value, color = NgColors.Amber, fontSize = 14.sp, fontWeight = FontWeight.Medium, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = NgColors.TextMuted)
        }
    }
}

@Composable
private fun HealthRow(title: String, ok: Boolean, statusText: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, color = NgColors.TextPrimary, fontSize = 14.sp)
        StatusPill(
            text = statusText,
            textColor = if (ok) NgColors.Emerald else NgColors.SlateBlue,
            bgColor = if (ok) NgColors.EmeraldBg else NgColors.SlateBlueBg
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = NgColors.BorderSubtle.copy(alpha = 0.7f), thickness = 1.dp)
}
