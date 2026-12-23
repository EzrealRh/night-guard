#!/system/bin/sh
MODDIR="${0%/*}"
STATE_DIR="/data/adb/nightguard"
CONFIG_ENV="$STATE_DIR/config.env"
WL_FILE="$STATE_DIR/whitelist.txt"
SF_FILE="$STATE_DIR/safety_whitelist.txt"
CD_FILE="$STATE_DIR/suspend_candidates.txt"
SUSP_FILE="$STATE_DIR/suspended_packages.txt"
LOCK_ENV="$STATE_DIR/active_lock.env"
BYPASS_FILE="$STATE_DIR/bypass_window.txt"
EVENTS_LOG="$STATE_DIR/events.log"
HB_FILE="$STATE_DIR/daemon_heartbeat"
UNLOCK_REQ="$STATE_DIR/unlock_request"
PKG="com.nightguard.app"

mkdir -p "$STATE_DIR"
chmod 700 "$STATE_DIR"
touch "$EVENTS_LOG"

# Wait until system finishes booting
while [ "$(getprop sys.boot_completed)" != "1" ]; do
  sleep 2
done
sleep 3

# Ensure app permissions remain intact
appops set "$PKG" android:get_usage_stats allow >/dev/null 2>&1 || true
dumpsys deviceidle whitelist "+$PKG" >/dev/null 2>&1 || true

now_ms() {
  ms=$(date +%s%3N 2>/dev/null)
  case "$ms" in
    *[!0-9]*|"") echo "$(date +%s)000" ;;
    *) echo "$ms" ;;
  esac
}

# Overflow-safe numeric comparisons (Android mksh arithmetic is 32-bit!)
is_pos_gt() {
  # returns 0 if $1 > 0 && $1 > $2
  awk -v a="$1" -v b="$2" 'BEGIN{exit !((a+0) > 0 && (a+0) > (b+0))}'
}

calc_dur_sec() {
  # args: now_ms start_ms
  awk -v n="$1" -v s="$2" 'BEGIN{if ((s+0) <= 0) {print 0} else {d = int(((n+0) - (s+0)) / 1000); print (d > 0 ? d : 0)}}'
}

log_event() {
  # args: eventType detail lockMode durationSec
  ts=$(now_ms)
  echo "$ts|$1|$2|$3|$4" >> "$EVENTS_LOG"
}

notify_app_refresh() {
  am broadcast -a "$PKG.ACTION_REFRESH" -p "$PKG" >/dev/null 2>&1 || true
}

