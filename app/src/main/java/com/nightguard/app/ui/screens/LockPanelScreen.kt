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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nightguard.app.data.TimeRules
import com.nightguard.app.service.GuardSnapshot
import com.nightguard.app.ui.components.AppIconAvatar
import com.nightguard.app.ui.components.GuardCard
import com.nightguard.app.ui.components.StatusPill
import com.nightguard.app.ui.theme.NgColors
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun LockPanelScreen(
    snapshot: GuardSnapshot,
    nowMs: Long,
    onOpenDashboard: () -> Unit,
    onEmergencyUnlock: () -> Unit
) {
    val context = LocalContext.current
    val active = snapshot.activeLock
    var showEmergencyDialog by remember { mutableStateOf(false) }

    val zdt = remember(nowMs / 1000L) {
        Instant.ofEpochMilli(nowMs).atZone(TimeRules.zone())
    }
    val clockText = remember(zdt.hour, zdt.minute) {
        zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    val dateText = remember(zdt.toLocalDate()) {
        zdt.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA))
    }

    val whitelistedApps = remember(snapshot.installedApps, snapshot.userWhitelist) {
        snapshot.installedApps.filter { it.packageName in snapshot.userWhitelist }
            .sortedBy { orderPriority(it.packageName) }
    }

    val remainingMs = active?.let { (it.endsAtMs - nowMs).coerceAtLeast(0L) } ?: 0L
    val todayLateMs = snapshot.todayStat?.lateMs ?: 0L
    val isStayUp = snapshot.todayStat?.isStayUp == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NgColors.BgNightLock)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top subtle status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = if (active?.isSleep == true) "夜间睡眠锁" else "专注锁进行中",
                    textColor = NgColors.Amber,
                    bgColor = NgColors.AmberBg
                )
                StatusPill(
                    text = when {
                        isStayUp -> "今晚已记熬夜"
                        todayLateMs >= 60_000L -> "凌晨已用 ${todayLateMs / 60_000L} 分"
                        else -> "早睡守卫中"
                    },
                    textColor = if (isStayUp) NgColors.Coral else NgColors.Emerald,
                    bgColor = if (isStayUp) NgColors.CoralBg else NgColors.EmeraldBg
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Minimal Nokia-night style large clock
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = clockText,
                    color = NgColors.TextPrimary,
                    fontSize = 68.sp,
                    fontWeight = FontWeight.Light,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    letterSpacing = 2.sp
                )
                Text(
                    text = dateText,
                    color = NgColors.TextSecondary,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(NgColors.SurfaceCard)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = NgColors.Amber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (active != null) "距解锁 ${TimeRules.formatCountdownHms(remainingMs)}" else "未锁定",
                        color = NgColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "其余应用已系统级挂起 · 仅保留必要工具",
                    color = NgColors.TextMuted,
                    fontSize = 12.sp
                )
            }

            if (snapshot.activeLockWhitelistUsage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NgColors.SurfaceMuted)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "锁期已用", color = NgColors.TextMuted, fontSize = 12.sp)
                    snapshot.activeLockWhitelistUsage.take(3).forEach { item ->
                        Text(
                            text = "${item.label} ${TimeRules.formatDurationZh(item.durationMs)}",
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Minimalist 2-column whitelist launch grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(whitelistedApps, key = { it.packageName }) { app ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                val launch = context.packageManager.getLaunchIntentForPackage(app.packageName)
                                if (launch != null) {
                                    context.startActivity(launch)
                                }
                            },
                        color = NgColors.SurfaceCard,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, NgColors.BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconAvatar(
                                packageName = app.packageName,
                                label = app.label,
                                size = 38.dp,
                                cornerRadius = 11.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = app.label,
                                color = NgColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Bottom subtle controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenDashboard,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, NgColors.BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NgColors.TextSecondary)
                ) {
                    Icon(Icons.Rounded.Insights, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("数据概览", fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = { showEmergencyDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, NgColors.Coral.copy(alpha = 0.35f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NgColors.Coral.copy(alpha = 0.9f))
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("紧急解锁", fontSize = 13.sp)
                }
            }
        }
    }

    if (showEmergencyDialog) {
        val remainingToday = (snapshot.config.emergencyDailyLimit - snapshot.emergencyUsedToday).coerceAtLeast(0)
        EmergencyUnlockDialog(
            cooldownSeconds = snapshot.config.emergencyCooldownSec,
            remainingDailyQuota = remainingToday,
            dailyLimit = snapshot.config.emergencyDailyLimit,
            onDismiss = { showEmergencyDialog = false },
            onConfirmUnlock = {
                showEmergencyDialog = false
                onEmergencyUnlock()
            }
        )
    }
}

