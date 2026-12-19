package com.hualala.linyu.ui

import org.junit.Assert.*
import org.junit.Test

class IslandAccessTest {
    @Test fun notificationsFirst() {
        assertEquals(IslandStep.REQUEST, islandStep(36, false, false, false))
        assertEquals(IslandStep.NOTIFICATION_SETTINGS, islandStep(36, false, true, false))
    }
    @Test fun withNotificationsOnlyOpenLiveSettings() {
        assertEquals(IslandStep.LIVE_SETTINGS, islandStep(36, true, true, false))
    }
    @Test fun grantedNeverPrompts() {
        assertEquals(IslandStep.READY, islandStep(36, true, true, true))
    }
    @Test fun olderDevicesNeverOpenUnsupportedSettings() {
        assertEquals(IslandStep.READY, islandStep(35, true, true, false))
        assertEquals(IslandStep.REQUEST, islandStep(33, false, false, false))
        assertEquals(IslandStep.NOTIFICATION_SETTINGS, islandStep(32, false, false, false))
    }
    @Test fun noRepeatOrInterruption() {
        assertTrue(showIslandIntro(false,true,IslandStep.REQUEST))
        assertFalse(showIslandIntro(true,true,IslandStep.REQUEST))
        assertFalse(showIslandIntro(false,false,IslandStep.LIVE_SETTINGS))
        assertFalse(showIslandIntro(false,true,IslandStep.READY))
    }
    @Test fun reenableAfterUpdatePromptsOncePerVersion() {
        assertTrue(showIslandReenableAfterUpdate(true, true, IslandStep.LIVE_SETTINGS, true, 451, 452))
        assertTrue(showIslandReenableAfterUpdate(true, true, IslandStep.NOTIFICATION_SETTINGS, true, 0, 452))
        assertTrue(showIslandReenableAfterUpdate(true, true, IslandStep.LIVE_SETTINGS, false, 0, 452, lastTrackedVersion = 0))
        assertFalse(showIslandReenableAfterUpdate(true, true, IslandStep.LIVE_SETTINGS, true, 452, 452))
        assertFalse(showIslandReenableAfterUpdate(true, true, IslandStep.LIVE_SETTINGS, false, 0, 452, lastTrackedVersion = 451))
        assertFalse(showIslandReenableAfterUpdate(true, true, IslandStep.READY, true, 0, 452))
        assertFalse(showIslandReenableAfterUpdate(true, false, IslandStep.LIVE_SETTINGS, true, 0, 452))
    }
}