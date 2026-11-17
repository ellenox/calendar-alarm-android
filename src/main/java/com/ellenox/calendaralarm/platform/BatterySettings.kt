package com.ellenox.calendaralarm.platform

import android.annotation.SuppressLint
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri

// Power restrictions can prevent discovery of meetings needed for the core alarm function.
// Direct exemption requests still require Play eligibility review before release.
@SuppressLint("BatteryLife")
fun batterySettingsIntent(packageName: String, granted: Boolean): Intent {
    if (granted) return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    return Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        "package:$packageName".toUri()
    )
}

// AOSP's app power-usage deep link is not a public SDK constant; OEMs may omit or protect it.
// Use an implicit intent and retain the app-details fallback rather than naming OEM components.
fun backgroundActivitySettingsIntent(packageName: String): Intent = Intent(
    "android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL",
    "package:$packageName".toUri()
)
