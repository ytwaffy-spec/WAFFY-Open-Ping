package com.openping.app

import com.openping.app.core.network.JitterEstimator
import com.openping.app.core.network.RelayHealth
import com.openping.app.core.network.RouteGrade
import com.openping.app.core.network.RouteMetrics
import com.openping.app.core.network.RouteScorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JitterAndScorerTest {
    @Test
    fun rfc3550JitterAndLossAreAccurate() {
        val est = JitterEstimator(windowSize = 10)
        est.recordSuccess(20.0)
        est.recordSuccess(36.0) // |36 - 20| / 16 = 1.0
        est.recordLoss()
        assertEquals(1.0, est.jitterMs()!!, 0.001)
        assertEquals(28.0, est.avgRttMs()!!, 0.001)
        assertEquals(33.333, est.packetLossPct()!!, 0.01)
    }

    @Test
    fun shouldPreferDirectWhenRelayIsWorse() {
        val direct = RouteMetrics(samplesCount = 5, avgRttMs = 35.0, jitterMs = 2.0, packetLossPct = 0.0, health = RelayHealth.HEALTHY, score = 40.0, grade = RouteGrade.EXCELLENT)
        val slowerRelay = RouteMetrics(samplesCount = 5, avgRttMs = 70.0, jitterMs = 4.0, packetLossPct = 1.0, health = RelayHealth.HEALTHY, score = 92.0, grade = RouteGrade.FAIR)
        val fasterRelay = RouteMetrics(samplesCount = 5, avgRttMs = 22.0, jitterMs = 1.0, packetLossPct = 0.0, health = RelayHealth.HEALTHY, score = 24.5, grade = RouteGrade.EXCELLENT)

        assertTrue(RouteScorer.shouldPreferDirect(direct, slowerRelay))
        assertFalse(RouteScorer.shouldPreferDirect(direct, fasterRelay))
    }
}
