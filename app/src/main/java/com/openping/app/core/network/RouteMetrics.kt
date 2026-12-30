package com.openping.app.core.network

/**
 * Real measured telemetry for a single network route (direct or relay).
 * Nullable numeric fields explicitly represent "not yet measured" instead of fake zeros.
 */
enum class RelayHealth {
    UNPROBED,
    HEALTHY,
    DEGRADED,
    UNREACHABLE
}

enum class RouteGrade {
    UNKNOWN,
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    UNREACHABLE
}

data class RouteMetrics(
    val samplesCount: Int = 0,
    val sentCount: Int = 0,
    val avgRttMs: Double? = null,
    val minRttMs: Double? = null,
    val p95RttMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPct: Double? = null,
    val isUnstable: Boolean = false,
    val stabilityReason: String? = null,
    val health: RelayHealth = RelayHealth.UNPROBED,
    val score: Double = Double.POSITIVE_INFINITY,
    val grade: RouteGrade = RouteGrade.UNKNOWN,
    val recentRttSeries: List<Double> = emptyList(),
    val lastUpdatedMs: Long = 0L
) {
    val hasMeasurements: Boolean get() = samplesCount > 0 && avgRttMs != null
}
