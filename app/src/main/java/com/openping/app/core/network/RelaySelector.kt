package com.openping.app.core.network

import com.openping.app.core.model.RelayNode

/**
 * Intelligent anti-flap relay selector.
 * Picks the lowest composite-score healthy relay and maintains an optional backup relay
 * for multipath failover. Requires sustained advantage before switching active relays.
 */
class RelaySelector(
    private val switchAdvantageRatio: Double = 0.15,
    private val minAbsoluteGainMs: Double = 8.0,
    private val requiredConfirmations: Int = 3
) {
    data class SelectionResult(
        val primary: RelayNode?,
        val backup: RelayNode?,
        val switched: Boolean,
        val reason: String
    )

    private var candidateId: String? = null
    private var candidateStreak: Int = 0

    fun reset() {
        candidateId = null
        candidateStreak = 0
    }

    fun select(
        relays: List<RelayNode>,
        currentRelayId: String?,
        autoSelectEnabled: Boolean
    ): SelectionResult {
        val reachable = relays
            .filter { it.metrics.health != RelayHealth.UNREACHABLE && it.metrics.hasMeasurements && it.metrics.score.isFinite() }
            .sortedBy { it.metrics.score }

        if (reachable.isEmpty()) {
            candidateId = null
            candidateStreak = 0
            return SelectionResult(null, null, false, "No reachable relays measured")
        }

        val best = reachable.first()
        val backup = reachable.getOrNull(1)
        val current = relays.firstOrNull { it.id == currentRelayId }

        if (!autoSelectEnabled && current != null && current.metrics.health != RelayHealth.UNREACHABLE) {
            return SelectionResult(current, backup?.takeIf { it.id != current.id }, false, "Manual relay locked")
        }

        if (current == null || current.metrics.health == RelayHealth.UNREACHABLE || !current.metrics.score.isFinite()) {
            candidateId = null
            candidateStreak = 0
            return SelectionResult(best, backup, current?.id != best.id, "Selected best available relay")
        }

        if (best.id == current.id) {
            candidateId = null
            candidateStreak = 0
            return SelectionResult(current, backup, false, "Current relay remains optimal")
        }

        val scoreGain = current.metrics.score - best.metrics.score
        val requiredGain = maxOf(minAbsoluteGainMs, current.metrics.score * switchAdvantageRatio)
        if (scoreGain >= requiredGain) {
            if (candidateId == best.id) {
                candidateStreak += 1
            } else {
                candidateId = best.id
                candidateStreak = 1
            }

            if (candidateStreak >= requiredConfirmations) {
                candidateId = null
                candidateStreak = 0
                return SelectionResult(
                    best,
                    reachable.firstOrNull { it.id != best.id },
                    true,
                    "Switched to ${best.name} (${"%.1f".format(scoreGain)} better score)"
                )
            }
            return SelectionResult(
                current,
                backup?.takeIf { it.id != current.id },
                false,
                "Confirming ${best.name} ($candidateStreak/$requiredConfirmations)"
            )
        }

        candidateId = null
        candidateStreak = 0
        return SelectionResult(
            current,
            backup?.takeIf { it.id != current.id },
            false,
            "Keeping ${current.name} (gain below flap threshold)"
        )
    }
}
