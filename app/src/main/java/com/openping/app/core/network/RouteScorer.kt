package com.openping.app.core.network

/**
 * Composite route scorer based strictly on real measured RTT, jitter, packet loss, and stability.
 * Lower score is better.
 */
object RouteScorer {
    const val DIRECT_HYSTERESIS_MARGIN = 5.0

    fun computeScore(
        avgRttMs: Double?,
        jitterMs: Double?,
        packetLossPct: Double?,
        isUnstable: Boolean,
        health: RelayHealth
    ): Double {
        if (health == RelayHealth.UNREACHABLE || avgRttMs == null) {
            return Double.POSITIVE_INFINITY
        }
        val j = jitterMs ?: 0.0
        val loss = packetLossPct ?: 0.0
        val stabilityPenalty = if (isUnstable) 18.0 else 0.0
        val degradedPenalty = if (health == RelayHealth.DEGRADED) 12.0 else 0.0
        return avgRttMs + (2.5 * j) + (12.0 * loss) + stabilityPenalty + degradedPenalty
    }

    fun computeGrade(score: Double, health: RelayHealth): RouteGrade {
        if (health == RelayHealth.UNREACHABLE || !score.isFinite()) return RouteGrade.UNREACHABLE
        return when {
            score <= 45.0 -> RouteGrade.EXCELLENT
            score <= 80.0 -> RouteGrade.GOOD
            score <= 130.0 -> RouteGrade.FAIR
            else -> RouteGrade.POOR
        }
    }

    /**
     * Returns true if the direct connection is equal to or better than the relay
     * (within hysteresis margin so OpenPing never forces traffic onto a worse relay).
     */
    fun shouldPreferDirect(direct: RouteMetrics, relay: RouteMetrics): Boolean {
        if (relay.health == RelayHealth.UNREACHABLE || !relay.hasMeasurements) return true
        if (!direct.hasMeasurements || !direct.score.isFinite()) return false
        return direct.score <= relay.score + DIRECT_HYSTERESIS_MARGIN
    }
}
