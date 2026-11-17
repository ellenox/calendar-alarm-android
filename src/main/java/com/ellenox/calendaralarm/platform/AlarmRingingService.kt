package com.ellenox.calendaralarm.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.net.toUri
import com.ellenox.calendaralarm.AlarmActivity
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.RingingAlarm
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val NOTIFICATION_ID = 42
private const val DISMISS_REQUEST = 43
private const val SNOOZE_REQUEST = 44

class AlarmRingingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val container get() = (application as CalendarAlarmApplication).container
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onCreate() {
        super.onCreate()
        createAlarmChannel(this)
        scope.launch {
            container.ringing.alarms.collect { alarms ->
                if (alarms.isEmpty()) {
                    stopPlayback()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, notification(alarms.first()))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val alarm = container.ringing.alarms.value.firstOrNull()
        if (alarm == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(alarm))
        if (player == null) {
            startPlayback()
        }
        return START_NOT_STICKY
    }

    private fun startPlayback() {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val media = MediaPlayer()
        player = media
        try {
            media.setAudioAttributes(attributes)
            media.setDataSource(this, sound)
            media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            media.isLooping = true
            media.setOnPreparedListener {
                it.start()
                scope.launch { container.reportIssue(AlarmIssue.NONE) }
            }
            media.setOnErrorListener { _, _, _ ->
                scope.launch { container.reportIssue(AlarmIssue.PLAYBACK_FAILED) }
                true
            }
            media.prepareAsync()
        } catch (_: IOException) {
            scope.launch { container.reportIssue(AlarmIssue.PLAYBACK_FAILED) }
        } catch (_: SecurityException) {
            scope.launch { container.reportIssue(AlarmIssue.PLAYBACK_FAILED) }
        }
        vibrator = getSystemService(Vibrator::class.java).also {
            vibrateAlarm(it, attributes)
        }
    }

    private fun notification(alarm: RingingAlarm): Notification {
        val activity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, AlarmActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismiss = actionIntent("dismiss", DISMISS_REQUEST, alarm)
        val snooze = actionIntent("snooze", SNOOZE_REQUEST, alarm)
        return Notification.Builder(this, ALARM_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alarm.title)
            .setContentText("Meeting alarm · Snooze for 1 minute or dismiss")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(activity)
            .apply {
                if (deviceAccess(
                        this@AlarmRingingService
                    ).fullScreen
                ) {
                    setFullScreenIntent(activity, true)
                }
            }
            .addAction(Notification.Action.Builder(null, "Dismiss", dismiss).build())
            .addAction(Notification.Action.Builder(null, "Snooze · 1 min", snooze).build())
            .build()
    }

    private fun actionIntent(action: String, request: Int, alarm: RingingAlarm): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            request,
            Intent(this, AlarmActionReceiver::class.java).setAction(action)
                .setData("${alarm.trigger.actionKey}/$action".toUri())
                .putExtra("actionKey", alarm.trigger.actionKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun stopPlayback() {
        player?.setOnPreparedListener(null)
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    override fun onDestroy() {
        stopPlayback()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

private const val VIBRATE_MILLIS = 600L
private const val SILENT_MILLIS = 400L

// API 26–32 require the audio-attributes overload for alarm-class vibration.
@Suppress("DEPRECATION")
private fun vibrateAlarm(vibrator: Vibrator, audio: AudioAttributes) {
    val effect = VibrationEffect.createWaveform(longArrayOf(0, VIBRATE_MILLIS, SILENT_MILLIS), 0)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        vibrator.vibrate(
            effect,
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
        )
    } else {
        vibrator.vibrate(effect, audio)
    }
}

fun createAlarmChannel(context: android.content.Context) {
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(
            ALARM_CHANNEL,
            "Meeting alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alarm alerts for calendars you select"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
    )
}
