package com.ellenox.calendaralarm.platform

import android.media.MediaPlayer
import com.ellenox.calendaralarm.application.AlarmSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

class AlarmSoundDeviceTest {
    @Test fun onlyDeviceDefaultGetsExtraGainOnSupportedDevices() {
        val media = MediaPlayer()
        try {
            val session = media.audioSessionId
            assertNull(alarmBoost(AlarmSound.BELL, session))
            assertNull(alarmBoost(AlarmSound.CHIME, session))
            assertNull(alarmBoost(AlarmSound.DEVICE_DEFAULT, 0))
            val effect = alarmBoost(AlarmSound.DEVICE_DEFAULT, session)
            assumeNotNull(effect)
            try {
                assertTrue(requireNotNull(effect).enabled)
                assertEquals(700f, effect.targetGain, 1f)
            } finally {
                effect?.release()
            }
        } finally {
            media.release()
        }
    }
}
