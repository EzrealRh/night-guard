package com.nightguard.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nightguard.app.data.TimeRules
import com.nightguard.app.service.NightGuardService
import com.nightguard.app.ui.screens.HomeScreen
import com.nightguard.app.ui.screens.LockPanelScreen
import com.nightguard.app.ui.screens.SettingsScreen
import com.nightguard.app.ui.screens.StatsScreen
import com.nightguard.app.ui.screens.WhitelistScreen
import com.nightguard.app.ui.theme.NgColors
import com.nightguard.app.ui.theme.NightGuardTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val launchLockPanelSignal = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_LAUNCH_LOCK_PANEL, false) == true) {
            launchLockPanelSignal.value = true
        }
        if (!NightGuardService.isRunning) {
            runCatching {
                ContextCompat.startForegroundService(this, Intent(this, NightGuardService::class.java))
            }
        }

        val controller = NightGuardApp.controller(this)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    NightGuardTheme {
                        NightGuardRoot(
                            controller = controller,
                            lockPanelRequest = launchLockPanelSignal.value,
                            onLockPanelRequestConsumed = { launchLockPanelSignal.value = false }
                        )
                    }
                }
            }
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_LAUNCH_LOCK_PANEL, false)) {
            launchLockPanelSignal.value = true
        }
    }

    companion object {
        const val EXTRA_LAUNCH_LOCK_PANEL = "launch_lock_panel"
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
private fun NightGuardRoot(
    controller: com.nightguard.app.service.GuardController,
    lockPanelRequest: Boolean,
    onLockPanelRequestConsumed: () -> Unit
) {
    val snapshot by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableIntStateOf(0) }
    var showLockPanel by remember { mutableStateOf(snapshot.activeLock != null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        controller.initializeAndRefresh(includeApps = true, syncUsage = true)
    }

    LaunchedEffect(lockPanelRequest) {
        if (lockPanelRequest) {
            showLockPanel = true
            onLockPanelRequestConsumed()
            controller.initializeAndRefresh(includeApps = true, syncUsage = true)
        }
    }

    // If lock ends automatically while viewing LockPanel, return gracefully to Home
    LaunchedEffect(snapshot.activeLock) {
        if (snapshot.activeLock == null && showLockPanel) {
            showLockPanel = false
        }
    }

    // Tick every 1s ONLY while a lock is actively running (avoids constant recomposition when idle)
    val isLockedNow = snapshot.activeLock != null
    LaunchedEffect(isLockedNow) {
        if (!isLockedNow) {
            nowMs = System.currentTimeMillis()
            return@LaunchedEffect
        }
        while (true) {
            val now = System.currentTimeMillis()
            nowMs = now
            val active = controller.state.value.activeLock
            if (active != null && now >= active.endsAtMs) {
                controller.initializeAndRefresh(includeApps = false, syncUsage = true)
            }
            delay(1000L)
        }
    }

    // Auto-dismiss status banner after 3.5s
    LaunchedEffect(snapshot.statusBanner) {
        if (snapshot.statusBanner != null) {
            delay(3500L)
            controller.clearBanner()
        }
    }

    val tabs = remember {
        listOf(
            NavTab("概览", Icons.Rounded.Home),
            NavTab("统计", Icons.Rounded.BarChart),
            NavTab("白名单", Icons.Rounded.Checklist),
            NavTab("设置", Icons.Rounded.Settings)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (showLockPanel) NgColors.BgNightLock else NgColors.BgObsidian)
            .systemBarsPadding()
    ) {
        if (showLockPanel && snapshot.activeLock != null) {
            LockPanelScreen(
                snapshot = snapshot,
                nowMs = nowMs,
                onOpenDashboard = { showLockPanel = false },
                onEmergencyUnlock = {
                    scope.launch {
                        val (ok, _) = controller.performEmergencyUnlock()
                        if (ok) showLockPanel = false
                    }
                }
            )
        } else {
            Scaffold(
                containerColor = NgColors.BgObsidian,
                bottomBar = {
                    Column(modifier = Modifier.background(NgColors.SurfaceCard)) {
                        HorizontalDivider(color = NgColors.BorderSubtle, thickness = 1.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            tabs.forEachIndexed { idx, tab ->
                                val selected = currentTab == idx
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            currentTab = idx
                                            if (idx == 1) {
                                                scope.launch {
                                                    controller.initializeAndRefresh(
                                                        includeApps = false,
                                                        syncUsage = true
                                                    )
                                                }
                                            }
                                        }
                                        .padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) NgColors.Amber else NgColors.TextMuted,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = tab.label,
                                        color = if (selected) NgColors.Amber else NgColors.TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (currentTab) {
                        0 -> HomeScreen(
                            snapshot = snapshot,
                            nowMs = nowMs,
                            onStartManualLockMinutes = { mins ->
                                scope.launch {
                                    val ok = controller.startManualLock(mins)
                                    if (ok) showLockPanel = true
                                }
                            },
                            onLockUntilMorning = {
                                scope.launch {
                                    val endMs = TimeRules.nextSleepWindowEndMs(
                                        System.currentTimeMillis(),
                                        snapshot.config.sleepEndMin
                                    )
                                    val ok = controller.startManualLockUntil(endMs)
                                    if (ok) showLockPanel = true
                                }
                            },
                            onOpenLockPanel = { showLockPanel = true },
                            onUpdateConfig = { cfg -> scope.launch { controller.updateConfig(cfg) } },
                            onGoStats = {
                                currentTab = 1
                                scope.launch { controller.initializeAndRefresh(includeApps = false, syncUsage = true) }
                            },
                            onRegrantPermissions = { scope.launch { controller.requestRegrantPermissions() } }
                        )

                        1 -> StatsScreen(snapshot = snapshot)

                        2 -> WhitelistScreen(
                            snapshot = snapshot,
                            onToggleApp = { pkg, allowed ->
                                scope.launch { controller.toggleWhitelistPackage(pkg, allowed) }
                            }
                        )

                        else -> SettingsScreen(
                            snapshot = snapshot,
                            onUpdateConfig = { cfg -> scope.launch { controller.updateConfig(cfg) } },
                            onRegrantPermissions = { scope.launch { controller.requestRegrantPermissions() } },
                            onForceUnsuspendCheck = { scope.launch { controller.forceUnsuspendCheck() } }
                        )
                    }
                }
            }
        }

        // Top floating status banner toast
        val banner = snapshot.statusBanner
        if (!banner.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .clickable { controller.clearBanner() },
                color = NgColors.SurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = banner,
                    color = NgColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}
