package com.openping.app.core.network

/**
 * Detects unstable network paths using RTT spike frequency, burst loss, and consecutive timeouts.
 */
class PathStabilityDetector(
    private val spikeMultiplier: Double = 2.0,
    private val minSpikeAbsoluteMs: Double = 25.0,
    private val spikesThreshold: Int = 2,
    private val lossThresholdPct: Double = 3.0,
    private val maxConsecutiveTimeouts: Int = 2
) {
    data class StabilityStatus(val isUnstable: Boolean, val reason: String?)

    private var consecutiveTimeouts = 0

    fun reset() {
        consecutiveTimeouts = 0
    }

    fun recordTimeout() {
        consecutiveTimeouts += 1
    }

    fun recordReply() {
        consecutiveTimeouts = 0
    }

    fun evaluate(recentRttSeries: List<Double>, packetLossPct: Double?): StabilityStatus {
        if (consecutiveTimeouts >= maxConsecutiveTimeouts) {
            return StabilityStatus(true, "$consecutiveTimeouts consecutive timeouts")
        }
        if (packetLossPct != null && packetLossPct >= lossThresholdPct) {
            return StabilityStatus(true, "High packet loss (${"%.1f".format(packetLossPct)}%)")
        }
        if (recentRttSeries.size >= 5) {
            val sorted = recentRttSeries.sorted()
            val median = sorted[sorted.size / 2]
            val threshold = maxOf(median * spikeMultiplier, median + minSpikeAbsoluteMs)
            val tail = recentRttSeries.takeLast(10)
            val spikes = tail.count { it > threshold }
            if (spikes >= spikesThreshold) {
                return StabilityStatus(true, "$spikes latency spikes detected")
            }
        }
        return StabilityStatus(false, null)
    }
}
