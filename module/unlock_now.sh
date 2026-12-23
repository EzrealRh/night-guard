#!/system/bin/sh
STATE_DIR="/data/adb/nightguard"
CONFIG_ENV="$STATE_DIR/config.env"
SUSP_FILE="$STATE_DIR/suspended_packages.txt"
LOCK_ENV="$STATE_DIR/active_lock.env"
BYPASS_FILE="$STATE_DIR/bypass_window.txt"
EVENTS_LOG="$STATE_DIR/events.log"
UNLOCK_REQ="$STATE_DIR/unlock_request"
PKG="com.nightguard.app"

mkdir -p "$STATE_DIR"
touch "$EVENTS_LOG"

read_env_val() {
  if [ -f "$1" ]; then
    val=$(grep "^$2=" "$1" | tail -n1 | cut -d= -f2-)
    if [ -n "$val" ]; then
      echo "$val"
      return
    fi
  fi
  echo "$3"
}

now_ms() {
  ms=$(date +%s%3N 2>/dev/null)
  case "$ms" in
    *[!0-9]*|"") echo "$(date +%s)000" ;;
    *) echo "$ms" ;;
  esac
}

calc_dur_sec() {
  awk -v n="$1" -v s="$2" 'BEGIN{if ((s+0) <= 0) {print 0} else {d = int(((n+0) - (s+0)) / 1000); print (d > 0 ? d : 0)}}'
}

current_sleep_window_key() {
  s_en="$1"; s_start="$2"; s_end="$3"
  if [ "$s_en" != "1" ] || [ "$s_start" = "$s_end" ]; then return; fi
  h=$(date +%H | sed 's/^0*//'); [ -z "$h" ] && h=0
  m=$(date +%M | sed 's/^0*//'); [ -z "$m" ] && m=0
  cur=$((h * 60 + m))
  if [ "$s_start" -gt "$s_end" ]; then
    if [ "$cur" -ge "$s_start" ]; then
      date +%Y-%m-%d
    elif [ "$cur" -lt "$s_end" ]; then
      prev_epoch=$(awk -v s="$(date +%s)" 'BEGIN{printf "%.0f", (s+0)-86400}')
      if [ -x /data/adb/ksu/bin/busybox ]; then
        /data/adb/ksu/bin/busybox date -d "@$prev_epoch" +%Y-%m-%d 2>/dev/null || date +%Y-%m-%d
      else
        date -d "@$prev_epoch" +%Y-%m-%d 2>/dev/null || date +%Y-%m-%d
      fi
    fi
  else
    if [ "$cur" -ge "$s_start" ] && [ "$cur" -lt "$s_end" ]; then
      date +%Y-%m-%d
    fi
  fi
}

LOCK_ACTIVE=$(read_env_val "$LOCK_ENV" "LOCK_ACTIVE" "0")
LOCK_MODE=$(read_env_val "$LOCK_ENV" "LOCK_MODE" "")
LOCK_START=$(read_env_val "$LOCK_ENV" "LOCK_STARTED_AT_MS" "0")
SLEEP_EN=$(read_env_val "$CONFIG_ENV" "SLEEP_ENABLED" "1")
SLEEP_START=$(read_env_val "$CONFIG_ENV" "SLEEP_START_MIN" "1410")
SLEEP_END=$(read_env_val "$CONFIG_ENV" "SLEEP_END_MIN" "420")

NOW=$(now_ms)
DUR_SEC=0
if [ "$LOCK_ACTIVE" = "1" ]; then
  DUR_SEC=$(calc_dur_sec "$NOW" "$LOCK_START")
fi

WIN_KEY=$(current_sleep_window_key "$SLEEP_EN" "$SLEEP_START" "$SLEEP_END")
if [ -n "$WIN_KEY" ]; then
  printf '%s' "$WIN_KEY" > "$BYPASS_FILE"
fi

if [ -f "$CONFIG_ENV" ]; then
  sed -i 's/^MANUAL_LOCK_UNTIL_MS=.*/MANUAL_LOCK_UNTIL_MS=0/' "$CONFIG_ENV" 2>/dev/null || true
fi

ALL=""
if [ -f "$SUSP_FILE" ]; then
  ALL=$(cat "$SUSP_FILE" 2>/dev/null)
fi
EXTRA=$(dumpsys package 2>/dev/null | awk '/Package \[/{p=$2; gsub(/[\[\]]/,"",p)} /suspended=true/{if(p!="") print p}' | sort -u)
ALL=$(printf '%s\n%s\n' "$ALL" "$EXTRA" | tr ' ' '\n' | grep -E '^[a-zA-Z0-9._]+$' | sort -u)
BUF=""; CNT=0; RESTORED=0
for p in $ALL; do
  BUF="$BUF $p"
  CNT=$((CNT + 1))
  RESTORED=$((RESTORED + 1))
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
rm -f "$UNLOCK_REQ"

echo "$NOW|PC_ADB_UNLOCK|通过电脑 ADB 脚本一键解锁（恢复 ${RESTORED} 个应用）|$LOCK_MODE|$DUR_SEC" >> "$EVENTS_LOG"
am broadcast -a "$PKG.ACTION_REFRESH" -p "$PKG" >/dev/null 2>&1 || true
echo "UNLOCKED_OK restored=$RESTORED"
