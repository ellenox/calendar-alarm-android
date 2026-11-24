package com.ellenox.calendaralarm.application

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestartGuideTest {
    @Test fun `manufacturer and brand map to their OS family`() {
        assertEquals(PhoneMaker.XIAOMI, phoneMaker("Xiaomi", "Redmi"))
        assertEquals(PhoneMaker.XIAOMI, phoneMaker("Xiaomi", "POCO"))
        assertEquals(PhoneMaker.HUAWEI, phoneMaker("HUAWEI", "HUAWEI"))
        assertEquals(PhoneMaker.HONOR, phoneMaker("HONOR", "HONOR"))
        assertEquals(PhoneMaker.HONOR, phoneMaker("HUAWEI", "HONOR"))
        assertEquals(PhoneMaker.REALME, phoneMaker("realme", "realme"))
        assertEquals(PhoneMaker.ONEPLUS, phoneMaker("OnePlus", "OnePlus"))
        assertEquals(PhoneMaker.OPPO, phoneMaker("OPPO", "OPPO"))
        assertEquals(PhoneMaker.VIVO, phoneMaker("vivo", "iQOO"))
        assertEquals(PhoneMaker.SAMSUNG, phoneMaker("samsung", "samsung"))
        assertEquals(PhoneMaker.ASUS, phoneMaker("asus", "asus"))
        assertEquals(PhoneMaker.TRANSSION, phoneMaker("INFINIX MOBILITY LIMITED", "Infinix"))
        assertEquals(PhoneMaker.OTHER, phoneMaker("Google", "google"))
        assertEquals(PhoneMaker.OTHER, phoneMaker("", ""))
    }

    @Test fun `every guide ends by asking for a restart test and links a reference`() {
        PhoneMaker.entries.forEach { maker ->
            val guide = restartGuide(maker)
            assertEquals(maker, guide.maker)
            assertTrue(guide.steps.size >= 2)
            assertTrue(guide.steps.last().startsWith("To check, restart your phone"))
            assertTrue(guide.referencePage.startsWith("https://dontkillmyapp.com/"))
        }
        val realme = restartGuide(PhoneMaker.REALME)
        assertEquals("https://dontkillmyapp.com/realme", realme.referencePage)
    }
}
