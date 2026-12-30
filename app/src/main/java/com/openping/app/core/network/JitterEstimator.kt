package com.openping.app.core.network

import kotlin.math.abs
import kotlin.math.ceil

/**
 * Sliding-window latency, packet-loss, and RFC 3550 interarrival jitter estimator.
 */
class JitterEstimator(private val windowSize: Int = 30) {
    private val rttWindow = ArrayDeque<Double>()
    private val outcomeWindow = ArrayDeque<Boolean>() // true = received, false = lost
    private var lastRttMs: Double? = null
    private var jitterMs: Double = 0.0
    private var totalSent: Int = 0
    private var totalReceived: Int = 0

    fun reset() {
        rttWindow.clear()
        outcomeWindow.clear()
        lastRttMs = null
        jitterMs = 0.0
        totalSent = 0
        totalReceived = 0
    }

    fun recordSuccess(rttMs: Double) {
        val clamped = rttMs.coerceAtLeast(0.0)
        totalSent += 1
        totalReceived += 1

        lastRttMs?.let { prev ->
            val transitDelta = abs(clamped - prev)
            // RFC 3550 smoothing formula: J(i) = J(i-1) + (|D(i-1,i)| - J(i-1)) / 16
            jitterMs += (transitDelta - jitterMs) / 16.0
        }
        lastRttMs = clamped

        if (rttWindow.size >= windowSize) rttWindow.removeFirst()
        rttWindow.addLast(clamped)

        if (outcomeWindow.size >= windowSize) outcomeWindow.removeFirst()
        outcomeWindow.addLast(true)
    }

    fun recordLoss() {
        totalSent += 1
        if (outcomeWindow.size >= windowSize) outcomeWindow.removeFirst()
        outcomeWindow.addLast(false)
    }

    fun avgRttMs(): Double? = if (rttWindow.isEmpty()) null else rttWindow.average()

    fun minRttMs(): Double? = rttWindow.minOrNull()

    fun p95RttMs(): Double? {
        if (rttWindow.isEmpty()) return null
        val sorted = rttWindow.sorted()
        val idx = (ceil(sorted.size * 0.95).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    fun jitterMs(): Double? = if (rttWindow.isEmpty()) null else jitterMs

    fun packetLossPct(): Double? {
        if (outcomeWindow.isEmpty()) return null
        val lost = outcomeWindow.count { !it }
        return (lost.toDouble() / outcomeWindow.size.toDouble()) * 100.0
    }

    fun recentRttSeries(limit: Int = 20): List<Double> = rttWindow.toList().takeLast(limit)

    fun samplesCount(): Int = totalReceived

    fun sentCount(): Int = totalSent
}
