package com.openping.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openping.app.core.model.BoostSessionState
import com.openping.app.core.model.BoostStep
import com.openping.app.core.model.DeviceStatus
import com.openping.app.core.model.GameEntry
import com.openping.app.core.model.RelayNode
import com.openping.app.core.model.RouteComparison
import com.openping.app.core.network.JitterEstimator
import com.openping.app.core.network.PathStabilityDetector
import com.openping.app.core.network.RelayProbeClient
import com.openping.app.core.network.RelaySelector
import com.openping.app.core.network.RouteMetrics
import com.openping.app.core.network.RouteScorer
import com.openping.app.core.protocol.RedundancyController
import com.openping.app.data.GameRepository
import com.openping.app.data.RelayRepository
import com.openping.app.data.SecureConfigStore
import com.openping.app.platform.CacheAndServiceCleaner
import com.openping.app.platform.DevicePerformanceManager
import com.openping.app.platform.GameLauncherManager
import com.openping.app.platform.OpenPingVpnService
import com.openping.app.platform.PingOverlayService
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext
    val launcherManager = GameLauncherManager(context)
    val perfManager = DevicePerformanceManager(context)
    private val cleaner = CacheAndServiceCleaner(context)
    private val secureStore = SecureConfigStore(context)
    val relayRepo = RelayRepository(context)
    val gameRepo = GameRepository(context, launcherManager)

    private val probeClient = RelayProbeClient()
    private val selector = RelaySelector()
    private val redundancyController = RedundancyController()
    private val relayEstimators = mutableMapOf<String, JitterEstimator>()
    private val relayStability = mutableMapOf<String, PathStabilityDetector>()

    val relays: StateFlow<List<RelayNode>> = relayRepo.relays
    val games: StateFlow<List<GameEntry>> = gameRepo.games
    val selectedGamePkg: StateFlow<String> = gameRepo.selectedPackage
    val vpnState: StateFlow<OpenPingVpnService.VpnTunnelState> = OpenPingVpnService.state

    private val _directMetrics = MutableStateFlow(RouteMetrics())
    val directMetrics: StateFlow<RouteMetrics> = _directMetrics.asStateFlow()

    private val _deviceStatus = MutableStateFlow(perfManager.readStatus(gameRepo.selectedGame()?.packageName))
    val deviceStatus: StateFlow<DeviceStatus> = _deviceStatus.asStateFlow()

    private val _boostState = MutableStateFlow(BoostSessionState())
    val boostState: StateFlow<BoostSessionState> = _boostState.asStateFlow()

    private val _autoSelectEnabled = MutableStateFlow(true)
    val autoSelectEnabled: StateFlow<Boolean> = _autoSelectEnabled.asStateFlow()

    private val _redundancyEnabled = MutableStateFlow(false)
    val redundancyEnabled: StateFlow<Boolean> = _redundancyEnabled.asStateFlow()

    private val _activeRelayId = MutableStateFlow<String?>(relayRepo.relays.value.firstOrNull()?.id)
    val activeRelayId: StateFlow<String?> = _activeRelayId.asStateFlow()

    private val _enableDndOnBoost = MutableStateFlow(false)
    val enableDndOnBoost: StateFlow<Boolean> = _enableDndOnBoost.asStateFlow()

    private val _overlayEnabled = MutableStateFlow(false)
    val overlayEnabled: StateFlow<Boolean> = _overlayEnabled.asStateFlow()

    val overlayRunning: StateFlow<Boolean> = PingOverlayService.isRunning

    private val _isProbing = MutableStateFlow(false)
    val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

    enum class DirectRegion(val label: String, val host: String) {
        MUMBAI("Mumbai (ap-south-1)", "dynamodb.ap-south-1.amazonaws.com"),
        SINGAPORE("Singapore (ap-southeast-1)", "dynamodb.ap-southeast-1.amazonaws.com"),
        CLOUDFLARE("Cloudflare (1.1.1.1)", "1.1.1.1")
    }

    private val _directRegion = MutableStateFlow(DirectRegion.MUMBAI)
    val directRegion: StateFlow<DirectRegion> = _directRegion.asStateFlow()

    fun setDirectRegion(region: DirectRegion) {
        _directRegion.value = region
        viewModelScope.launch {
            _directMetrics.value = probeClient.measureDirectBaseline(targetHost = region.host)
            syncOverlaySnapshot()
        }
    }

    private var monitorJob: Job? = null

    init {
        refreshDeviceStatus()
    }

    fun refreshDeviceStatus() {
        _deviceStatus.value = perfManager.readStatus(gameRepo.selectedGame()?.packageName)
    }

    fun setAutoSelect(enabled: Boolean) {
        _autoSelectEnabled.value = enabled
    }

    fun setRedundancyEnabled(enabled: Boolean) {
        _redundancyEnabled.value = enabled
    }

    fun setDndOnBoost(enabled: Boolean) {
        _enableDndOnBoost.value = enabled
    }

    fun setOverlayEnabled(enabled: Boolean) {
        _overlayEnabled.value = enabled
        if (!enabled) {
            stopOverlay()
        } else if (Settings.canDrawOverlays(context)) {
            startOverlay()
        }
    }

    fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }

    fun startOverlay() {
        if (!Settings.canDrawOverlays(context)) return
        syncOverlaySnapshot()
        context.startService(
            Intent(context, PingOverlayService::class.java).apply {
                action = PingOverlayService.ACTION_START
            }
        )
    }

    fun stopOverlay() {
        context.startService(
            Intent(context, PingOverlayService::class.java).apply {
                action = PingOverlayService.ACTION_STOP
            }
        )
    }

    private fun syncOverlaySnapshot() {
        val active = relayRepo.relays.value.firstOrNull { it.id == _activeRelayId.value }
        PingOverlayService.updateSnapshot(
            directMs = _directMetrics.value.avgRttMs,
            relayMs = active?.metrics?.avgRttMs,
            modeLabel = if (vpnState.value.connected) "VPN" else "Direct"
        )
    }

    fun selectRelay(relayId: String) {
        _activeRelayId.value = relayId
    }

    fun addRelay(name: String, host: String, port: Int, region: String) {
        val added = relayRepo.addRelay(name, host, port, region)
        viewModelScope.launch { probeSingleRelay(added) }
    }

    fun removeRelay(relayId: String) {
        relayRepo.removeRelay(relayId)
        if (_activeRelayId.value == relayId) {
            _activeRelayId.value = relayRepo.relays.value.firstOrNull()?.id
        }
    }

    fun probeAllRelays() {
        if (_isProbing.value) return
        viewModelScope.launch {
            _isProbing.value = true
            try {
                _directMetrics.value = probeClient.measureDirectBaseline(targetHost = _directRegion.value.host)
                relayRepo.relays.value.forEach { probeSingleRelay(it) }
                val selection = selector.select(
                    relays = relayRepo.relays.value,
                    currentRelayId = _activeRelayId.value,
                    autoSelectEnabled = _autoSelectEnabled.value
                )
                selection.primary?.let { _activeRelayId.value = it.id }
                refreshDeviceStatus()
                syncOverlaySnapshot()
            } finally {
                _isProbing.value = false
            }
        }
    }

    private suspend fun probeSingleRelay(relay: RelayNode) {
        val estimator = relayEstimators.getOrPut(relay.id) { JitterEstimator() }
        val stability = relayStability.getOrPut(relay.id) { PathStabilityDetector() }
        val metrics = probeClient.probeRelay(
            relay = relay,
            psk = secureStore.getRelayPsk(),
            probes = 4,
            timeoutMs = 900,
            existingEstimator = estimator,
            existingStability = stability
        )
        relayRepo.updateMetrics(relay.id, metrics)
    }

    /**
     * Exact 7-step BOOST & PLAY orchestration.
     */
    fun startBoostAndPlay(onVpnPermissionNeeded: () -> Unit) {
        stopMonitoring()
        viewModelScope.launch {
            // 1. Check network connectivity
            _boostState.value = BoostSessionState(
                step = BoostStep.CHECKING_NETWORK,
                statusMessage = "Checking active connectivity & direct baseline..."
            )
            refreshDeviceStatus()
            if (!_deviceStatus.value.hasActiveNetwork) {
                _boostState.value = BoostSessionState(
                    step = BoostStep.ERROR,
                    statusMessage = "No active internet connection detected.",
                    errorDetail = "Connect to Wi-Fi or cellular data and try again."
                )
                return@launch
            }
            val direct = probeClient.measureDirectBaseline(targetHost = _directRegion.value.host)
            _directMetrics.value = direct

            // 2. Select best available relay
            _boostState.value = BoostSessionState(
                step = BoostStep.SELECTING_RELAY,
                statusMessage = "Measuring configured regional relays..."
            )
            relayRepo.relays.value.forEach { probeSingleRelay(it) }
            val selection = selector.select(
                relays = relayRepo.relays.value,
                currentRelayId = _activeRelayId.value,
                autoSelectEnabled = _autoSelectEnabled.value
            )
            val chosen = selection.primary
            val game = gameRepo.selectedGame()

            if (chosen == null || !chosen.metrics.hasMeasurements) {
                _boostState.value = BoostSessionState(
                    step = BoostStep.AWAITING_DIRECT_CHOICE,
                    statusMessage = "No relay responded. Direct play is recommended.",
                    comparison = RouteComparison(
                        direct = direct,
                        relay = chosen ?: relayRepo.relays.value.first(),
                        reason = "Relay did not respond to UDP echo probes (ensure openping_relay.js is running on port 19201)."
                    )
                )
                return@launch
            }

            _activeRelayId.value = chosen.id

            // Safe fallback: if relay is worse than direct connection, inform user first.
            if (RouteScorer.shouldPreferDirect(direct, chosen.metrics)) {
                _boostState.value = BoostSessionState(
                    step = BoostStep.AWAITING_DIRECT_CHOICE,
                    statusMessage = "Direct connection outperforms ${chosen.name}.",
                    comparison = RouteComparison(
                        direct = direct,
                        relay = chosen,
                        reason = "Direct route has a better measured score than ${chosen.name}. Playing direct also avoids unnecessary VPN routing."
                    )
                )
                return@launch
            }

            // If game has Auto-VPN disabled (e.g., Brawl Stars Safe Profile default), offer choice.
            if (game != null && !game.autoVpnEnabled) {
                completeBoostAndLaunch(useVpn = false, relay = null, onVpnPermissionNeeded = onVpnPermissionNeeded)
            } else {
                completeBoostAndLaunch(useVpn = true, relay = chosen, onVpnPermissionNeeded = onVpnPermissionNeeded)
            }
        }
    }

    fun continueDirectPlay() {
        viewModelScope.launch {
            completeBoostAndLaunch(useVpn = false, relay = null, onVpnPermissionNeeded = {})
        }
    }

    fun continueWithRelayAnyway(onVpnPermissionNeeded: () -> Unit) {
        val relay = relayRepo.relays.value.firstOrNull { it.id == _activeRelayId.value }
            ?: relayRepo.relays.value.firstOrNull()
        viewModelScope.launch {
            completeBoostAndLaunch(useVpn = true, relay = relay, onVpnPermissionNeeded = onVpnPermissionNeeded)
        }
    }

    fun dismissBoostPrompt() {
        _boostState.value = BoostSessionState()
    }

    fun stopVpnAndBoost() {
        stopMonitoring()
        stopOverlay()
        val intent = Intent(context, OpenPingVpnService::class.java).apply {
            action = OpenPingVpnService.ACTION_STOP
        }
        context.startService(intent)
        _boostState.value = BoostSessionState(statusMessage = "Stopped. Ready when you are.")
    }

    private suspend fun completeBoostAndLaunch(
        useVpn: Boolean,
        relay: RelayNode?,
        onVpnPermissionNeeded: () -> Unit
    ) {
        val game = gameRepo.selectedGame()

        // 3. Connect VPN if enabled & selected
        if (useVpn && relay != null) {
            val prepareIntent = android.net.VpnService.prepare(context)
            if (prepareIntent != null) {
                onVpnPermissionNeeded()
                _boostState.value = BoostSessionState(
                    step = BoostStep.ERROR,
                    statusMessage = "VPN permission needed. Approve and tap BOOST & PLAY again."
                )
                return
            }
            _boostState.value = BoostSessionState(
                step = BoostStep.CONNECTING_VPN,
                statusMessage = "Connecting to ${relay.name}..."
            )
            val intent = Intent(context, OpenPingVpnService::class.java).apply {
                action = OpenPingVpnService.ACTION_START
                putExtra(OpenPingVpnService.EXTRA_RELAY_HOST, relay.host)
                putExtra(OpenPingVpnService.EXTRA_RELAY_PORT, relay.port)
                putExtra(OpenPingVpnService.EXTRA_RELAY_NAME, relay.name)
                putExtra(OpenPingVpnService.EXTRA_GAME_PACKAGE, game?.packageName)
            }
            context.startForegroundService(intent)

            // 4. Verify tunnel connectivity
            _boostState.value = BoostSessionState(
                step = BoostStep.VERIFYING_TUNNEL,
                statusMessage = "Verifying tunnel echo..."
            )
            delay(800L)
            probeSingleRelay(relay)
        }

        // 5. Activate permitted device optimizations
        _boostState.value = BoostSessionState(
            step = BoostStep.OPTIMIZING_DEVICE,
            statusMessage = "Clearing OpenPing cache & checking device readiness..."
        )
        val freedBytes = cleaner.clearOpenPingCache()
        if (_enableDndOnBoost.value) {
            perfManager.tryEnableDndIfPermitted()
        }
        refreshDeviceStatus()

        // 6. Launch game
        _boostState.value = BoostSessionState(
            step = BoostStep.LAUNCHING_GAME,
            statusMessage = if (game != null) "Launching ${game.displayName}..." else "Ready to play",
            vpnConnected = useVpn,
            isDirectPlayMode = !useVpn,
            lastCacheBytesCleared = freedBytes
        )
        if (game != null && game.isInstalled) {
            launcherManager.launchGame(game.packageName)
        }

        // 7. Continue monitoring network quality
        if (_overlayEnabled.value) {
            startOverlay()
        }
        syncOverlaySnapshot()
        startMonitoring(useVpn)
        _boostState.value = _boostState.value.copy(
            step = BoostStep.MONITORING_ACTIVE,
            statusMessage = if (useVpn) "Active via ${relay?.name ?: "relay"}" else "Direct Play active (lowest risk)"
        )
    }

    private fun startMonitoring(usingRelay: Boolean) {
        monitorJob?.cancel()
        monitorJob = viewModelScope.launch {
            while (isActive) {
                refreshDeviceStatus()
                val dev = _deviceStatus.value
                val intervalMs = if (dev.isPowerSaveMode || (!dev.isCharging && dev.batteryPercent in 0..19)) 10_000L else 4_000L
                if (usingRelay) {
                    val active = relayRepo.relays.value.firstOrNull { it.id == _activeRelayId.value }
                    if (active != null) {
                        probeSingleRelay(active)
                        val updated = relayRepo.relays.value.firstOrNull { it.id == active.id }
                        if (updated != null) {
                            val red = redundancyController.evaluate(
                                userEnabled = _redundancyEnabled.value,
                                packetLossPct = updated.metrics.packetLossPct ?: 0.0,
                                isUnstable = updated.metrics.isUnstable,
                                batteryPercent = dev.batteryPercent,
                                isCharging = dev.isCharging,
                                isPowerSaveMode = dev.isPowerSaveMode
                            )
                            _boostState.value = _boostState.value.copy(redundancyStatus = red.reason)
                        }
                    }
                } else {
                    _directMetrics.value = probeClient.measureDirectBaseline(
                        targetHost = _directRegion.value.host,
                        attempts = 2
                    )
                }
                syncOverlaySnapshot()
                delay(intervalMs)
            }
        }
    }

    private fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun buildSanitizedDiagnostics(): String {
        val dev = _deviceStatus.value
        val active = relayRepo.relays.value.firstOrNull { it.id == _activeRelayId.value }
        return buildString {
            appendLine("OpenPing Diagnostics (secrets excluded)")
            appendLine("Network: ${dev.networkTransport} (active=${dev.hasActiveNetwork})")
            appendLine("Thermal: ${dev.thermalLevel.label}")
            appendLine("Battery: ${dev.batteryPercent}% charging=${dev.isCharging} powerSave=${dev.isPowerSaveMode}")
            appendLine("RAM: ${dev.availableRamMb}/${dev.totalRamMb} MB available")
            appendLine("Game Mode: ${dev.gameModeLabel}")
            appendLine("Active Relay: ${active?.name ?: "None"} (${active?.endpointLabel ?: "—"})")
            appendLine("Relay RTT: ${active?.metrics?.avgRttMs?.let { "%.1f ms".format(it) } ?: "—"}")
            appendLine("Relay Jitter: ${active?.metrics?.jitterMs?.let { "%.1f ms".format(it) } ?: "—"}")
            appendLine("Relay Loss: ${active?.metrics?.packetLossPct?.let { "%.1f%%".format(it) } ?: "—"}")
            appendLine("PSK Configured: ${secureStore.hasRelayPsk()} (value redacted)")
        }
    }

    override fun onCleared() {
        stopMonitoring()
        super.onCleared()
    }
}
