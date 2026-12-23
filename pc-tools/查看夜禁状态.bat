@echo off
chcp 65001 >nul
title 查看夜禁状态 (NightGuard)
echo ============================================
echo    夜禁 NightGuard - 当前状态查看
echo ============================================
echo.

set "ADB=adb"
where adb >nul 2>nul
if errorlevel 1 (
    if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" (
        set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
    ) else (
        echo [错误] 未找到 adb 命令，请将 platform-tools 加入 PATH 环境变量。
        pause
        exit /b 1
    )
)

set "TARGET="
if not "%~1"=="" set "TARGET=-s %~1"

"%ADB%" %TARGET% shell "echo '--- 模块状态 ---'; if [ -f /data/adb/modules/nightguard/module.prop ]; then if [ -f /data/adb/modules/nightguard/disable ]; then echo '已安装 · 已关闭（仅记录熬夜）'; else echo '已安装 · 运行中'; fi; else echo '未安装'; fi; echo '--- 守护心跳 ---'; HB=$(cat /data/adb/nightguard/daemon_heartbeat 2>/dev/null || echo 0); NOW=$(date +%%s); echo \"距上次心跳: $((NOW - HB)) 秒\"; echo '--- 锁状态 ---'; cat /data/adb/nightguard/active_lock.env 2>/dev/null || echo '无'; echo '--- 当前挂起数量 ---'; wc -l < /data/adb/nightguard/suspended_packages.txt 2>/dev/null || echo 0; echo '--- 最近 5 条事件 ---'; tail -n 5 /data/adb/nightguard/events.log 2>/dev/null || echo '无'"
echo.
pause
