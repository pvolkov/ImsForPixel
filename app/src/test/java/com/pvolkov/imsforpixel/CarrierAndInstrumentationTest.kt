package com.pvolkov.imsforpixel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierAndInstrumentationTest {

    @Test
    fun sanitizeOperatorNameRemovesVowifiSuffixes() {
        assertEquals("MTS", CarrierInfo.sanitizeOperatorName("MTS VoWiFi"))
        assertEquals("Beeline", CarrierInfo.sanitizeOperatorName("Beeline - Vo-Wi-Fi"))
        assertEquals("MegaFon", CarrierInfo.sanitizeOperatorName("MegaFon VoWifi"))
        assertEquals("Tele2", CarrierInfo.sanitizeOperatorName("  Tele2  "))
    }

    @Test
    fun instrumentCommandUsesNoRestartOnAndroid11Plus() {
        val cmd = InstrumentationHelper.instrumentCommand(clear = false, slot = 0, sdkInt = 30)
        assertTrue(cmd.startsWith("am instrument -w --no-restart "))
        assertTrue(cmd.contains("-e clear false -e slot 0"))
        assertTrue(cmd.endsWith("com.pvolkov.imsforpixel/com.pvolkov.imsforpixel.BrokerInstrumentation"))
    }

    @Test
    fun instrumentCommandBackgroundsOnAndroid10AndBelow() {
        val cmd = InstrumentationHelper.instrumentCommand(clear = true, slot = null, sdkInt = 29)
        assertTrue(cmd.startsWith("nohup am instrument -w "))
        assertTrue(cmd.contains("-e clear true "))
        assertFalse(cmd.contains("-e slot"))
        assertTrue(cmd.endsWith("> /dev/null 2>&1 &"))
    }
}
