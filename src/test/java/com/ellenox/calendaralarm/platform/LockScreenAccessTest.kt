package com.ellenox.calendaralarm.platform

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenAccessTest {
    @Test fun `supported lock screen permission requires an explicit grant`() {
        assertFalse(hasLockScreenAccess(true, LockScreenPermission.DENIED))
        assertTrue(hasLockScreenAccess(true, LockScreenPermission.ALLOWED))
    }

    @Test fun `OEM grant cannot replace missing standard access`() {
        assertFalse(hasLockScreenAccess(false, LockScreenPermission.ALLOWED))
    }

    @Test fun `unsupported additional permission uses standard permission result`() {
        assertTrue(hasLockScreenAccess(true, LockScreenPermission.UNSUPPORTED))
        assertFalse(hasLockScreenAccess(false, LockScreenPermission.UNSUPPORTED))
    }

    @Test fun `unreadable permission never becomes an assumed grant`() {
        assertFalse(hasLockScreenAccess(true, LockScreenPermission.UNAVAILABLE))
    }
}
