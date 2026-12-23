package com.nightguard.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import com.nightguard.app.ui.theme.NgColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val iconCache = ConcurrentHashMap<String, ImageBitmap>()
private val installedCache = ConcurrentHashMap<String, Boolean>()

@Composable
fun rememberIsAppInstalled(packageName: String): Boolean? {
    val context = LocalContext.current
    var installed by remember(packageName) { mutableStateOf(installedCache[packageName]) }
    LaunchedEffect(packageName) {
        if (installed == null) {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    context.packageManager.getApplicationInfo(packageName, 0)
                    true
                }.getOrDefault(false).also { installedCache[packageName] = it }
            }
            installed = found
        }
    }
    return installed
}

@Composable
fun AppLabelWithBadge(
    packageName: String,
    label: String,
    modifier: Modifier = Modifier,
    color: Color = NgColors.TextPrimary,
    fontSize: androidx.compose.ui.unit.TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.Normal
) {
    val isInstalled = rememberIsAppInstalled(packageName)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (isInstalled == false) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(NgColors.SurfaceElevated)
                    .border(1.dp, NgColors.BorderSubtle, RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "已卸载",
                    color = NgColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun AppIconAvatar(
    packageName: String,
    label: String,
    size: Dp = 40.dp,
    cornerRadius: Dp = 12.dp
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(iconCache[packageName]) }
    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val d = context.packageManager.getApplicationIcon(packageName)
                    val px = 96
                    d.toBitmap(px, px).asImageBitmap().also { iconCache[packageName] = it }
                }.getOrNull()
            }
            bitmap = loaded
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(NgColors.SurfaceElevated)
                .border(1.dp, NgColors.BorderSubtle, shape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.take(1).uppercase(Locale.CHINA),
                color = NgColors.TextSecondary,
                fontSize = (size.value * 0.4f).sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun GuardCard(
    modifier: Modifier = Modifier,
    containerColor: Color = NgColors.SurfaceCard,
    borderColor: Color = NgColors.BorderSubtle,
    cornerRadius: Dp = 20.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = RoundedCornerShape(cornerRadius),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    textColor: Color,
    bgColor: Color,
    dotColor: Color = textColor,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionTitle(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = NgColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = NgColors.TextMuted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun TimeOfDayPickerDialog(
    title: String,
    initialMinOfDay: Int,
    minuteStep: Int = 5,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var hour by remember { mutableIntStateOf((initialMinOfDay / 60).coerceIn(0, 23)) }
    var minute by remember { mutableIntStateOf((initialMinOfDay % 60).coerceIn(0, 59)) }

    Dialog(onDismissRequest = onDismiss) {
        GuardCard(
            containerColor = NgColors.SurfaceElevated,
            borderColor = NgColors.BorderStrong,
            contentPadding = 20.dp
        ) {
            Text(
                text = title,
                color = NgColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NumberStepper(
                    label = "时",
                    valueText = String.format(Locale.CHINA, "%02d", hour),
                    onMinus = { hour = (hour + 23) % 24 },
                    onPlus = { hour = (hour + 1) % 24 }
                )
                Text(
                    text = ":",
                    color = NgColors.TextSecondary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                NumberStepper(
                    label = "分",
                    valueText = String.format(Locale.CHINA, "%02d", minute),
                    onMinus = { minute = (minute - minuteStep + 60) % 60 },
                    onPlus = { minute = (minute + minuteStep) % 60 }
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("取消", color = NgColors.TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(hour * 60 + minute) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NgColors.Amber,
                        contentColor = Color(0xFF1A1205)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("确定", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun NumberStepper(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onPlus,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(NgColors.SurfaceCard)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "增加", tint = NgColors.TextPrimary)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = valueText,
            color = NgColors.TextPrimary,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
        Text(text = label, color = NgColors.TextMuted, fontSize = 11.sp)
        Spacer(modifier = Modifier.height(8.dp))
        IconButton(
            onClick = onMinus,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(NgColors.SurfaceCard)
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "减少", tint = NgColors.TextPrimary)
        }
    }
}

@Composable
fun NumberPickerDialog(
    title: String,
    unit: String,
    initialValue: Int,
    minValue: Int,
    maxValue: Int,
    step: Int = 1,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var value by remember { mutableIntStateOf(initialValue.coerceIn(minValue, maxValue)) }
    Dialog(onDismissRequest = onDismiss) {
        GuardCard(
            containerColor = NgColors.SurfaceElevated,
            borderColor = NgColors.BorderStrong,
            contentPadding = 20.dp
        ) {
            Text(
                text = title,
                color = NgColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { value = (value - step).coerceAtLeast(minValue) },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(NgColors.SurfaceCard)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "减少", tint = NgColors.TextPrimary)
                }
                Spacer(modifier = Modifier.width(24.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$value",
                        color = NgColors.Amber,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                    Text(text = unit, color = NgColors.TextSecondary, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.width(24.dp))
                IconButton(
                    onClick = { value = (value + step).coerceAtMost(maxValue) },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(NgColors.SurfaceCard)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "增加", tint = NgColors.TextPrimary)
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("取消", color = NgColors.TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(value) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NgColors.Amber,
                        contentColor = Color(0xFF1A1205)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("确定", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun QuickDurationChip(
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = NgColors.Amber,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = NgColors.SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, NgColors.BorderSubtle)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
