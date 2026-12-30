package com.openping.app

import com.openping.app.core.model.RelayNode
import com.openping.app.core.network.RelayHealth
import com.openping.app.core.network.RelaySelector
import com.openping.app.core.network.RouteMetrics
import com.openping.app.core.protocol.RedundancyController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelaySelectorAndRedundancyTest {
    @Test
    fun selectorAppliesAntiFlapBeforeSwitching() {
        val selector = RelaySelector(switchAdvantageRatio = 0.15, minAbsoluteGainMs = 8.0, requiredConfirmations = 3)
        val current = RelayNode("a", "A", "1.1.1.1", 19201, "R1", metrics = RouteMetrics(samplesCount = 5, avgRttMs = 80.0, health = RelayHealth.HEALTHY, score = 80.0))
        val better = RelayNode("b", "B", "2.2.2.2", 19201, "R2", metrics = RouteMetrics(samplesCount = 5, avgRttMs = 40.0, health = RelayHealth.HEALTHY, score = 40.0))

        val r1 = selector.select(listOf(current, better), "a", true)
        assertFalse(r1.switched)
        assertEquals("a", r1.primary?.id)

        val r2 = selector.select(listOf(current, better), "a", true)
        assertFalse(r2.switched)

        val r3 = selector.select(listOf(current, better), "a", true)
        assertTrue(r3.switched)
        assertEquals("b", r3.primary?.id)
    }

    @Test
    fun redundancyTriggersOnLossAndRespectsBatterySaver() {
        val ctrl = RedundancyController(enableLossThresholdPct = 2.0, disableLossThresholdPct = 0.5, cooldownWindowsRequired = 2)
        val low = ctrl.evaluate(userEnabled = true, packetLossPct = 0.2, isUnstable = false, batteryPercent = 80, isCharging = false, isPowerSaveMode = false)
        assertFalse(low.shouldDuplicate)

        val high = ctrl.evaluate(userEnabled = true, packetLossPct = 3.5, isUnstable = false, batteryPercent = 80, isCharging = false, isPowerSaveMode = false)
        assertTrue(high.shouldDuplicate)
        assertEquals(2, high.copies)

        val saver = ctrl.evaluate(userEnabled = true, packetLossPct = 5.0, isUnstable = true, batteryPercent = 15, isCharging = false, isPowerSaveMode = false)
        assertFalse(saver.shouldDuplicate)
    }
}
