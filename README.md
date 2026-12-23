# 夜禁 NightGuard

基于 Root（KernelSU / Magisk）的 Android 手机自律与睡眠守卫工具，集**屏幕使用时间统计**、**熬夜天数日历**与**系统级应用挂起锁机**于一体。

## 核心功能

- **Root 系统级强制锁机**：锁定期内通过 `pm suspend --user 0` 挂起所有非白名单桌面应用，解锁时 `pm unsuspend --user 0` 原样恢复，不打乱桌面布局。
- **底层永久保护白名单**：永不挂起桌面、输入法、`SystemUI`、电信/紧急呼叫、权限控制器、安装器、KernelSU/Magisk/MMRL 管理器及夜禁自身。
- **默认必要白名单**：电话与联系人、短信、闹钟/时钟、微信、支付宝、计算器、系统设置（锁外可自由增删，锁内禁止新增）。
- **定时专注锁 + 睡眠时间段锁**：支持一键专注锁（`30 分钟 / 1 小时 / 2 小时 / 锁到明早 / 自定义`）和每日定时睡眠锁（附锁前 10 分钟预警与 `00:30` 熬夜提醒）。
- **极简白名单桌面**：锁期内自动切换至深色护眼极简面板，仅展示白名单应用并显示实时解锁倒计时与锁期白名单使用时长。
- **三重解锁路径**：
  1. App 内紧急解锁：冷却 3 分钟 + 连点 3 次确认（无长文输入），每日限 1 次，记为「破戒」。
  2. 电脑双击脚本：`pc-tools/一键解锁夜禁.bat`（通过 ADB 一键解封并写入「电脑解锁」记录；多设备时可传入序列号参数）。
  3. KernelSU / Magisk 模块管理器开关：关闭「夜禁 NightGuard 强制锁机守护」模块即可立即解除强制挂起；**屏幕使用时间与熬夜记录依然保留并继续统计**。
- **屏幕使用时间 & 熬夜统计**：
  - 熬夜判定默认：`00:30 – 05:00` 累计亮屏 ≥ `5 分钟`（排除通话与闹钟，微信/支付宝同样计入），每日统计切点 `05:00`（可在设置调整）。
  - 熬夜日历（红/绿热力格、最晚活跃时间、凌晨主要应用，已卸载历史包自动标注「已卸载」）。
  - 7 天 / 30 天柱状图 + 应用使用排行 + 纪律记录与锁机完成率。

## 目录结构

- `app/` — Kotlin + Jetpack Compose + Material 3 Android App（`com.nightguard.app`）
- `module/` — 配套 KernelSU / Magisk 守护模块（`id=nightguard`）
- `pc-tools/` — Windows 一键 ADB 解锁与状态查看 `.bat` 脚本

## 构建

环境要求：JDK 17+ / 21、Android SDK 35、Gradle 8.9。

```bash
gradle assembleRelease
```

Release 产物与模块 ZIP 可在 GitHub Releases 中下载。

## 当前版本

- App：`v1.1.3`（Release 非调试构建，已修复 Android 15 `ForegroundServiceDidNotStartInTimeException`、主线程卡顿、图标错位，并支持已卸载历史应用标注）
- 守护模块：`v1.0.1`（已修复 Android `mksh` 32 位时间戳溢出，并移除后台 `am start-foreground-service` 调用）
