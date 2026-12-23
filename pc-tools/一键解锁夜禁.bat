@echo off
chcp 65001 >nul
title 一键解锁夜禁 (NightGuard)
echo ============================================
echo    夜禁 NightGuard - 电脑 ADB 一键解锁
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

echo 正在检查手机连接...
"%ADB%" %TARGET% get-state >nul 2>nul
if errorlevel 1 (
    echo [错误] 未检测到已连接的 Android 手机（多设备连接时可传入序列号：一键解锁夜禁.bat ^<serial^>）。
    pause
    exit /b 1
)

echo 正在通过 Root 解除挂起并写入「电脑解锁」记录...
"%ADB%" %TARGET% shell "if [ \"$(id -u)\" = \"0\" ]; then sh /data/adb/modules/nightguard/unlock_now.sh; else su -c 'sh /data/adb/modules/nightguard/unlock_now.sh'; fi"

echo.
if errorlevel 1 (
    echo [失败] 解锁脚本执行异常，尝试兜底触发...
    "%ADB%" %TARGET% shell "su -c 'touch /data/adb/nightguard/unlock_request'"
) else (
    echo [完成] 已解除全部挂起，并记入夜禁统计！
)
echo.
pause
