package com.openping.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openping.app.core.model.BoostStep
import com.openping.app.core.model.ThermalLevel
import com.openping.app.ui.MainViewModel
import com.openping.app.ui.components.MetricCard
import com.openping.app.ui.components.RttSparkline
import com.openping.app.ui.components.SectionHeader
import com.openping.app.ui.theme.CardBorder
import com.openping.app.ui.theme.CardSurface
import com.openping.app.ui.theme.CriticalRed
import com.openping.app.ui.theme.CyanMint
import com.openping.app.ui.theme.NeonGreen
import com.openping.app.ui.theme.ObsidianBg
import com.openping.app.ui.theme.TextMuted
import com.openping.app.ui.theme.TextPrimary
import com.openping.app.ui.theme.WarningAmber

@Composable
fun DashboardScreen(
    vm: MainViewModel,
    onRequestVpnPermission: () -> Unit
) {
    val boost by vm.boostState.collectAsState()
    val relays by vm.relays.collectAsState()
    val activeRelayId by vm.activeRelayId.collectAsState()
    val direct by vm.directMetrics.collectAsState()
    val device by vm.deviceStatus.collectAsState()
    val vpn by vm.vpnState.collectAsState()
    val isProbing by vm.isProbing.collectAsState()
    val games by vm.games.collectAsState()
    val selectedPkg by vm.selectedGamePkg.collectAsState()
    val directRegion by vm.directRegion.collectAsState()

    val activeRelay = relays.firstOrNull { it.id == activeRelayId } ?: relays.firstOrNull()
    val selectedGame = games.firstOrNull { it.packageName == selectedPkg }
    val displayMetrics = if (vpn.connected && activeRelay?.metrics?.hasMeasurements == true) {
        activeRelay.metrics
    } else if (activeRelay?.metrics?.hasMeasurements == true) {
        activeRelay.metrics
    } else {
        direct
    }

    val pulse = rememberInfiniteTransition(label = "boostPulse")
    val buttonScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (boost.step == BoostStep.IDLE) 1.02f else 1f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "scale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "OPENPING",
                    color = NeonGreen,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "LESS LAG. MORE PLAY.",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp
                )
            }
            IconButton(onClick = { vm.probeAllRelays() }, enabled = !isProbing) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Probe routes",
                    tint = if (isProbing) TextMuted else NeonGreen
                )
            }
        }

        // Giant BOOST & PLAY CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .scale(buttonScale)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.horizontalGradient(listOf(NeonGreen, CyanMint))
                )
                .clickable { vm.startBoostAndPlay(onRequestVpnPermission) }
                .padding(vertical = 22.dp, horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = null,
                    tint = Color(0xFF04140C),
                    modifier = Modifier.size(30.dp)
                )
                Column {
                    Text(
                        text = "BOOST & PLAY",
                        color = Color(0xFF04140C),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = selectedGame?.let { "Target: ${it.displayName}" } ?: "Select a game in Launcher",
                        color = Color(0xFF072617),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Boost status & 7-step progress bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardSurface)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = boost.step.label, color = NeonGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (vpn.connected || boost.step == BoostStep.MONITORING_ACTIVE) {
                    OutlinedButton(onClick = { vm.stopVpnAndBoost() }) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp), tint = CriticalRed)
                        Text(" STOP", color = CriticalRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(text = boost.statusMessage, color = TextMuted, fontSize = 12.sp)
            if (boost.step.index > 0) {
                LinearProgressIndicator(
                    progress = { (boost.step.index / 7f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                    color = NeonGreen,
                    trackColor = CardBorder
                )
            }
            if (selectedGame?.isBrawlStarsSafeProfile == true) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Brawl Stars Safe Mode: no hooks, no overlays, no payload edits.",
                        color = NeonGreen,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Live Telemetry Grid
        SectionHeader(
            title = "Live Network & Device",
            trailing = activeRelay?.metrics?.grade?.name ?: "UNKNOWN"
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = "Ping",
                value = displayMetrics.avgRttMs?.let { "${"%.0f".format(it)} ms" } ?: "—",
                subtitle = if (activeRelay?.metrics?.hasMeasurements == true) "Relay UDP" else "Direct TCP",
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Jitter",
                value = displayMetrics.jitterMs?.let { "${"%.1f".format(it)} ms" } ?: "—",
                subtitle = "RFC 3550",
                accent = CyanMint,
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val lossVal = displayMetrics.packetLossPct
            MetricCard(
                label = "Packet Loss",
                value = lossVal?.let { "${"%.1f".format(it)}%" } ?: "—",
                subtitle = if (displayMetrics.isUnstable) "Unstable path" else "Windowed",
                accent = if ((lossVal ?: 0.0) >= 3.0) CriticalRed else NeonGreen,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Thermal",
                value = device.thermalLevel.label,
                subtitle = "Battery ${device.batteryPercent}%",
                accent = when (device.thermalLevel) {
                    ThermalLevel.SEVERE, ThermalLevel.CRITICAL, ThermalLevel.EMERGENCY -> CriticalRed
                    ThermalLevel.MODERATE -> WarningAmber
                    else -> NeonGreen
                },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = "VPN Status",
                value = if (vpn.connected) "ACTIVE" else "DIRECT",
                subtitle = if (vpn.connected) vpn.relayName ?: "Relay" else device.networkTransport,
                accent = if (vpn.connected) NeonGreen else TextPrimary,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Current Relay",
                value = activeRelay?.name ?: "None",
                subtitle = activeRelay?.endpointLabel ?: "—",
                accent = TextPrimary,
                modifier = Modifier.weight(1f)
            )
        }

        // Direct vs Relay Comparison Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardSurface)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val dMs = direct.avgRttMs
            val rMs = activeRelay?.metrics?.avgRttMs
            val diff = if (dMs != null && rMs != null) rMs - dMs else null
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("DIRECT vs RELAY", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text(
                    text = when {
                        diff == null -> "Probe to compare"
                        diff < 0 -> "${"%.0f".format(-diff)} ms FASTER"
                        diff > 0 -> "+${"%.0f".format(diff)} ms SLOWER"
                        else -> "SAME PING"
                    },
                    color = when {
                        diff == null -> TextMuted
                        diff < 0 -> NeonGreen
                        else -> WarningAmber
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Direct (${directRegion.label}): ${dMs?.let { "%.0f ms".format(it) } ?: "—"}   ·   " +
                    "Relay (${activeRelay?.host ?: "none"}): ${rMs?.let { "%.0f ms".format(it) } ?: "Offline"}",
                color = TextPrimary,
                fontSize = 12.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MainViewModel.DirectRegion.entries.forEach { region ->
                    val selected = region == directRegion
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) NeonGreen.copy(alpha = 0.18f) else ObsidianBg)
                            .border(1.dp, if (selected) NeonGreen else CardBorder, RoundedCornerShape(8.dp))
                            .clickable { vm.setDirectRegion(region) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (region) {
                                MainViewModel.DirectRegion.MUMBAI -> "Mumbai"
                                MainViewModel.DirectRegion.SINGAPORE -> "Singapore"
                                MainViewModel.DirectRegion.CLOUDFLARE -> "1.1.1.1"
                            },
                            color = if (selected) NeonGreen else TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (!vpn.connected && selectedGame?.autoVpnEnabled == false) {
                Text(
                    text = "VPN icon is off because ${selectedGame.displayName} is set to Safe Direct Play (enable Auto-VPN in Games tab to route via VPN).",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        // Live RTT Sparkline
        SectionHeader(title = "Latency Trend", trailing = "${displayMetrics.samplesCount} samples")
        RttSparkline(samples = displayMetrics.recentRttSeries)

        Spacer(modifier = Modifier.height(8.dp))
    }

    // Direct vs. Relay fallback dialog when relay is slower or unreachable.
    boost.comparison?.let { comp ->
        if (boost.step == BoostStep.AWAITING_DIRECT_CHOICE) {
            AlertDialog(
                onDismissRequest = { vm.dismissBoostPrompt() },
                containerColor = CardSurface,
                title = { Text("Direct Route Recommended", color = WarningAmber, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(comp.reason, color = TextPrimary, fontSize = 13.sp)
                        Text(
                            "Direct: ${comp.direct.avgRttMs?.let { "%.0f ms".format(it) } ?: "—"} · " +
                                "Loss ${comp.direct.packetLossPct?.let { "%.1f%%".format(it) } ?: "—"}",
                            color = NeonGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${comp.relay.name}: ${comp.relay.metrics.avgRttMs?.let { "%.0f ms".format(it) } ?: "Offline"} · " +
                                "Loss ${comp.relay.metrics.packetLossPct?.let { "%.1f%%".format(it) } ?: "—"}",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { vm.continueDirectPlay() },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color(0xFF04140C))
                    ) {
                        Text("PLAY DIRECT", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = { vm.continueWithRelayAnyway(onRequestVpnPermission) }) {
                        Text("USE RELAY ANYWAY", color = TextMuted)
                    }
                }
            )
        }
    }
}
