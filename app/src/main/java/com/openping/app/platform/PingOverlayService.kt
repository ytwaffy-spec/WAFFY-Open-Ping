package com.openping.app.platform

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Optional draggable floating HUD pill showing live Direct vs. Relay ping delta.
 * - Off by default; requires explicit user grant of SYSTEM_ALERT_WINDOW.
 * - Zero screen reading, zero input injection, zero game interaction.
 */
class PingOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var observeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            removeOverlay()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (overlayView == null) {
            createOverlay()
        }
        return START_STICKY
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val bg = GradientDrawable().apply {
                setColor(Color.parseColor("#E60A0E0D"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#00FF87"))
            }
            background = bg
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        val titleView = TextView(this).apply {
            text = "OPENPING"
            setTextColor(Color.parseColor("#00FF87"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            letterSpacing = 0.12f
        }

        val statsView = TextView(this).apply {
            text = "Direct — | Relay —"
            setTextColor(Color.parseColor("#F2F7F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }

        val deltaView = TextView(this).apply {
            text = "Tap to drag · Double-tap to close"
            setTextColor(Color.parseColor("#7E948C"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        }

        container.addView(titleView)
        container.addView(statsView)
        container.addView(deltaView)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(90)
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var lastTapMs = 0L

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    val now = System.currentTimeMillis()
                    if (now - lastTapMs < 280L) {
                        removeOverlay()
                        stopSelf()
                        return@setOnTouchListener true
                    }
                    lastTapMs = now
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager?.updateViewLayout(container, params)
                    true
                }
                else -> false
            }
        }

        overlayView = container
        windowManager?.addView(container, params)
        _isRunning.value = true

        observeJob = scope.launch {
            _snapshot.collect { snap ->
                val directStr = snap.directMs?.let { "${"%.0f".format(it)}ms" } ?: "—"
                val relayStr = snap.relayMs?.let { "${"%.0f".format(it)}ms" } ?: "—"
                statsView.text = "Direct $directStr  |  Relay $relayStr"
                if (snap.directMs != null && snap.relayMs != null) {
                    val diff = snap.relayMs - snap.directMs
                    if (diff < 0) {
                        deltaView.text = "Δ ${"%.0f".format(-diff)}ms faster (${snap.modeLabel})"
                        deltaView.setTextColor(Color.parseColor("#00FF87"))
                    } else if (diff > 0) {
                        deltaView.text = "Δ +${"%.0f".format(diff)}ms slower (${snap.modeLabel})"
                        deltaView.setTextColor(Color.parseColor("#FFB800"))
                    } else {
                        deltaView.text = "Same latency (${snap.modeLabel})"
                        deltaView.setTextColor(Color.parseColor("#7E948C"))
                    }
                } else {
                    deltaView.text = "${snap.modeLabel} · double-tap to close"
                    deltaView.setTextColor(Color.parseColor("#7E948C"))
                }
            }
        }
    }

    private fun removeOverlay() {
        observeJob?.cancel()
        observeJob = null
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlayView = null
        _isRunning.value = false
    }

    override fun onDestroy() {
        removeOverlay()
        scope.cancel()
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    data class OverlaySnapshot(
        val directMs: Double? = null,
        val relayMs: Double? = null,
        val modeLabel: String = "Direct"
    )

    companion object {
        const val ACTION_START = "com.openping.app.OVERLAY_START"
        const val ACTION_STOP = "com.openping.app.OVERLAY_STOP"

        private val _snapshot = MutableStateFlow(OverlaySnapshot())
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun updateSnapshot(directMs: Double?, relayMs: Double?, modeLabel: String) {
            _snapshot.value = OverlaySnapshot(directMs, relayMs, modeLabel)
        }
    }
}
