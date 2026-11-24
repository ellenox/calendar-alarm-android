package com.ellenox.calendaralarm

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import androidx.core.content.ContextCompat
import androidx.work.Configuration
import com.ellenox.calendaralarm.platform.createAlarmChannel
import com.ellenox.calendaralarm.platform.enqueueReconciliation

private const val WORK_JOB_ID_MIN = 100_000
private const val WORK_JOB_ID_MAX = 200_000

class CalendarAlarmApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            // Reserve a separate range from the native Calendar Provider watch job.
            .setJobSchedulerJobIdRange(WORK_JOB_ID_MIN, WORK_JOB_ID_MAX)
            .build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        if (getSystemService(UserManager::class.java).isUserUnlocked) {
            container.start()
        } else {
            startAfterUnlock()
        }
    }

    // Before the first unlock only direct-boot components run: WorkManager, the calendar, and
    // credential-encrypted storage are unavailable. Start everything else once the user unlocks.
    private fun startAfterUnlock() {
        createAlarmChannel(this)
        var started = false
        val unlocked = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (started) return
                started = true
                unregisterReceiver(this)
                container.start()
                enqueueReconciliation(context)
            }
        }
        ContextCompat.registerReceiver(
            this,
            unlocked,
            IntentFilter(Intent.ACTION_USER_UNLOCKED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        // The unlock may have happened between the first check and registration.
        if (getSystemService(UserManager::class.java).isUserUnlocked) {
            unlocked.onReceive(this, Intent(Intent.ACTION_USER_UNLOCKED))
        }
    }
}
