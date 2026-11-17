package com.ellenox.calendaralarm.platform

import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class LockScreenAccessTest {
    @Test fun android12OpensPermissionEditorWithoutCheckingManufacturer() {
        val intent = lockScreenSettingsIntent("com.ellenox.calendaralarm", true, 31)
        assertEquals("miui.intent.action.APP_PERM_EDITOR", intent.action)
        assertEquals("com.miui.securitycenter", intent.`package`)
        assertEquals("com.ellenox.calendaralarm", intent.getStringExtra("extra_pkgname"))
    }

    @Test fun android14RequestsMissingPlatformAccessBeforeAdditionalAccess() {
        val intent = lockScreenSettingsIntent("com.ellenox.calendaralarm", false, 34)
        assertEquals(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, intent.action)
        assertEquals("package:com.ellenox.calendaralarm", intent.dataString)
    }

    @Test fun android14WithPlatformGrantOffersAdditionalPermissionEditor() {
        val intent = lockScreenSettingsIntent("com.ellenox.calendaralarm", true, 34)
        assertEquals("miui.intent.action.APP_PERM_EDITOR", intent.action)
    }
}
