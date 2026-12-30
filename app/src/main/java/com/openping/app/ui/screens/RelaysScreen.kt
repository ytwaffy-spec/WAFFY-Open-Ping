package com.openping.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import com.openping.app.ui.components.HealthPill
import com.openping.app.ui.theme.CardBorder
import com.openping.app.ui.theme.CardSurface
import com.openping.app.ui.theme.CriticalRed
import com.openping.app.ui.theme.NeonGreen
import com.openping.app.ui.theme.ObsidianBg
import com.openping.app.ui.theme.TextMuted
import com.openping.app.ui.theme.TextPrimary

@Composable
fun RelaysScreen(vm: MainViewModel) {
    val relays by vm.relays.collectAsState()
    val activeId by vm.activeRelayId.collectAsState()
    val autoSelect by vm.autoSelectEnabled.collectAsState()
    val redundancy by vm.redundancyEnabled.collectAsState()
    val isProbing by vm.isProbing.collectAsState()
    val boost by vm.boostState.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Regional Relays", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Measured live via UDP echo probes", color = TextMuted, fontSize = 12.sp)
            }
            Row {
                IconButton(onClick = { vm.probeAllRelays() }, enabled = !isProbing) {
                    Icon(Icons.Default.Refresh, contentDescription = "Probe all", tint = NeonGreen)
                }
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Add relay", tint = NeonGreen)
                }
            }
        }

        Button(
            onClick = { showAddDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color(0xFF04140C)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(" ADD RELAY SERVER", fontWeight = FontWeight.Bold)
        }

        // Routing toggles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardSurface)
                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Automatic Best-Route Selection", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Anti-flap switching on sustained gain", color = TextMuted, fontSize = 11.sp)
                }
                Switch(
                    checked = autoSelect,
                    onCheckedChange = { vm.setAutoSelect(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04140C), checkedTrackColor = NeonGreen)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Adaptive Packet Redundancy", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("2x send only when loss ≥ 2% · ${boost.redundancyStatus}", color = TextMuted, fontSize = 11.sp)
                }
                Switch(
                    checked = redundancy,
                    onCheckedChange = { vm.setRedundancyEnabled(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04140C), checkedTrackColor = NeonGreen)
                )
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(relays, key = { it.id }) { relay ->
                val isSelected = relay.id == activeId
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSurface)
                        .border(1.dp, if (isSelected) NeonGreen else CardBorder, RoundedCornerShape(14.dp))
                        .clickable { vm.selectRelay(relay.id) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(relay.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("${relay.endpointLabel} · ${relay.region}", color = TextMuted, fontSize = 11.sp)
                        }
                        HealthPill(relay.metrics.health)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RTT ${relay.metrics.avgRttMs?.let { "%.0f ms".format(it) } ?: "—"} · " +
                                "Jitter ${relay.metrics.jitterMs?.let { "%.1f ms".format(it) } ?: "—"} · " +
                                "Loss ${relay.metrics.packetLossPct?.let { "%.1f%%".format(it) } ?: "—"}",
                            color = NeonGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (relays.size > 1) {
                            IconButton(onClick = { vm.removeRelay(relay.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete relay", tint = CriticalRed)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var host by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("25565") }
        var region by remember { mutableStateOf("Custom") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = CardSurface,
            title = { Text("Add UDP Relay", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP") }, singleLine = true)
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("UDP Port") }, singleLine = true)
                    OutlinedTextField(value = region, onValueChange = { region = it }, label = { Text("Region") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedPort = port.toIntOrNull() ?: 19201
                        if (host.isNotBlank()) {
                            vm.addRelay(name, host, parsedPort, region)
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color(0xFF04140C))
                ) {
                    Text("ADD", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Button(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
