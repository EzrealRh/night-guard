package com.nightguard.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nightguard.app.MainActivity
import com.nightguard.app.R

object NotificationHelper {
    const val CHANNEL_MONITOR = "nightguard_monitor"
    const val CHANNEL_ALERTS = "nightguard_alerts"
    const val NOTIF_ID_SERVICE = 1001
    const val NOTIF_ID_PRE_WARN = 1002
    const val NOTIF_ID_STAY_UP = 1003
    const val NOTIF_ID_LOCK = 1004

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val monitor = NotificationChannel(
            CHANNEL_MONITOR,
            "夜禁后台守护",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "保持屏幕时间与熬夜统计持续运行"
            setShowBadge(false)
        }
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "睡眠锁与熬夜提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "锁前 10 分钟预警、进锁提醒与熬夜提醒"
            enableVibration(true)
        }
        nm.createNotificationChannel(monitor)
        nm.createNotificationChannel(alerts)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun openAppIntent(context: Context, launchLockPanel: Boolean = false): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_LAUNCH_LOCK_PANEL, launchLockPanel)
        }
        return PendingIntent.getActivity(
            context,
            if (launchLockPanel) 202 else 201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildServiceNotification(context: Context, title: String, content: String, isLocked: Boolean): Notification {
        ensureChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_notif_moon)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(context, launchLockPanel = isLocked))
            .build()
    }

    fun postAlert(context: Context, notifId: Int, title: String, content: String, openLockPanel: Boolean = false) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notif_moon)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent(context, launchLockPanel = openLockPanel))
            .build()
        nm.notify(notifId, n)
    }
}
