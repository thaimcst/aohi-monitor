package com.thaimcst.aohimonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaimcst.aohimonitor.ble.AohiUiState
import com.thaimcst.aohimonitor.protocol.AohiProtocol
import com.thaimcst.aohimonitor.protocol.ChargerProfile
import com.thaimcst.aohimonitor.protocol.PortStatus
import com.thaimcst.aohimonitor.protocol.TelemetrySample
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object AohiColors {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF121215)
    val Surface2 = Color(0xFF1A1A1F)
    val Line = Color(0xFF26262E)
    val LineHi = Color(0xFF3A3A46)
    val Gold = Color(0xFFFFB800)
    val GoldInk = Color(0xFF140D00)
    val Cyan = Color(0xFF22D3EE)
    val Ok = Color(0xFF34D399)
    val Warn = Color(0xFFFB923C)
    val Bad = Color(0xFFF87171)
    val Text = Color(0xFFF5F5F7)
    val Muted = Color(0xFF9CA3AF)
    val Dim = Color(0xFF6B7280)
    val NightRed = Color(0xFFFF453A)
    val NightRedDim = Color(0xFF991B1B)
}

@Composable
fun AohiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AohiColors.Gold,
            onPrimary = AohiColors.GoldInk,
            background = AohiColors.Bg,
            surface = AohiColors.Surface,
            onBackground = AohiColors.Text,
            onSurface = AohiColors.Text,
            error = AohiColors.Bad
        ),
        content = content
    )
}

@Composable
fun AohiCard(
    modifier: Modifier = Modifier,
    bg: Color = AohiColors.Surface,
    border: Color = AohiColors.Line,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable
fun PillButton(
    text: String,
    selected: Boolean,
    accent: Color = AohiColors.Gold,
    selectedText: Color = AohiColors.GoldInk,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) accent else AohiColors.Surface2)
            .border(1.dp, if (selected) accent else AohiColors.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = if (selected) selectedText else AohiColors.Muted,
            maxLines = 1
        )
    }
}

