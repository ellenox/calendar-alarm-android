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
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.net.toUri
import com.ellenox.calendaralarm.AlarmActivity
import com.ellenox.calendaralarm.CalendarAlarmApplication
import com.ellenox.calendaralarm.R
import com.ellenox.calendaralarm.application.AlarmIssue
import com.ellenox.calendaralarm.application.AlarmSound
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
    private var boost: LoudnessEnhancer? = null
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
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            playAudio(alarm.sound, attributes)
            vibrator = getSystemService(Vibrator::class.java).also {
                vibrateAlarm(it, attributes)
            }
        }
        return START_NOT_STICKY
    }

    private fun playAudio(sound: AlarmSound, attributes: AudioAttributes) {
        val source = when (sound) {
            AlarmSound.DEVICE_DEFAULT -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            AlarmSound.BELL -> "android.resource://$packageName/${R.raw.bell}".toUri()
            AlarmSound.CHIME -> "android.resource://$packageName/${R.raw.chime}".toUri()
        }
        val media = MediaPlayer()
        player = media
        try {
            media.setAudioAttributes(attributes)
            media.setDataSource(this, source)
            media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            media.isLooping = true
            media.setOnPreparedListener {
                boost = alarmBoost(sound, it.audioSessionId)
                it.start()
                scope.launch { container.reportIssue(AlarmIssue.NONE) }
            }
            media.setOnErrorListener { _, _, _ ->
                playbackFailed(media, sound, attributes)
                true
            }
            media.prepareAsync()
        } catch (_: IOException) {
            playbackFailed(media, sound, attributes)
        } catch (_: SecurityException) {
            playbackFailed(media, sound, attributes)
        }
    }

    private fun playbackFailed(media: MediaPlayer, sound: AlarmSound, attributes: AudioAttributes) {
        if (player !== media) return
        releasePlayer()
        if (sound == AlarmSound.DEVICE_DEFAULT) {
            scope.launch { container.reportIssue(AlarmIssue.PLAYBACK_FAILED) }
        } else {
            playAudio(AlarmSound.DEVICE_DEFAULT, attributes)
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
            .setContentText("Snooze for 1 minute or dismiss")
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

    private fun releasePlayer() {
        boost?.release()
        boost = null
        player?.setOnPreparedListener(null)
        player?.release()
        player = null
    }

    private fun stopPlayback() {
        releasePlayer()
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

private const val DEFAULT_GAIN_MILLIBELS = 700

internal fun alarmBoost(sound: AlarmSound, session: Int): LoudnessEnhancer? {
    // Session zero targets the global mix. Only boost this player's device tone.
    if (sound != AlarmSound.DEVICE_DEFAULT || session <= 0) return null
    var effect: LoudnessEnhancer? = null
    // Some Android implementations throw plain RuntimeException during effect initialization.
    val enabled = runCatching {
        val enhancer = LoudnessEnhancer(session)
        effect = enhancer
        enhancer.setTargetGain(DEFAULT_GAIN_MILLIBELS)
        enhancer.setEnabled(true) == AudioEffect.SUCCESS
    }.getOrElse { error ->
        if (error !is RuntimeException) throw error
        Log.w("AlarmSound", "Boost unavailable: ${error.javaClass.simpleName}")
        false
    }
    if (!enabled) effect?.release()
    return effect.takeIf { enabled }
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
