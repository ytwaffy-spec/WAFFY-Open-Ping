package com.openping.app.data

import android.content.Context
import com.openping.app.core.model.RelayNode
import com.openping.app.core.network.RouteMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Manages user-configured regional relay endpoints.
 * Pre-seeded with the user's Node.js relay endpoint (s2.spinex.cloud:19201)
 * with UNPROBED metrics — no fabricated latencies.
 */
class RelayRepository(context: Context) {
    private val prefs = context.getSharedPreferences("openping_relays", Context.MODE_PRIVATE)

    private val _relays = MutableStateFlow(loadRelays())
    val relays: StateFlow<List<RelayNode>> = _relays.asStateFlow()

    private fun defaultRelays(): List<RelayNode> = listOf(
        RelayNode(
            id = "aws-mumbai-primary",
            name = "AWS Mumbai Relay",
            host = "3.110.166.94",
            port = 25565,
            region = "Mumbai (ap-south-1)",
            isUserAdded = true
        ),
        RelayNode(
            id = "spinex-secondary",
            name = "Spinex Node Relay",
            host = "rice.spinex.cloud",
            port = 25565,
            region = "Custom Host",
            isUserAdded = true
        )
    )

    private fun loadRelays(): List<RelayNode> {
        val raw = prefs.getString(KEY_RELAYS_JSON, null) ?: return defaultRelays()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<RelayNode>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    RelayNode(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        host = obj.getString("host"),
                        port = obj.getInt("port"),
                        region = obj.optString("region", "Custom")
                    )
                )
            }
            if (list.isEmpty()) {
                defaultRelays()
            } else {
                // Ensure the primary AWS Mumbai relay is present even after upgrading from an older APK.
                if (list.none { it.host == "3.110.166.94" && it.port == 25565 }) {
                    list.add(0, defaultRelays().first())
                    persist(list)
                }
                list
            }
        } catch (_: Exception) {
            defaultRelays()
        }
    }

    private fun persist(list: List<RelayNode>) {
        val arr = JSONArray()
        list.forEach { relay ->
            arr.put(
                JSONObject().apply {
                    put("id", relay.id)
                    put("name", relay.name)
                    put("host", relay.host)
                    put("port", relay.port)
                    put("region", relay.region)
                }
            )
        }
        prefs.edit().putString(KEY_RELAYS_JSON, arr.toString()).apply()
    }

    fun addRelay(name: String, host: String, port: Int, region: String): RelayNode {
        val node = RelayNode(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { host.trim() },
            host = host.trim(),
            port = port.coerceIn(1, 65535),
            region = region.trim().ifEmpty { "Custom" },
            isUserAdded = true
        )
        val updated = _relays.value + node
        _relays.value = updated
        persist(updated)
        return node
    }

    fun removeRelay(relayId: String) {
        val updated = _relays.value.filterNot { it.id == relayId }
        _relays.value = updated
        persist(updated)
    }

    fun updateMetrics(relayId: String, metrics: RouteMetrics) {
        _relays.value = _relays.value.map { relay ->
            if (relay.id == relayId) relay.copy(metrics = metrics) else relay
        }
    }

    companion object {
        private const val KEY_RELAYS_JSON = "relays_json"
    }
}
