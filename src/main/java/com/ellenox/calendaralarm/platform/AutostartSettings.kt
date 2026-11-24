package com.ellenox.calendaralarm.platform

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import com.ellenox.calendaralarm.application.PhoneMaker
import com.ellenox.calendaralarm.application.phoneMaker

fun detectedPhoneMaker(): PhoneMaker = phoneMaker(Build.MANUFACTURER, Build.BRAND)

// Private OEM screens that control autostart. They move between OS versions and some are not
// exported, so each is only a candidate; app details is the guaranteed final fallback.
private val autostartScreens = mapOf(
    PhoneMaker.XIAOMI to listOf(
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity"
    ),
    PhoneMaker.HUAWEI to listOf(
        "com.huawei.systemmanager" to
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity"
    ),
    PhoneMaker.HONOR to listOf(
        "com.hihonor.systemmanager" to
            "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
    ),
    PhoneMaker.OPPO to colorOsScreens(),
    PhoneMaker.REALME to colorOsScreens(),
    PhoneMaker.ONEPLUS to listOf(
        "com.oneplus.security" to
            "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
    ) + colorOsScreens(),
    PhoneMaker.VIVO to listOf(
        // OriginOS 6 (vivo V2413, Android 16): exported "Background power control" list. Its
        // autostart list in com.android.settings is not exported to other apps.
        "com.iqoo.powersaving" to "com.iqoo.powersaving.BackgroundHighUsageActivity",
        // Older Funtouch OS builds.
        "com.vivo.permissionmanager" to
            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
    ),
    PhoneMaker.SAMSUNG to listOf(
        "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity"
    ),
    PhoneMaker.ASUS to listOf(
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity"
    ),
    PhoneMaker.TRANSSION to listOf(
        "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity"
    )
)

private fun colorOsScreens() = listOf(
    "com.coloros.safecenter" to
        "com.coloros.safecenter.permission.startup.StartupAppListActivity",
    "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
    "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity"
)

/** Candidate screens in preference order, always ending with this app's details page. */
fun autostartSettingsIntents(maker: PhoneMaker, packageName: String): List<Intent> =
    autostartScreens[maker].orEmpty().map { (pkg, activity) ->
        Intent().setComponent(ComponentName(pkg, activity))
    } + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())

/**
 * Opens the first candidate the device accepts. Returns false only when even app details failed.
 * Explicit intents need no `<queries>` declaration; an unavailable screen throws and is skipped.
 */
fun openAutostartSettings(context: Context, maker: PhoneMaker = detectedPhoneMaker()): Boolean {
    val opened = autostartSettingsIntents(maker, context.packageName).any { intent ->
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            // Some OEM screens exist but are not exported to other apps.
            false
        }
    }
    if (!opened) Log.w("CalendarAlarm", "status=autostart_settings_unavailable")
    return opened
}
