package com.nightguard.app.root

import com.nightguard.app.data.ActiveLockState
import com.nightguard.app.data.GuardConfig
import com.nightguard.app.data.HealthStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

object RootEngine {
    const val STATE_DIR = "/data/adb/nightguard"
    const val MODULE_DIR = "/data/adb/modules/nightguard"
    const val CONFIG_ENV = "$STATE_DIR/config.env"
    const val WHITELIST_FILE = "$STATE_DIR/whitelist.txt"
    const val SAFETY_FILE = "$STATE_DIR/safety_whitelist.txt"
    const val CANDIDATES_FILE = "$STATE_DIR/suspend_candidates.txt"
    const val SUSPENDED_FILE = "$STATE_DIR/suspended_packages.txt"
    const val ACTIVE_LOCK_ENV = "$STATE_DIR/active_lock.env"
    const val BYPASS_FILE = "$STATE_DIR/bypass_window.txt"
    const val EVENTS_LOG = "$STATE_DIR/events.log"
    const val HEARTBEAT_FILE = "$STATE_DIR/daemon_heartbeat"
    const val UNLOCK_REQUEST_FILE = "$STATE_DIR/unlock_request"

    private val pkgRegex = Regex("^[a-zA-Z0-9._]+$")

    private fun sanitizePackages(pkgs: Collection<String>): List<String> =
        pkgs.map { it.trim() }.filter { pkgRegex.matches(it) }.distinct().sorted()

