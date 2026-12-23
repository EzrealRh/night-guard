package com.nightguard.app.root

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

object SafetyWhitelist {
    const val SELF_PACKAGE = "com.nightguard.app"

    // Default user-facing necessary apps (editable outside lock)
    val DEFAULT_USER_WHITELIST: Set<String> = linkedSetOf(
        "com.android.contacts",        // HyperOS/MIUI 电话与联系人
        "com.android.mms",             // 短信
        "com.android.deskclock",       // 闹钟/时钟
        "com.tencent.mm",              // 微信
        "com.eg.android.AlipayGphone", // 支付宝
        "com.miui.calculator",         // 计算器
        "com.android.settings"         // 系统设置
    )

    // Excluded from stay-up-late duration calculation (phone calls, alarms, emergency)
    val STAY_UP_EXCLUDED_PACKAGES: Set<String> = setOf(
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.phone",
        "com.android.emergency",
        "com.android.deskclock",
        "com.qualcomm.qti.confdialer",
        "com.qti.phone",
        "com.xiaomi.phone"
    )

    // Under-the-hood permanent survival protection — never suspended
    private val STATIC_SAFETY_PACKAGES: Set<String> = setOf(
        SELF_PACKAGE,
        "android",
        "com.android.systemui",
        "com.miui.home",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.android.phone",
        "com.android.emergency",
        "com.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.android.shell",
        "com.android.vpndialogs",
        "com.android.bluetooth",
        "com.android.nfc",
        "com.android.carrierconfig",
        "com.android.carrierdefaultapp",
        "com.android.mms.service",
        "com.qualcomm.qti.telephonyservice",
        "com.qualcomm.qti.confdialer",
        "com.qti.phone",
        "com.xiaomi.phone",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.webview",
        "com.android.webview",
        "com.google.android.inputmethod.latin",
        "com.miui.securityinputmethod",
        "com.sohu.inputmethod.sogou.xiaomi",
        "com.miui.securitycenter",
        "com.miui.securitycore",
        "com.miui.securityadd",
        "com.miui.powerkeeper",
        // Root / module managers (disguised managers are auto-detected dynamically via URI schemes)
        "com.dergoogler.mmrl",
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "com.topjohnwu.magisk",
        "me.bmax.apatch"
    )

    fun isAlwaysSafeName(pkg: String): Boolean {
        if (pkg in STATIC_SAFETY_PACKAGES) return true
        if (pkg.startsWith("com.android.providers.")) return true
        if (pkg.startsWith("android.miui.")) return true
        if (pkg.startsWith("miui.systemui.")) return true
        if (pkg.contains(".overlay") || pkg.contains(".rro.")) return true
        return false
    }

    fun buildDynamicSafetyWhitelist(context: Context): Set<String> {
        val result = LinkedHashSet<String>(STATIC_SAFETY_PACKAGES)
        val pm = context.packageManager

        // 1. All HOME launchers
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        pm.queryIntentActivities(homeIntent, PackageManager.MATCH_ALL).forEach {
            it.activityInfo?.packageName?.let(result::add)
        }

        // 2. Default & enabled input methods
        runCatching {
            val defaultIme = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            defaultIme?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let(result::add)

            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.takeIf { it.isNotBlank() }?.let(result::add)
            }
        }

        // 3. Any disguised root/module manager handling ksu://, magisk://, apatch:// schemes
        listOf("ksu", "magisk", "apatch").forEach { scheme ->
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("$scheme://open"))
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).forEach {
                    it.activityInfo?.packageName?.let(result::add)
                }
            }
        }

        // 4. Current default dialer / SMS / Telecom handlers (safety fallback)
        listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_CALL_BUTTON)
        ).forEach { intent ->
            runCatching {
                pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).forEach {
                    if (it.activityInfo?.packageName in setOf("com.android.contacts", "com.android.dialer", "com.google.android.dialer")) {
                        result.add(it.activityInfo.packageName)
                    }
                }
            }
        }

        return result
    }

    fun getLaunchablePackages(context: Context): Set<String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val out = LinkedHashSet<String>()
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg.isNotBlank()) out.add(pkg)
        }
        return out
    }
}
