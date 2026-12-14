package com.pvolkov.imsforpixel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotStatusLogicTest {

    @Test
    fun imsUnknownWhenFileMissing() {
        val state = SlotStatusLogic.imsState(
            fileLastModified = null,
            content = null,
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.ImsState.Unknown, state)
    }

    @Test
    fun imsUnknownWhenFileOlderThanBoot() {
        val state = SlotStatusLogic.imsState(
            fileLastModified = 500L,
            content = "true",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.ImsState.Unknown, state)
    }

    @Test
    fun imsRegisteredOnNrWhenTransportPresent() {
        val reading = SlotStatusLogic.readIms(
            fileLastModified = 2_000L,
            content = "true|nr",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.ImsState.Registered, reading.state)
        assertEquals(SlotStatus.ImsTransport.Nr, reading.transport)
    }

    @Test
    fun imsRegisteredWithoutTransportStaysUnknownTech() {
        val reading = SlotStatusLogic.readIms(
            fileLastModified = 2_000L,
            content = "true",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.ImsState.Registered, reading.state)
        assertEquals(SlotStatus.ImsTransport.Unknown, reading.transport)
    }

    @Test
    fun transportFromTechMapsLteWifiAndNr() {
        assertEquals(SlotStatus.ImsTransport.Lte, SlotStatusLogic.transportFromTech(0))
        assertEquals(SlotStatus.ImsTransport.Wifi, SlotStatusLogic.transportFromTech(1))
        assertEquals(SlotStatus.ImsTransport.Nr, SlotStatusLogic.transportFromTech(3))
        assertEquals(SlotStatus.ImsTransport.Unknown, SlotStatusLogic.transportFromTech(null))
    }

    @Test
    fun imsRegisteredWhenFileWrittenAfterBoot() {
        val state = SlotStatusLogic.imsState(
            fileLastModified = 2_000L,
            content = "true",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.ImsState.Registered, state)
    }

    @Test
    fun imsNotRegisteredWhenFileWrittenAfterBoot() {
        val state = SlotStatusLogic.imsState(
            fileLastModified = 2_000L,
            content = "false",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.ImsState.NotRegistered, state)
    }

    @Test
    fun configAppliedFromSentinelEvenIfFileMissing() {
        val applied = SlotStatusLogic.isConfigApplied(
            liveAvailable = true,
            hasSentinelKey = true,
            sentinelValue = true,
            fileApplied = false,
            liveMatchesPrefs = false,
        )
        assertTrue(applied)
    }

    @Test
    fun configNotAppliedWhenSentinelFalse() {
        val applied = SlotStatusLogic.isConfigApplied(
            liveAvailable = true,
            hasSentinelKey = true,
            sentinelValue = false,
            fileApplied = true,
            liveMatchesPrefs = true,
        )
        assertFalse(applied)
    }

    @Test
    fun configFallsBackToFileWhenLiveConfigUnavailable() {
        val applied = SlotStatusLogic.isConfigApplied(
            liveAvailable = false,
            hasSentinelKey = false,
            sentinelValue = false,
            fileApplied = true,
            liveMatchesPrefs = false,
        )
        assertTrue(applied)
    }

    @Test
    fun wfcUserOnAfterBoot() {
        val setting = SlotStatusLogic.readUserSetting(
            fileLastModified = 2_000L,
            content = "true",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.UserSetting.On, setting)
    }

    @Test
    fun wfcUserUnknownWhenOlderThanBoot() {
        val setting = SlotStatusLogic.readUserSetting(
            fileLastModified = 500L,
            content = "false",
            bootTimeMillis = 1_000L,
        )
        assertEquals(SlotStatus.UserSetting.Unknown, setting)
    }

    @Test
    fun configUsesHeuristicWhenNoSentinel() {
        val applied = SlotStatusLogic.isConfigApplied(
            liveAvailable = true,
            hasSentinelKey = false,
            sentinelValue = false,
            fileApplied = true,
            liveMatchesPrefs = true,
        )
        assertTrue(applied)
    }

    @Test
    fun imsFreshByBootCountEvenIfClockShiftedBackwards() {
        val content = SlotStatusLogic.formatWithBootCount("true|wifi", bootCount = 12)
        val reading = SlotStatusLogic.readIms(
            fileLastModified = 500L, // older than bootTimeMillis due to NTP shift
            content = content,
            bootTimeMillis = 10_000L,
            currentBootCount = 12,
        )
        assertEquals(SlotStatus.ImsState.Registered, reading.state)
        assertEquals(SlotStatus.ImsTransport.Wifi, reading.transport)
    }

    @Test
    fun imsUnknownWhenBootCountChanged() {
        val content = SlotStatusLogic.formatWithBootCount("true|lte", bootCount = 12)
        val reading = SlotStatusLogic.readIms(
            fileLastModified = 20_000L,
            content = content,
            bootTimeMillis = 10_000L,
            currentBootCount = 13,
        )
        assertEquals(SlotStatus.ImsState.Unknown, reading.state)
    }

    @Test
    fun wfcUserSettingRespectsBootCount() {
        val content = SlotStatusLogic.formatWithBootCount("true", bootCount = 5)
        assertEquals(
            SlotStatus.UserSetting.On,
            SlotStatusLogic.readUserSetting(
                fileLastModified = 100L,
                content = content,
                bootTimeMillis = 10_000L,
                currentBootCount = 5,
            ),
        )
        assertEquals(
            SlotStatus.UserSetting.Unknown,
            SlotStatusLogic.readUserSetting(
                fileLastModified = 20_000L,
                content = content,
                bootTimeMillis = 10_000L,
                currentBootCount = 6,
            ),
        )
    }
}
