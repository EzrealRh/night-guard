#!/system/bin/sh
STATE_DIR="/data/adb/nightguard"
SUSP_FILE="$STATE_DIR/suspended_packages.txt"
LOCK_ENV="$STATE_DIR/active_lock.env"

unsuspend_all() {
  ALL=""
  if [ -f "$SUSP_FILE" ]; then
    ALL=$(cat "$SUSP_FILE" 2>/dev/null)
  fi
  EXTRA=$(dumpsys package 2>/dev/null | awk '/Package \[/{p=$2; gsub(/[\[\]]/,"",p)} /suspended=true/{if(p!="") print p}' | sort -u)
  ALL=$(printf '%s\n%s\n' "$ALL" "$EXTRA" | tr ' ' '\n' | grep -E '^[a-zA-Z0-9._]+$' | sort -u)
  BUF=""; CNT=0
  for pkg in $ALL; do
    BUF="$BUF $pkg"
    CNT=$((CNT + 1))
    if [ "$CNT" -ge 35 ]; then
      pm unsuspend --user 0 $BUF >/dev/null 2>&1 || true
      BUF=""; CNT=0
    fi
  done
  if [ -n "$BUF" ]; then
    pm unsuspend --user 0 $BUF >/dev/null 2>&1 || true
  fi
  : > "$SUSP_FILE"
  echo "LOCK_ACTIVE=0" > "$LOCK_ENV"
}

if [ -d "$STATE_DIR" ]; then
  unsuspend_all
fi
