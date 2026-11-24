package com.ellenox.calendaralarm.application

import org.junit.Assert.assertEquals
import org.junit.Test

class RestartCheckTest {
    private val installed = StoredSettings()

    @Test fun `first open only records the current boot`() {
        val opened = recordAppOpened(installed, 4)
        assertEquals(4, opened.lastBoot)
        assertEquals(RestartCheck.UNTESTED, opened.restartCheck)
        assertEquals(opened, recordAppOpened(opened, 4))
    }

    @Test fun `a boot broadcast after restart proves autostart works`() {
        val booted = recordBootBroadcast(recordAppOpened(installed, 4), 5)
        assertEquals(RestartCheck.WORKING, booted.restartCheck)
        assertEquals(booted, recordAppOpened(booted, 5))
    }

    @Test fun `opening after a restart no receiver saw reports blocked`() {
        val working = recordBootBroadcast(installed, 5)
        val blocked = recordAppOpened(working, 6)
        assertEquals(RestartCheck.BLOCKED, blocked.restartCheck)
        assertEquals(6, blocked.lastBoot)
        // Stays visible across later opens until a restart is handled.
        assertEquals(RestartCheck.BLOCKED, recordAppOpened(blocked, 6).restartCheck)
    }

    @Test fun `a late boot receiver corrects an early open`() {
        val early = recordAppOpened(recordBootBroadcast(installed, 5), 6)
        assertEquals(RestartCheck.WORKING, recordBootBroadcast(early, 6).restartCheck)
    }
}