@Composable
fun RuledSparklineCanvas(
    values: List<Double>,
    color: Color,
    minScale: Double = 20.0,
    showGrid: Boolean = true,
    autoFloor: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (showGrid) {
            for (i in 0..4) {
                val y = 4.dp.toPx() + (size.height - 8.dp.toPx()) * i / 4f
                drawLine(
                    color = Color.White.copy(alpha = 0.08f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }
        }
        if (values.size < 2) return@Canvas
        val hi = max(minScale, values.maxOrNull() ?: minScale)
        val lo = if (autoFloor) max(0.0, (values.minOrNull() ?: 0.0) - 5.0) else 0.0
        val span = max(5.0, hi - lo)
        val line = Path()
        values.forEachIndexed { idx, v ->
            val x = size.width * idx / (values.size - 1).toFloat()
            val y = size.height - 4.dp.toPx() - ((v - lo) / span).toFloat() * (size.height - 8.dp.toPx())
            if (idx == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, color = color.copy(alpha = 0.18f))
        drawPath(
            line,
            color = color,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun MultiPortPowerChartCanvas(
    samples: List<TelemetrySample>,
    profile: ChargerProfile,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        for (i in 0..4) {
            val y = 8.dp.toPx() + (size.height - 16.dp.toPx()) * i / 4f
            drawLine(
                color = Color.White.copy(alpha = 0.08f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
        }
        if (samples.size < 2) return@Canvas
        val maxVal = max(20.0, samples.maxOfOrNull { it.totalW } ?: 20.0) * 1.12

        fun drawSeries(vals: List<Double>, color: Color, strokeDp: Float, fillAlpha: Float = 0f) {
            val p = Path()
            vals.forEachIndexed { idx, v ->
                val x = size.width * idx / (vals.size - 1).toFloat()
                val y = size.height - 6.dp.toPx() - (v / maxVal).toFloat() * (size.height - 14.dp.toPx())
                if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            if (fillAlpha > 0f) {
                val area = Path().apply {
                    addPath(p)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(area, color.copy(alpha = fillAlpha))
            }
            drawPath(p, color = color, style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        drawSeries(samples.map { it.totalW }, Color.White, 2.2f, 0.08f)
        drawSeries(samples.map { it.c1W }, com.thaimcst.aohimonitor.protocol.PortId.C1.color, 1.8f)
        drawSeries(samples.map { it.c2W }, com.thaimcst.aohimonitor.protocol.PortId.C2.color, 1.8f)
        if (profile == ChargerProfile.C025) {
            drawSeries(samples.map { it.c3W }, com.thaimcst.aohimonitor.protocol.PortId.C3.color, 1.8f)
        }
        drawSeries(samples.map { it.aW }, com.thaimcst.aohimonitor.protocol.PortId.A.color, 1.8f)
    }
}

@Composable
fun HeroChargerStage(state: AohiUiState) {
    val maxW = state.profile.maxWatts
    val pct = min(1.0, max(0.0, state.totalWatts / maxW)).toFloat()
    val ports = state.profile.ports

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF232329), Color(0xFF0A0A0D))
                )
            )
            .border(1.dp, AohiColors.Line, RoundedCornerShape(22.dp))
            .padding(14.dp)
    ) {
        // Subtle background wattage watermark
        Text(
            text = "${maxW.toInt()}W",
            fontSize = 84.sp,
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.045f),
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Physical Port Bay illustration
                Box(
                    modifier = Modifier
                        .width(156.dp)
                        .height(66.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF6A6A72), Color(0xFF29292E))))
                        .padding(5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFFFCA28), Color(0xFFE09C00))))
                            .padding(4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Brush.verticalGradient(listOf(Color(0xFFD6D6DC), Color(0xFFA8A8B0))))
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ports.forEach { p ->
                                val active = state.ports[p]?.status == PortStatus.CHARGING
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .width(if (p.isUsbA) 12.dp else 9.dp)
                                            .height(if (p.isUsbA) 22.dp else 20.dp)
                                            .clip(RoundedCornerShape(if (p.isUsbA) 3.dp else 5.dp))
                                            .background(Color(0xFF141418))
                                            .border(
                                                1.5.dp,
                                                if (active) AohiColors.Gold else Color(0xFF44444C),
                                                RoundedCornerShape(if (p.isUsbA) 3.dp else 5.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(if (p.isUsbA) 3.5.dp else 2.5.dp)
                                                .height(12.dp)
                                                .background(AohiColors.Gold, RoundedCornerShape(1.dp))
                                        )
                                    }
                                    Text(
                                        text = p.code,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF222228)
                                    )
                                }
                            }
                        }
                    }
                }

                // Mini Charger OLED Face
                Box(
                    modifier = Modifier
                        .width(118.dp)
                        .height(120.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF5A5A62), Color(0xFF1E1E22))))
                        .padding(7.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF070709))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Canvas(modifier = Modifier.size(72.dp, 38.dp)) {
                                drawArc(
                                    color = Color(0xFF26262E),
                                    startAngle = 180f,
                                    sweepAngle = 180f,
                                    useCenter = false,
                                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round),
                                    size = Size(size.width, size.height * 2f)
                                )
                                drawArc(
                                    color = AohiColors.Gold,
                                    startAngle = 180f,
                                    sweepAngle = 180f * pct,
                                    useCenter = false,
                                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round),
                                    size = Size(size.width, size.height * 2f)
                                )
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = if (state.hasAnyTelemetry) "${state.totalWatts.roundToInt()}" else "0",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color.White
                                )
                                Text(
                                    text = "W",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = AohiColors.Gold
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                            ports.forEach { p ->
                                val on = state.ports[p]?.status == PortStatus.CHARGING
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (on) AohiColors.Gold.copy(alpha = 0.22f) else Color(0xFF18181D))
                                        .padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = p.code,
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (on) AohiColors.Gold else Color(0xFF70707A)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .border(
                                    1.5.dp,
                                    if (state.totalWatts > 0.5) AohiColors.Gold else Color.White.copy(alpha = 0.22f),
                                    CircleShape
                                )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "%.2f Wh · %s · %s".format(
                        state.totalWh,
                        state.formattedCost(state.totalWh),
                        AohiProtocol.formatDuration(state.activeSeconds)
                    ),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted
                )
                Text(
                    text = "${(pct * 100).roundToInt()}% / ${maxW.toInt()}W",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Text,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, AohiColors.Line, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}