    suspend fun execSu(command: String, timeoutSec: Long = 15L): ShellResult = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder("su", "-c", command).start()
            val outBuf = ByteArrayOutputStream()
            val errBuf = ByteArrayOutputStream()
            val outThread = Thread {
                runCatching { process.inputStream.copyTo(outBuf) }
            }.apply { start() }
            val errThread = Thread {
                runCatching { process.errorStream.copyTo(errBuf) }
            }.apply { start() }

            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                outThread.join(300)
                errThread.join(300)
                return@withContext ShellResult(-1, "", "Root command timed out")
            }
            outThread.join(500)
            errThread.join(500)
            ShellResult(
                exitCode = process.exitValue(),
                stdout = outBuf.toString(Charsets.UTF_8.name()).trim(),
                stderr = errBuf.toString(Charsets.UTF_8.name()).trim()
            )
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }

    suspend fun checkRoot(): Boolean = execSu("id -u", 6L).let { it.isSuccess && it.stdout.trim() == "0" }

    suspend fun readHealth(
        usageStatsGranted: Boolean,
        notificationGranted: Boolean,
        batteryUnrestricted: Boolean
    ): HealthStatus {
        val script = """
            echo "UID=$(id -u)"
            if [ -f "$MODULE_DIR/module.prop" ]; then
              echo "MOD_INSTALLED=1"
              VER=$(grep '^version=' "$MODULE_DIR/module.prop" | head -n1 | cut -d= -f2-)
              echo "MOD_VER=${'$'}VER"
              if [ -f "$MODULE_DIR/disable" ] || [ -f "$MODULE_DIR/remove" ]; then
                echo "MOD_ENABLED=0"
              else
                echo "MOD_ENABLED=1"
              fi
            else
              echo "MOD_INSTALLED=0"
              echo "MOD_ENABLED=0"
              echo "MOD_VER="
            fi
            NOW=$(date +%s)
            HB=$(cat "$HEARTBEAT_FILE" 2>/dev/null || echo 0)
            echo "NOW=${'$'}NOW"
            echo "HB=${'$'}HB"
            if [ -f "$SUSPENDED_FILE" ]; then
              CNT=$(grep -c '^[a-zA-Z0-9._]' "$SUSPENDED_FILE" 2>/dev/null || echo 0)
            else
              CNT=0
            fi
            echo "SUSP_CNT=${'$'}CNT"
        """.trimIndent()
        val res = execSu(script, 8L)
        if (!res.isSuccess) {
            return HealthStatus(
                rootGranted = false,
                usageStatsGranted = usageStatsGranted,
                notificationGranted = notificationGranted,
                batteryUnrestricted = batteryUnrestricted
            )
        }
        val kv = res.stdout.lineSequence()
            .filter { it.contains('=') }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        val now = kv["NOW"]?.toLongOrNull() ?: 0L
        val hb = kv["HB"]?.toLongOrNull() ?: 0L
        val alive = hb > 0L && (now - hb) in -5..35
        return HealthStatus(
            rootGranted = kv["UID"] == "0",
            moduleInstalled = kv["MOD_INSTALLED"] == "1",
            moduleEnabled = kv["MOD_ENABLED"] == "1",
            moduleVersion = kv["MOD_VER"].orEmpty(),
            daemonAlive = alive,
            usageStatsGranted = usageStatsGranted,
            notificationGranted = notificationGranted,
            batteryUnrestricted = batteryUnrestricted,
            suspendedCount = kv["SUSP_CNT"]?.toIntOrNull() ?: 0
        )
    }

    suspend fun isModuleDisabled(): Boolean {
        val res = execSu(
            "if [ -f \"$MODULE_DIR/disable\" ] || [ -f \"$MODULE_DIR/remove\" ]; then echo 1; else echo 0; fi",
            6L
        )
        return res.isSuccess && res.stdout.trim() == "1"
    }

    suspend fun grantSelfPermissions(): ShellResult {
        val pkg = SafetyWhitelist.SELF_PACKAGE
        val script = """
            appops set $pkg android:get_usage_stats allow 2>/dev/null || true
            pm grant $pkg android.permission.POST_NOTIFICATIONS 2>/dev/null || true
            dumpsys deviceidle whitelist +$pkg 2>/dev/null || true
            cmd appops set $pkg RUN_IN_BACKGROUND allow 2>/dev/null || true
            cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow 2>/dev/null || true
            echo OK
        """.trimIndent()
        return execSu(script, 12L)
    }

    suspend fun syncStateFiles(
        config: GuardConfig,
        userWhitelist: Set<String>,
        safetyWhitelist: Set<String>,
        launchablePackages: Set<String>,
        activeLock: ActiveLockState?,
        bypassWindowKey: String
    ): ShellResult {
        val cleanWhite = sanitizePackages(userWhitelist)
        val cleanSafety = sanitizePackages(safetyWhitelist)
        val candidates = sanitizePackages(launchablePackages)
            .filterNot { it in cleanSafety || SafetyWhitelist.isAlwaysSafeName(it) }

        val configEnv = buildString {
            appendLine("SLEEP_ENABLED=${if (config.sleepEnabled) 1 else 0}")
            appendLine("SLEEP_START_MIN=${config.sleepStartMin}")
            appendLine("SLEEP_END_MIN=${config.sleepEndMin}")
            appendLine("STAY_UP_START_MIN=${config.stayUpStartMin}")
            appendLine("STAY_UP_THRESHOLD_MIN=${config.stayUpThresholdMin}")
            appendLine("DAY_ROLLOVER_MIN=${config.dayRolloverMin}")
            appendLine("MANUAL_LOCK_UNTIL_MS=${if (activeLock != null && !activeLock.isSleep) activeLock.endsAtMs else 0L}")
            appendLine("MANUAL_LOCK_START_MS=${if (activeLock != null && !activeLock.isSleep) activeLock.startedAtMs else 0L}")
            appendLine("UPDATED_AT_MS=${System.currentTimeMillis()}")
        }

        val lockEnv = if (activeLock != null) {
            buildString {
                appendLine("LOCK_ACTIVE=1")
                appendLine("LOCK_MODE=${activeLock.mode}")
                appendLine("LOCK_STARTED_AT_MS=${activeLock.startedAtMs}")
                appendLine("LOCK_ENDS_AT_MS=${activeLock.endsAtMs}")
                appendLine("LOCK_WINDOW_KEY=${activeLock.windowKey}")
            }
        } else {
            "LOCK_ACTIVE=0\n"
        }

        val safeBypass = bypassWindowKey.replace(Regex("[^a-zA-Z0-9._-]"), "")
        val script = buildString {
            appendLine("mkdir -p \"$STATE_DIR\" && chmod 700 \"$STATE_DIR\"")
            appendLine("cat <<'EOF_CFG' > \"$CONFIG_ENV.tmp\"")
            append(configEnv)
            appendLine("EOF_CFG")
            appendLine("mv \"$CONFIG_ENV.tmp\" \"$CONFIG_ENV\"")

            appendLine("cat <<'EOF_WL' > \"$WHITELIST_FILE.tmp\"")
            cleanWhite.forEach { appendLine(it) }
            appendLine("EOF_WL")
            appendLine("mv \"$WHITELIST_FILE.tmp\" \"$WHITELIST_FILE\"")

            appendLine("cat <<'EOF_SF' > \"$SAFETY_FILE.tmp\"")
            cleanSafety.forEach { appendLine(it) }
            appendLine("EOF_SF")
            appendLine("mv \"$SAFETY_FILE.tmp\" \"$SAFETY_FILE\"")

            appendLine("cat <<'EOF_CD' > \"$CANDIDATES_FILE.tmp\"")
            candidates.forEach { appendLine(it) }
            appendLine("EOF_CD")
            appendLine("mv \"$CANDIDATES_FILE.tmp\" \"$CANDIDATES_FILE\"")

            appendLine("cat <<'EOF_LK' > \"$ACTIVE_LOCK_ENV.tmp\"")
            append(lockEnv)
            appendLine("EOF_LK")
            appendLine("mv \"$ACTIVE_LOCK_ENV.tmp\" \"$ACTIVE_LOCK_ENV\"")

            appendLine("printf '%s' '$safeBypass' > \"$BYPASS_FILE\"")
            appendLine("touch \"$EVENTS_LOG\"")
            appendLine("echo SYNC_OK")
        }
        return execSu(script, 15L)
    }

    suspend fun suspendPackages(
        candidates: Set<String>,
        userWhitelist: Set<String>,
        safetyWhitelist: Set<String>
    ): Pair<Boolean, List<String>> {
        val blocked = sanitizePackages(candidates).filterNot {
            it in userWhitelist || it in safetyWhitelist || SafetyWhitelist.isAlwaysSafeName(it)
        }
        if (blocked.isEmpty()) return true to emptyList()

        val script = buildString {
            appendLine("mkdir -p \"$STATE_DIR\"")
            // Save list BEFORE suspending so uninstall/PC unlock/module disable can always restore
            appendLine("cat <<'EOF_SP' > \"$SUSPENDED_FILE\"")
            blocked.forEach { appendLine(it) }
            appendLine("EOF_SP")
            blocked.chunked(35).forEach { chunk ->
                appendLine("pm suspend --user 0 ${chunk.joinToString(" ")} >/dev/null 2>&1 || true")
            }
            appendLine("echo SUSPENDED_COUNT=${blocked.size}")
        }
        val res = execSu(script, 25L)
        return res.isSuccess to blocked
    }

    suspend fun unsuspendAll(extraPackages: Collection<String> = emptyList()): ShellResult {
        val cleanExtra = sanitizePackages(extraPackages)
        val script = buildString {
            appendLine("mkdir -p \"$STATE_DIR\"")
            appendLine("ALL=\"\"")
            appendLine("if [ -f \"$SUSPENDED_FILE\" ]; then ALL=$(cat \"$SUSPENDED_FILE\" 2>/dev/null); fi")
            if (cleanExtra.isNotEmpty()) {
                appendLine("ALL=\"${'$'}ALL ${cleanExtra.joinToString(" ")}\"")
            }
            // Fallback sweep: detect any remaining suspended third-party packages via dumpsys
            appendLine("EXTRA=$(dumpsys package 2>/dev/null | awk '/Package \\[/{p=${'$'}2; gsub(/[\\[\\]]/,\"\",p)} /suspended=true/{if(p!=\"\") print p}' | sort -u)")
            appendLine("ALL=$(printf '%s\\n%s\\n' \"${'$'}ALL\" \"${'$'}EXTRA\" | tr ' ' '\\n' | grep -E '^[a-zA-Z0-9._]+$' | sort -u)")
            appendLine("BUF=\"\"; CNT=0")
            appendLine("for pkg in ${'$'}ALL; do")
            appendLine("  BUF=\"${'$'}BUF ${'$'}pkg\"; CNT=$((CNT+1))")
            appendLine("  if [ ${'$'}CNT -ge 35 ]; then")
            appendLine("    pm unsuspend --user 0 ${'$'}BUF >/dev/null 2>&1 || true")
            appendLine("    BUF=\"\"; CNT=0")
            appendLine("  fi")
            appendLine("done")
            appendLine("if [ -n \"${'$'}BUF\" ]; then pm unsuspend --user 0 ${'$'}BUF >/dev/null 2>&1 || true; fi")
            appendLine(": > \"$SUSPENDED_FILE\"")
            appendLine("echo 'LOCK_ACTIVE=0' > \"$ACTIVE_LOCK_ENV\"")
            appendLine("rm -f \"$UNLOCK_REQUEST_FILE\"")
            appendLine("echo UNSUSPEND_OK")
        }
        return execSu(script, 25L)
    }

    suspend fun appendDaemonEvent(eventType: String, detail: String, lockMode: String = "", durationSec: Long = 0L) {
        val safeDetail = detail.replace("|", "/").replace("'", "")
        val now = System.currentTimeMillis()
        execSu("mkdir -p \"$STATE_DIR\"; echo \"$now|$eventType|$safeDetail|$lockMode|$durationSec\" >> \"$EVENTS_LOG\"", 6L)
    }

    suspend fun readNewEvents(fromLine: Int): Pair<Int, List<String>> {
        val res = execSu(
            "if [ -f \"$EVENTS_LOG\" ]; then wc -l < \"$EVENTS_LOG\"; tail -n +$((fromLine + 1)) \"$EVENTS_LOG\" 2>/dev/null; else echo 0; fi",
            8L
        )
        if (!res.isSuccess || res.stdout.isBlank()) return fromLine to emptyList()
        val lines = res.stdout.lines()
        val total = lines.firstOrNull()?.trim()?.toIntOrNull() ?: return fromLine to emptyList()
        val safeLines = if (total < fromLine) {
            // File was truncated or recreated — read from beginning next sync
            return 0 to emptyList()
        } else {
            lines.drop(1).filter { it.isNotBlank() && it.contains('|') }
        }
        return total to safeLines
    }
}