private fun orderPriority(pkg: String): Int = when (pkg) {
    "com.android.contacts" -> 0
    "com.android.mms" -> 1
    "com.tencent.mm" -> 2
    "com.eg.android.AlipayGphone" -> 3
    "com.android.deskclock" -> 4
    "com.miui.calculator" -> 5
    "com.android.settings" -> 6
    else -> 10
}

@Composable
fun EmergencyUnlockDialog(
    cooldownSeconds: Int,
    remainingDailyQuota: Int,
    dailyLimit: Int,
    onDismiss: () -> Unit,
    onConfirmUnlock: () -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(cooldownSeconds.coerceAtLeast(0)) }
    var tapStage by remember { mutableIntStateOf(0) } // 0 -> 1 -> 2 -> unlock

    LaunchedEffect(remainingDailyQuota) {
        if (remainingDailyQuota > 0) {
            while (secondsLeft > 0) {
                delay(1000L)
                secondsLeft--
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GuardCard(
            containerColor = NgColors.SurfaceElevated,
            borderColor = if (remainingDailyQuota > 0) NgColors.Coral.copy(alpha = 0.45f) else NgColors.BorderStrong,
            contentPadding = 22.dp
        ) {
            Text(
                text = "紧急解锁确认",
                color = NgColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "今日剩余紧急解锁次数：$remainingDailyQuota / $dailyLimit",
                color = if (remainingDailyQuota > 0) NgColors.TextSecondary else NgColors.Coral,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (remainingDailyQuota <= 0) {
                Text(
                    text = "今日 App 内紧急解锁次数已用完。\n如确有急事，可使用电脑双击 ADB 解锁脚本或在 KernelSU/Magisk 模块管理器中关闭夜禁模块。",
                    color = NgColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                Spacer(modifier = Modifier.height(18.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = NgColors.SurfaceCard, contentColor = NgColors.TextPrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("知道了，继续休息")
                    }
                }
            } else if (secondsLeft > 0) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = TimeRules.formatCountdownMs(secondsLeft * 1000L),
                        color = NgColors.Amber,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (cooldownSeconds <= 0) 1f
                            else ((cooldownSeconds - secondsLeft).toFloat() / cooldownSeconds).coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = NgColors.Amber,
                        trackColor = NgColors.SurfaceCard,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "先冷静等一下。只是手痒的话，现在放下手机最好。\n本次解锁将被记为 1 次「破戒」。",
                        color = NgColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = NgColors.EmeraldBg, contentColor = NgColors.Emerald),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("算了，继续睡")
                    }
                }
            } else {
                Text(
                    text = "冷却已结束。无需输入长文，连续点击 3 次确认即可解锁（将记入「破戒」统计）。",
                    color = NgColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", color = NgColors.Emerald)
                    }
                    Button(
                        onClick = {
                            if (tapStage >= 2) {
                                onConfirmUnlock()
                            } else {
                                tapStage++
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NgColors.Coral,
                            contentColor = Color(0xFF2B0808)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = when (tapStage) {
                                0 -> "确认解锁 (1/3)"
                                1 -> "真的要破戒 (2/3)"
                                else -> "立即解锁 (3/3)"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
