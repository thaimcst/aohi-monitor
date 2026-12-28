package com.thaimcst.aohimonitor.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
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
    // v5.1 Luxury Minimal palette — matte black, hairlines, champagne gold
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF0B0B0C)
    val Surface2 = Color(0xFF121214)
    val GlassTop = Color(0xFF0B0B0C)
    val GlassBottom = Color(0xFF0B0B0C)
    val Line = Color(0x16FFFFFF)
    val LineHi = Color(0x29FFFFFF)
    val Gold = Color(0xFFC9A96E)
    val GoldHi = Color(0xFFDCC28F)
    val GoldDeep = Color(0xFF9C7F4C)
    val GoldInk = Color(0xFF0B0905)
    val Cyan = Color(0xFF9DB4C8)
    val Ok = Color(0xFF8FBF9A)
    val Warn = Color(0xFFD6A35C)
    val Bad = Color(0xFFD77A72)
    val Text = Color(0xFFECECEC)
    val Muted = Color(0xFF8C8C8C)
    val Dim = Color(0xFF5C5C5C)
    val NightRed = Color(0xFFFF453A)
    val NightRedDim = Color(0xFF991B1B)

    val RimBrush: Brush
        get() = Brush.verticalGradient(listOf(Line, Line))
    val GoldBrush: Brush
        get() = Brush.verticalGradient(listOf(Gold, Gold))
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

/** Matte card with a single hairline border — no glow, no gradients. */
@Composable
fun AohiCard(
    modifier: Modifier = Modifier,
    bg: Color = AohiColors.Surface,
    border: Color = AohiColors.Line,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(18.dp),
        content = content
    )
}

/** Outline pill: champagne hairline + faint tint when selected. */
@Composable
fun PillButton(
    text: String,
    selected: Boolean,
    accent: Color = AohiColors.Gold,
    selectedText: Color = AohiColors.GoldInk,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.08f) else Color.Transparent)
            .border(1.dp, if (selected) accent else AohiColors.Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.6.sp,
            fontFamily = FontFamily.Monospace,
            color = if (selected) accent else AohiColors.Muted,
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
    val animPct by animateFloatAsState(targetValue = pct, animationSpec = tween(600), label = "dialPct")
    val ports = state.profile.ports
    val live = state.totalWatts > 0.5

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (live) AohiColors.Gold else AohiColors.Dim)
            )
            Text(
                text = "${maxW.toInt()}W",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp,
                color = AohiColors.Muted
            )
        }

        // Hairline dial — Porsche Design style
        Box(modifier = Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val rOuter = size.minDimension / 2f - 1.dp.toPx()
                val rTick = rOuter - 8.dp.toPx()
                val rArc = rOuter - 22.dp.toPx()

                drawCircle(color = Color.White.copy(alpha = 0.09f), radius = rOuter, center = c, style = Stroke(width = 1.dp.toPx()))
                for (i in 0 until 60) {
                    val a = Math.toRadians(i * 6.0 - 90.0)
                    val major = i % 5 == 0
                    val len = if (major) 7.dp.toPx() else 3.dp.toPx()
                    val cosA = kotlin.math.cos(a).toFloat()
                    val sinA = kotlin.math.sin(a).toFloat()
                    drawLine(
                        color = if (major) AohiColors.Gold.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.16f),
                        start = Offset(c.x + cosA * rTick, c.y + sinA * rTick),
                        end = Offset(c.x + cosA * (rTick - len), c.y + sinA * (rTick - len)),
                        strokeWidth = if (major) 1.2.dp.toPx() else 0.8.dp.toPx()
                    )
                }
                drawCircle(color = Color.White.copy(alpha = 0.06f), radius = rArc, center = c, style = Stroke(width = 1.5.dp.toPx()))
                if (animPct > 0.002f) {
                    drawArc(
                        color = AohiColors.Gold,
                        startAngle = -90f, sweepAngle = 360f * animPct, useCenter = false,
                        topLeft = Offset(c.x - rArc, c.y - rArc), size = Size(rArc * 2, rArc * 2),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (state.hasAnyTelemetry) "${state.totalWatts.roundToInt()}" else "0",
                        fontSize = 84.sp,
                        fontWeight = FontWeight.ExtraLight,
                        letterSpacing = (-2).sp,
                        color = AohiColors.Gold
                    )
                    Text(
                        text = "W",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Light,
                        color = AohiColors.Gold,
                        modifier = Modifier.padding(bottom = 16.dp, start = 4.dp)
                    )
                }
                Text(
                    text = "CURRENT OUTPUT",
                    fontSize = 10.sp,
                    letterSpacing = 2.4.sp,
                    color = AohiColors.Muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                    ports.forEach { p ->
                        val on = state.ports[p]?.status == PortStatus.CHARGING
                        Text(
                            text = p.code,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            color = if (on) AohiColors.Gold else AohiColors.Dim
                        )
                    }
                }
            }
        }

        // Hairline footer
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(AohiColors.Line))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 12.dp),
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
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Gold
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(AohiColors.Line))
        }
    }
}
