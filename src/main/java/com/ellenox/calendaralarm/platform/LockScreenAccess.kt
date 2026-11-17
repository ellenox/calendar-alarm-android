package com.ellenox.calendaralarm.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import java.lang.reflect.InvocationTargetException

private const val XIAOMI_SHOW_WHEN_LOCKED = 10020

internal enum class LockScreenPermission { ALLOWED, DENIED, UNSUPPORTED, UNAVAILABLE }

fun lockScreenAccess(context: Context): Boolean {
    if (!platformLockScreenAccess(context)) return false
    return hasLockScreenAccess(true, additionalLockScreenPermission(context))
}

fun platformLockScreenAccess(context: Context): Boolean = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
        context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
        context.checkSelfPermission(Manifest.permission.USE_FULL_SCREEN_INTENT) ==
            PackageManager.PERMISSION_GRANTED
    else -> true // Android 8–9 have no full-screen intent permission.
}

internal fun hasLockScreenAccess(
    platformAllowed: Boolean,
    additionalPermission: LockScreenPermission
): Boolean = platformAllowed && when (additionalPermission) {
    LockScreenPermission.ALLOWED, LockScreenPermission.UNSUPPORTED -> true
    LockScreenPermission.DENIED, LockScreenPermission.UNAVAILABLE -> false
}

// MIUI exposes this separate permission only through its non-SDK integer AppOps API.
// Probe the permission itself on every device, without identifying the manufacturer.
// Query our own UID only; a failed query differs from an explicitly unsupported operation.
@SuppressLint("PrivateApi")
private fun additionalLockScreenPermission(context: Context): LockScreenPermission = try {
    val method = AppOpsManager::class.java.getMethod(
        "checkOpNoThrow",
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,
        String::class.java
    )
    val mode = method.invoke(
        context.getSystemService(AppOpsManager::class.java),
        XIAOMI_SHOW_WHEN_LOCKED,
        Process.myUid(),
        context.packageName
    )
    if (mode == AppOpsManager.MODE_ALLOWED) {
        LockScreenPermission.ALLOWED
    } else {
        LockScreenPermission.DENIED
    }
} catch (failure: InvocationTargetException) {
    when (failure.cause) {
        is IllegalArgumentException, is IndexOutOfBoundsException ->
            LockScreenPermission.UNSUPPORTED
        else -> unavailableLockScreenPermission()
    }
} catch (_: ReflectiveOperationException) {
    unavailableLockScreenPermission()
} catch (_: SecurityException) {
    unavailableLockScreenPermission()
}

private fun unavailableLockScreenPermission(): LockScreenPermission {
    Log.w("LockScreenAccess", "Additional lock-screen permission query unavailable")
    return LockScreenPermission.UNAVAILABLE
}

// sdk defaults to the device version; the API 34 action is guarded below.
// An injectable version lets device tests cover older/newer settings routes.
@SuppressLint("InlinedApi")
fun lockScreenSettingsIntent(
    packageName: String,
    platformAllowed: Boolean,
    sdk: Int = Build.VERSION.SDK_INT
): Intent = when {
    sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !platformAllowed ->
        Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            "package:$packageName".toUri()
        )
    else ->
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setPackage("com.miui.securitycenter")
            .putExtra("extra_pkgname", packageName)
            .putExtra("extra_package_uid", Process.myUid())
}
