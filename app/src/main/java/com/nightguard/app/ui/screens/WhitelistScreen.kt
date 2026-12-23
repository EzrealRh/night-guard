package com.nightguard.app.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nightguard.app.data.InstalledAppInfo
import com.nightguard.app.service.GuardSnapshot
import com.nightguard.app.ui.components.AppIconAvatar
import com.nightguard.app.ui.components.GuardCard
import com.nightguard.app.ui.components.SectionTitle
import com.nightguard.app.ui.theme.NgColors

@Composable
fun WhitelistScreen(
    snapshot: GuardSnapshot,
    onToggleApp: (String, Boolean) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showSafetyDetails by remember { mutableStateOf(false) }
    val isLocked = snapshot.activeLock != null

    val filtered = remember(snapshot.installedApps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) snapshot.installedApps
        else snapshot.installedApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    val userAllowed = remember(filtered) { filtered.filter { it.isUserWhitelisted } }
    val protectedApps = remember(filtered) { filtered.filter { it.isSafetyProtected && !it.isUserWhitelisted } }
    val otherApps = remember(filtered) { filtered.filter { !it.isUserWhitelisted && !it.isSafetyProtected } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NgColors.BgObsidian)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "白名单",
            color = NgColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "锁定期内仅白名单应用可打开，其余全部挂起",
            color = NgColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (isLocked) {
            GuardCard(
                containerColor = NgColors.AmberBg.copy(alpha = 0.7f),
                borderColor = NgColors.Amber.copy(alpha = 0.4f),
                contentPadding = 12.dp,
                cornerRadius = 14.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = NgColors.Amber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "当前正在锁机：禁止新增白名单应用，解锁后再调整",
                        color = NgColors.Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜索应用名或包名", color = NgColors.TextMuted, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NgColors.TextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = NgColors.SurfaceCard,
                unfocusedContainerColor = NgColors.SurfaceCard,
                focusedBorderColor = NgColors.Amber,
                unfocusedBorderColor = NgColors.BorderSubtle,
                focusedTextColor = NgColors.TextPrimary,
                unfocusedTextColor = NgColors.TextPrimary
            )
        )

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Permanent safety protection collapsible card
            item {
                GuardCard(
                    modifier = Modifier.clickable { showSafetyDetails = !showSafetyDetails },
                    containerColor = NgColors.EmeraldBg.copy(alpha = 0.45f),
                    borderColor = NgColors.Emerald.copy(alpha = 0.3f),
                    contentPadding = 14.dp,
                    cornerRadius = 16.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = NgColors.Emerald, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "底层永久保护（${snapshot.safetyWhitelist.size} 项）",
                                    color = NgColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "桌面、输入法、电话底层、KernelSU 及夜禁自身",
                                    color = NgColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Icon(
                            if (showSafetyDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = NgColors.Emerald
                        )
                    }
                    if (showSafetyDetails) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val names = protectedApps.take(15).joinToString("、") { it.label }
                        Text(
                            text = if (names.isNotBlank()) "包含桌面启动应用：$names 等，以及电信/SystemUI/GMS/底层服务。"
                            else "已保护全部系统桌面、输入法、电信服务与 Root 管理器。",
                            color = NgColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            if (userAllowed.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionTitle(title = "已放行白名单", subtitle = "${userAllowed.size} 个")
                }
                items(userAllowed, key = { "wl_${it.packageName}" }, contentType = { "app_row" }) { app ->
                    AppToggleRow(
                        app = app,
                        checked = true,
                        enabled = true,
                        onCheckedChange = { onToggleApp(app.packageName, it) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionTitle(title = "锁期挂起应用", subtitle = "${otherApps.size} 个")
            }

            items(otherApps, key = { "ot_${it.packageName}" }, contentType = { "app_row" }) { app ->
                AppToggleRow(
                    app = app,
                    checked = false,
                    enabled = !isLocked,
                    onCheckedChange = { onToggleApp(app.packageName, it) }
                )
            }
        }
    }
}

@Composable
private fun AppToggleRow(
    app: InstalledAppInfo,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    GuardCard(contentPadding = 12.dp, cornerRadius = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconAvatar(app.packageName, app.label, size = 38.dp, cornerRadius = 10.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    color = if (enabled) NgColors.TextPrimary else NgColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    color = NgColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF042217),
                    checkedTrackColor = NgColors.Emerald,
                    uncheckedTrackColor = NgColors.SurfaceElevated
                )
            )
        }
    }
}
