package com.openping.app.core.model

import com.openping.app.core.network.RouteMetrics

enum class BoostStep(val label: String, val index: Int) {
    IDLE("Ready", 0),
    CHECKING_NETWORK("Checking network connectivity", 1),
    SELECTING_RELAY("Probing & selecting best relay", 2),
    AWAITING_DIRECT_CHOICE("Direct route is faster", 2),
    CONNECTING_VPN("Connecting gaming VPN", 3),
    VERIFYING_TUNNEL("Verifying tunnel connectivity", 4),
    OPTIMIZING_DEVICE("Activating supported optimizations", 5),
    LAUNCHING_GAME("Launching game", 6),
    MONITORING_ACTIVE("Monitoring active session", 7),
    ERROR("Boost interrupted", 0)
}

data class RouteComparison(
    val direct: RouteMetrics,
    val relay: RelayNode,
    val reason: String
)

data class BoostSessionState(
    val step: BoostStep = BoostStep.IDLE,
    val statusMessage: String = "Tap BOOST & PLAY to check routes and prepare your game.",
    val vpnConnected: Boolean = false,
    val isDirectPlayMode: Boolean = false,
    val lastCacheBytesCleared: Long = 0L,
    val redundancyStatus: String = "Standby",
    val comparison: RouteComparison? = null,
    val errorDetail: String? = null
)
