package com.openping.app.core.model

import com.openping.app.core.network.RouteMetrics

data class RelayNode(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val region: String,
    val isUserAdded: Boolean = true,
    val metrics: RouteMetrics = RouteMetrics()
) {
    val endpointLabel: String get() = "$host:$port"
}