unsuspend_all() {
  ALL=""
  if [ -f "$SUSP_FILE" ]; then
    ALL=$(cat "$SUSP_FILE" 2>/dev/null)
  fi
  EXTRA=$(dumpsys package 2>/dev/null | awk '/Package \[/{p=$2; gsub(/[\[\]]/,"",p)} /suspended=true/{if(p!="") print p}' | sort -u)
  ALL=$(printf '%s\n%s\n' "$ALL" "$EXTRA" | tr ' ' '\n' | grep -E '^[a-zA-Z0-9._]+$' | sort -u)
  BUF=""; CNT=0
  for p in $ALL; do
    BUF="$BUF $p"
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

compute_target_packages() {
  if [ ! -f "$CD_FILE" ]; then
    return
  fi
  EX_FILE="$STATE_DIR/.exclude_tmp"
  {
    [ -f "$WL_FILE" ] && cat "$WL_FILE"
    [ -f "$SF_FILE" ] && cat "$SF_FILE"
    echo "$PKG"
    echo "com.miui.home"
    echo "com.android.systemui"
    echo "com.android.settings"
    echo "com.android.contacts"
    echo "com.android.incallui"
    echo "com.android.phone"
    echo "com.android.server.telecom"
    echo "com.android.emergency"
    echo "com.android.permissioncontroller"
    echo "com.dergoogler.mmrl"
  } | grep -E '^[a-zA-Z0-9._]+$' | sort -u > "$EX_FILE"
  awk 'NR==FNR{ex[$0]=1;next} !($0 in ex)' "$EX_FILE" "$CD_FILE" 2>/dev/null | grep -E '^[a-zA-Z0-9._]+$' | sort -u
  rm -f "$EX_FILE"
}

suspend_targets() {
  TARGETS=$(compute_target_packages)
  if [ -z "$TARGETS" ]; then
    echo 0
    return 0
  fi
  printf '%s\n' "$TARGETS" > "$SUSP_FILE"
  BUF=""; CNT=0
  for p in $TARGETS; do
    BUF="$BUF $p"
    CNT=$((CNT + 1))
    if [ "$CNT" -ge 35 ]; then
      pm suspend --user 0 $BUF >/dev/null 2>&1 || true
      BUF=""; CNT=0
    fi
  done
  if [ -n "$BUF" ]; then
    pm suspend --user 0 $BUF >/dev/null 2>&1 || true
  fi
  printf '%s\n' "$TARGETS" | wc -l | tr -d ' '
}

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

current_sleep_window_key() {
  s_en="$1"
  s_start="$2"
  s_end="$3"
  if [ "$s_en" != "1" ] || [ "$s_start" = "$s_end" ]; then
    return
  fi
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

DISABLED_HANDLED=0
LOOP_TICK=0

while true; do
  date +%s > "$HB_FILE"
  LOOP_TICK=$((LOOP_TICK + 1))

  # 1. Check module disable/remove flag
  if [ -f "$MODDIR/disable" ] || [ -f "$MODDIR/remove" ]; then
    if [ "$DISABLED_HANDLED" != "1" ]; then
      LOCK_ACTIVE=$(read_env_val "$LOCK_ENV" "LOCK_ACTIVE" "0")
      LOCK_MODE=$(read_env_val "$LOCK_ENV" "LOCK_MODE" "")
      LOCK_START=$(read_env_val "$LOCK_ENV" "LOCK_STARTED_AT_MS" "0")
      NOW=$(now_ms)
      DUR_SEC=0
      if [ "$LOCK_ACTIVE" = "1" ]; then
        DUR_SEC=$(calc_dur_sec "$NOW" "$LOCK_START")
      fi
      HAS_SUSP=0
      if [ -s "$SUSP_FILE" ]; then HAS_SUSP=1; fi
      if [ "$LOCK_ACTIVE" = "1" ] || [ "$HAS_SUSP" = "1" ]; then
        unsuspend_all
        log_event "MODULE_DISABLED" "模块管理器已关闭守护，应用已恢复（熬夜统计继续）" "$LOCK_MODE" "$DUR_SEC"
        notify_app_refresh
      else
        log_event "MODULE_DISABLED" "模块管理器已关闭守护（当前仅记录熬夜与时长）" "" "0"
        notify_app_refresh
      fi
      DISABLED_HANDLED=1
    fi
    sleep 5
    continue
  else
    if [ "$DISABLED_HANDLED" = "1" ]; then
      DISABLED_HANDLED=0
      log_event "MODULE_ENABLED" "模块管理器已重新启用守护" "" "0"
      notify_app_refresh
    fi
  fi

  # 2. Check PC ADB unlock request
  if [ -f "$UNLOCK_REQ" ]; then
    SLEEP_EN=$(read_env_val "$CONFIG_ENV" "SLEEP_ENABLED" "1")
    SLEEP_START=$(read_env_val "$CONFIG_ENV" "SLEEP_START_MIN" "1410")
    SLEEP_END=$(read_env_val "$CONFIG_ENV" "SLEEP_END_MIN" "420")
    LOCK_ACTIVE=$(read_env_val "$LOCK_ENV" "LOCK_ACTIVE" "0")
    LOCK_MODE=$(read_env_val "$LOCK_ENV" "LOCK_MODE" "")
    LOCK_START=$(read_env_val "$LOCK_ENV" "LOCK_STARTED_AT_MS" "0")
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
    unsuspend_all
    rm -f "$UNLOCK_REQ"
    log_event "PC_ADB_UNLOCK" "通过电脑 ADB 脚本一键解锁" "$LOCK_MODE" "$DUR_SEC"
    notify_app_refresh
    sleep 3
    continue
  fi

  # 3. Evaluate desired lock state from config.env
  SLEEP_EN=$(read_env_val "$CONFIG_ENV" "SLEEP_ENABLED" "1")
  SLEEP_START=$(read_env_val "$CONFIG_ENV" "SLEEP_START_MIN" "1410")
  SLEEP_END=$(read_env_val "$CONFIG_ENV" "SLEEP_END_MIN" "420")
  MANUAL_UNTIL=$(read_env_val "$CONFIG_ENV" "MANUAL_LOCK_UNTIL_MS" "0")
  MANUAL_START=$(read_env_val "$CONFIG_ENV" "MANUAL_LOCK_START_MS" "0")
  BYPASS_KEY=""
  if [ -f "$BYPASS_FILE" ]; then BYPASS_KEY=$(cat "$BYPASS_FILE" 2>/dev/null); fi

  NOW=$(now_ms)
  LOCK_ACTIVE=$(read_env_val "$LOCK_ENV" "LOCK_ACTIVE" "0")
  CUR_MODE=$(read_env_val "$LOCK_ENV" "LOCK_MODE" "")
  CUR_START=$(read_env_val "$LOCK_ENV" "LOCK_STARTED_AT_MS" "0")

  SHOULD_LOCK=0
  DESIRED_MODE=""
  DESIRED_KEY=""

  if is_pos_gt "$MANUAL_UNTIL" "$NOW"; then
    SHOULD_LOCK=1
    DESIRED_MODE="MANUAL"
    DESIRED_KEY="manual_$MANUAL_START"
  else
    WIN_KEY=$(current_sleep_window_key "$SLEEP_EN" "$SLEEP_START" "$SLEEP_END")
    if [ -n "$WIN_KEY" ] && [ "$WIN_KEY" != "$BYPASS_KEY" ]; then
      SHOULD_LOCK=1
      DESIRED_MODE="SLEEP"
      DESIRED_KEY="$WIN_KEY"
    fi
  fi

  if [ "$SHOULD_LOCK" = "1" ]; then
    if [ "$LOCK_ACTIVE" != "1" ]; then
      CNT=$(suspend_targets)
      {
        echo "LOCK_ACTIVE=1"
        echo "LOCK_MODE=$DESIRED_MODE"
        echo "LOCK_STARTED_AT_MS=$NOW"
        if [ "$DESIRED_MODE" = "MANUAL" ]; then
          echo "LOCK_ENDS_AT_MS=$MANUAL_UNTIL"
        else
          echo "LOCK_ENDS_AT_MS=0"
        fi
        echo "LOCK_WINDOW_KEY=$DESIRED_KEY"
      } > "$LOCK_ENV"
      log_event "LOCK_STARTED" "守护进程自动进入锁定，挂起 ${CNT:-0} 个应用" "$DESIRED_MODE" "0"
      am start -n "$PKG/.MainActivity" --ez launch_lock_panel true >/dev/null 2>&1 || true
      notify_app_refresh
    elif [ $((LOOP_TICK % 12)) -eq 0 ]; then
      suspend_targets >/dev/null 2>&1 || true
    fi
  else
    if [ "$LOCK_ACTIVE" = "1" ]; then
      DUR_SEC=$(calc_dur_sec "$NOW" "$CUR_START")
      unsuspend_all
      log_event "LOCK_COMPLETED" "锁机时间结束，守护进程已自动解封" "$CUR_MODE" "$DUR_SEC"
      notify_app_refresh
    fi
  fi

  # Note: daemon handles locking 24/7 directly and AlarmManager wakes GuardReceiver via goAsync().
  # Avoid calling `am start-foreground-service` from shell here to prevent Android 15 FGS timeout crashes.
  sleep 5
done
