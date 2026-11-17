package com.ellenox.calendaralarm.platform

import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatterySettingsTest {
    @Test fun backgroundActivityOpensThisAppsPowerUsageSection() {
        val intent = backgroundActivitySettingsIntent("com.ellenox.calendaralarm")
        assertEquals("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", intent.action)
        assertEquals("package:com.ellenox.calendaralarm", intent.dataString)
    }

    @Test fun grantedAccessOpensSystemBatterySettingsWithoutAnAppUri() {
        val intent = batterySettingsIntent("com.ellenox.calendaralarm", granted = true)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intent.action)
        assertNull(intent.data)
    }

    @Test fun missingAccessRequestsExemptionForThisApp() {
        val intent = batterySettingsIntent("com.ellenox.calendaralarm", granted = false)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, intent.action)
        assertEquals("package:com.ellenox.calendaralarm", intent.dataString)
    }
}
