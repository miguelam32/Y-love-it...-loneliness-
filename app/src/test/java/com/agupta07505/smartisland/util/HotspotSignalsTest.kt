package com.agupta07505.smartisland.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotSignalsTest {
    @Test
    fun anInterfaceLeftUpDoesNotKeepTheHotspotOnOnceTheFlagWorks() {
        val signals = HotspotSignals()
        assertTrue(signals.isOn(flag = true, apInterfaceUp = true))
        assertFalse(signals.isOn(flag = false, apInterfaceUp = true))
        assertTrue(signals.isSurelyOff(false))
    }

    @Test
    fun theOffBroadcastBeatsAnInterfaceLeftUpWhenTheFlagIsBlocked() {
        val signals = HotspotSignals()
        assertTrue(signals.isOn(flag = null, apInterfaceUp = true))
        signals.onApState(HotspotSignals.AP_DISABLED)
        assertFalse(signals.isOn(flag = null, apInterfaceUp = true))
        assertTrue(signals.isSurelyOff(null))
        signals.onApState(HotspotSignals.AP_ENABLED)
        assertTrue(signals.isOn(flag = null, apInterfaceUp = false))
    }

    @Test
    fun withNothingBetterTheInterfaceDecidesButIsNeverCertain() {
        val signals = HotspotSignals()
        assertTrue(signals.isOn(flag = false, apInterfaceUp = true))
        assertFalse(signals.isOn(flag = false, apInterfaceUp = false))
        assertFalse(signals.isSurelyOff(false))
    }
}
