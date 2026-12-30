package com.openping.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openping.app.ui.MainViewModel
import com.openping.app.ui.theme.CardBorder
import com.openping.app.ui.theme.CardSurface
import com.openping.app.ui.theme.NeonGreen
import com.openping.app.ui.theme.ObsidianBg
import com.openping.app.ui.theme.TextMuted
import com.openping.app.ui.theme.TextPrimary

@Composable
fun SettingsLimitationsScreen(vm: MainViewModel) {
    val device by vm.deviceStatus.collectAsState()
    val dndOnBoost by vm.enableDndOnBoost.collectAsState()
    val overlayEnabled by vm.overlayEnabled.collectAsState()
    val overlayRunning by vm.overlayRunning.collectAsState()
    var diagnosticsPreview by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings & Limitations", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Honest, non-root Android controls", color = TextMuted, fontSize = 12.sp)

        // Device readiness & shortcuts
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardSurface)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Device Readiness", color = NeonGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Android Game Mode: ${device.gameModeLabel}", color = TextPrimary, fontSize = 13.sp)
            Text("Thermal Status: ${device.thermalLevel.label}", color = TextPrimary, fontSize = 13.sp)
            Text("Battery: ${device.batteryPercent}% (Charging: ${device.isCharging}, Saver: ${device.isPowerSaveMode})", color = TextPrimary, fontSize = 13.sp)
            Text("Available RAM: ${device.availableRamMb} / ${device.totalRamMb} MB", color = TextPrimary, fontSize = 13.sp)
            Text("OpenPing Process CPU Time: ${device.openPingCpuMs} ms", color = TextMuted, fontSize = 12.sp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Request Do Not Disturb on Boost", color = TextPrimary, fontSize = 13.sp)
                Switch(
                    checked = dndOnBoost,
                    onCheckedChange = { vm.setDndOnBoost(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04140C), checkedTrackColor = NeonGreen)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Floating Ping Comparison Overlay", color = TextPrimary, fontSize = 13.sp)
                    Text(
                        text = if (overlayRunning) "Running · double-tap pill to close"
                        else "Shows Direct vs Relay Δ ms (optional, use cautiously in ranked games)",
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                }
                Switch(
                    checked = overlayEnabled,
                    onCheckedChange = { enable ->
                        if (enable && !vm.hasOverlayPermission()) {
                            vm.openOverlayPermissionSettings()
                        } else {
                            vm.setOverlayEnabled(enable)
                        }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04140C), checkedTrackColor = NeonGreen)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.perfManager.openDndSettings() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (device.dndPermissionGranted) "DND Granted" else "DND Settings", fontSize = 12.sp, color = NeonGreen)
                }
                OutlinedButton(
                    onClick = { vm.perfManager.openDisplaySettings() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Brightness", fontSize = 12.sp, color = NeonGreen)
                }
            }
        }

        // Brawl Stars Fair Play & Android Limitations
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardSurface)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Brawl Stars Fair-Play Safety", color = NeonGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("• Zero game APK modification, memory hooks, overlays, or automation.", color = TextPrimary, fontSize = 12.sp)
            Text("• Zero packet payload tampering — only real route measurement & forwarding.", color = TextPrimary, fontSize = 12.sp)
            Text("• Direct Play is the default for Brawl Stars to avoid unnecessary IP hopping.", color = TextPrimary, fontSize = 12.sp)
            Text("• No third-party app can guarantee a publisher's anti-cheat decisions.", color = TextMuted, fontSize = 11.sp)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardSurface)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Android Platform Limitations", color = NeonGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("• Clears ONLY OpenPing's temporary cache — never other apps' private caches.", color = TextPrimary, fontSize = 12.sp)
            Text("• Never force-stops unrelated apps or claims impossible CPU/GPU/RAM boosts.", color = TextPrimary, fontSize = 12.sp)
            Text("• System-wide CPU % is restricted on Android 8+; only OpenPing's own CPU is shown.", color = TextPrimary, fontSize = 12.sp)
            Text("• No root access required. No guaranteed ping reduction claims.", color = TextPrimary, fontSize = 12.sp)
            Text("• Optional relay PSKs are stored in Android Keystore and excluded from diagnostics.", color = TextPrimary, fontSize = 12.sp)
        }

        Button(
            onClick = { diagnosticsPreview = vm.buildSanitizedDiagnostics() },
            colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color(0xFF04140C)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("VIEW SANITIZED DIAGNOSTICS", fontWeight = FontWeight.Bold)
        }

        diagnosticsPreview?.let { report ->
            Text(
                text = report,
                color = TextMuted,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            )
        }
    }
}
