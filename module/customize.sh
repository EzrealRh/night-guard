#!/system/bin/sh
ui_print "- 正在安装 夜禁 NightGuard 守护模块..."
mkdir -p /data/adb/nightguard
chmod 700 /data/adb/nightguard
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
set_perm "$MODPATH/unlock_now.sh" 0 0 0755
ui_print "- 安装完成。在管理器中关闭本模块即可随时停用强制锁定（熬夜统计仍继续）。"
