package com.openping.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openping.app.core.network.RelayHealth
import com.openping.app.ui.theme.CardBorder
import com.openping.app.ui.theme.CardSurface
import com.openping.app.ui.theme.CriticalRed
import com.openping.app.ui.theme.NeonGreen
import com.openping.app.ui.theme.TextMuted
import com.openping.app.ui.theme.TextPrimary
import com.openping.app.ui.theme.WarningAmber

@Composable
fun MetricCard(
    label: String,
    value: String,
    subtitle: String? = null,
    accent: Color = NeonGreen,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = label.uppercase(), color = TextMuted, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold)
        Text(text = value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, color = TextMuted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
fun HealthPill(health: RelayHealth) {
    val (color, label) = when (health) {
        RelayHealth.HEALTHY -> NeonGreen to "HEALTHY"
        RelayHealth.DEGRADED -> WarningAmber to "DEGRADED"
        RelayHealth.UNREACHABLE -> CriticalRed to "OFFLINE"
        RelayHealth.UNPROBED -> TextMuted to "UNPROBED"
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(text = label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RttSparkline(
    samples: List<Double>,
    lineColor: Color = NeonGreen,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        if (samples.size < 2) {
            Text(
                text = "Waiting for live RTT samples...",
                color = TextMuted,
                fontSize = 12.sp
            )
        } else {
            Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                val minVal = samples.minOrNull() ?: 0.0
                val maxVal = (samples.maxOrNull() ?: 1.0).coerceAtLeast(minVal + 1.0)
                val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                val path = Path()
                samples.forEachIndexed { idx, value ->
                    val x = idx * stepX
                    val norm = ((value - minVal) / (maxVal - minVal)).toFloat()
                    val y = size.height - (norm * size.height)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(color = lineColor, radius = 3f, center = Offset(x, y))
                }
                drawPath(
                    path = path,
                    color = lineColor,
                    style = Stroke(width = 3f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (trailing != null) {
            Text(text = trailing, color = NeonGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
