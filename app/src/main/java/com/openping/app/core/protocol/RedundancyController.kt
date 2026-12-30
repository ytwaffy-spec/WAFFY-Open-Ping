package com.openping.app.core.protocol

/**
 * Adaptive UDP packet redundancy controller.
 *
 * Off by default to conserve battery and mobile data. Enables 2x packet duplication
 * only when measured packet loss or instability justifies it AND battery policy permits.
 */
class RedundancyController(
    private val enableLossThresholdPct: Double = 2.0,
    private val disableLossThresholdPct: Double = 0.5,
    private val cooldownWindowsRequired: Int = 10
) {
    data class Decision(
        val shouldDuplicate: Boolean,
        val copies: Int,
        val reason: String
    )

    private var active = false
    private var healthyStreak = 0

    fun evaluate(
        userEnabled: Boolean,
        packetLossPct: Double,
        isUnstable: Boolean,
        batteryPercent: Int,
        isCharging: Boolean,
        isPowerSaveMode: Boolean
    ): Decision {
        if (!userEnabled) {
            active = false
            healthyStreak = 0
            return Decision(false, 1, "Redundancy disabled by user")
        }

        if (isPowerSaveMode || (!isCharging && batteryPercent in 0..19)) {
            active = false
            healthyStreak = 0
            return Decision(false, 1, "Paused to preserve battery")
        }

        if (!active) {
            if (packetLossPct >= enableLossThresholdPct || isUnstable) {
                active = true
                healthyStreak = 0
                val trigger = if (packetLossPct >= enableLossThresholdPct) {
                    "loss ${"%.1f".format(packetLossPct)}%"
                } else {
                    "unstable path"
                }
                return Decision(true, 2, "Active ($trigger)")
            }
            return Decision(false, 1, "Standby (path healthy)")
        }

        // Hysteresis cooldown before turning off.
        if (packetLossPct < disableLossThresholdPct && !isUnstable) {
            healthyStreak += 1
            if (healthyStreak >= cooldownWindowsRequired) {
                active = false
                healthyStreak = 0
                return Decision(false, 1, "Recovered (redundancy paused)")
            }
            return Decision(true, 2, "Cooling down ($healthyStreak/$cooldownWindowsRequired)")
        }

        healthyStreak = 0
        return Decision(true, 2, "Active (mitigating packet loss)")
    }

    fun isActive(): Boolean = active
}
