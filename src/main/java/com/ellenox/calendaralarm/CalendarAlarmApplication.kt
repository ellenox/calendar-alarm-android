package com.ellenox.calendaralarm

import android.app.Application
import androidx.work.Configuration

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
        container.start()
    }
}
