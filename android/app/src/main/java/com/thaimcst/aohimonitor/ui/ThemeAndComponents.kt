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
import androidx.compose.ui.graphics.PathEffect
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object AohiColors {
    // v7.0 Obsidian Studio palette — satin dark, crisp hairlines, warm champagne gold
    val Bg = Color(0xFF090A0D)
    val Surface = Color(0xFF121419)
    val Surface2 = Color(0xFF181B22)
    val GlassTop = Color(0xFF151820)
    val GlassBottom = Color(0xFF101217)
    val Line = Color(0x14FFFFFF)
    val LineHi = Color(0x26FFFFFF)
    val Gold = Color(0xFFE8B54C)
    val GoldHi = Color(0xFFF4CD78)
    val GoldDeep = Color(0xFFC9922E)
    val GoldInk = Color(0xFF140F04)
    val Cyan = Color(0xFF60A5FA)
    val Ok = Color(0xFF34D399)
    val Warn = Color(0xFFF59E0B)
    val Bad = Color(0xFFF87171)
    val Text = Color(0xFFF3F5F8)
    val Muted = Color(0xFF9FA7B8)
    val Dim = Color(0xFF61697A)
    val NightRed = Color(0xFFFF453A)
    val NightRedDim = Color(0xFF991B1B)

    val RimBrush: Brush
        get() = Brush.verticalGradient(listOf(LineHi, Line))
    val GoldBrush: Brush
        get() = Brush.verticalGradient(listOf(GoldHi, Gold))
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

/** Obsidian Studio card — clean elevated charcoal with hairline rim. */
@Composable
fun AohiCard(
    modifier: Modifier = Modifier,
    bg: Color = AohiColors.Surface,
    border: Color = AohiColors.Line,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(16.dp),
        content = content
    )
}

/** Clean segmented pill button. */
@Composable
fun PillButton(
    text: String,
    selected: Boolean,
    accent: Color = AohiColors.Gold,
    selectedText: Color = AohiColors.GoldInk,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.14f) else AohiColors.Surface2)
            .border(1.dp, if (selected) accent.copy(alpha = 0.45f) else AohiColors.Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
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
            for (i in 0..3) {
                val y = 4.dp.toPx() + (size.height - 8.dp.toPx()) * i / 3f
                drawLine(
                    color = Color.White.copy(alpha = 0.05f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }
        }
        if (values.size < 2) return@Canvas
        val hi = max(minScale, values.maxOrNull() ?: minScale) * 1.1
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
        drawPath(
            area,
            brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.24f), Color.Transparent))
        )
        drawPath(
            line,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun MultiPortPowerChartCanvas(
    samples: List<TelemetrySample>,
    profile: ChargerProfile,
    markers: List<Pair<Long, String>> = emptyList(),
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        for (i in 0..3) {
            val y = 8.dp.toPx() + (size.height - 16.dp.toPx()) * i / 3f
            drawLine(
                color = Color.White.copy(alpha = 0.06f),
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
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = fillAlpha), Color.Transparent)))
            }
            drawPath(p, color = color, style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        drawSeries(samples.map { it.totalW }, Color.White, 2.2f, 0.10f)
        drawSeries(samples.map { it.c1W }, com.thaimcst.aohimonitor.protocol.PortId.C1.color, 1.8f)
        drawSeries(samples.map { it.c2W }, com.thaimcst.aohimonitor.protocol.PortId.C2.color, 1.8f)
        if (profile.ports.contains(com.thaimcst.aohimonitor.protocol.PortId.C3)) {
            drawSeries(samples.map { it.c3W }, com.thaimcst.aohimonitor.protocol.PortId.C3.color, 1.8f)
        }
        drawSeries(samples.map { it.aW }, com.thaimcst.aohimonitor.protocol.PortId.A.color, 1.8f)

        // Vertical dashed chart markers (v7.0)
        if (markers.isNotEmpty()) {
            val t0 = samples.first().timestampMs
            val t1 = max(t0 + 1L, samples.last().timestampMs)
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            markers.forEach { (ts, _) ->
                if (ts in t0..t1) {
                    val x = ((ts - t0).toFloat() / (t1 - t0).toFloat()) * size.width
                    drawLine(
                        color = AohiColors.Gold.copy(alpha = 0.8f),
                        start = Offset(x, 4.dp.toPx()),
                        end = Offset(x, size.height - 4.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = dash
                    )
                }
            }
        }
    }
}

@Composable
fun HeroChargerStage(state: AohiUiState) {
    val maxW = state.profile.maxWatts
    val pct = min(1.0, max(0.0, state.totalWatts / maxW)).toFloat()
    val animPct by animateFloatAsState(targetValue = pct, animationSpec = tween(550), label = "dialPct")
    val ports = state.profile.ports
    val live = state.totalWatts > 0.5
    val cardShape = RoundedCornerShape(24.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Brush.verticalGradient(listOf(AohiColors.GlassTop, AohiColors.GlassBottom)))
            .border(1.dp, AohiColors.Line, cardShape)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top status row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (live) AohiColors.Gold else AohiColors.Dim)
                )
                Text(
                    text = if (live) state.tr("Đang sạc", "Charging") else state.tr("Đang chờ", "Standby"),
                    fontSize = 11.5.sp,
                    color = AohiColors.Muted
                )
            }
            Text(
                text = "${maxW.toInt()}W",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = AohiColors.Muted,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(1.dp, AohiColors.Line, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }

        // 270° Obsidian Studio precision gauge
        Box(modifier = Modifier.size(232.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val rTick = size.minDimension / 2f - 4.dp.toPx()
                val rArc = rTick - 12.dp.toPx()
                val arcW = 8.dp.toPx()

                // 36 crisp ticks along the 270° arc
                for (i in 0..36) {
                    val deg = 135.0 + i * (270.0 / 36.0)
                    val a = Math.toRadians(deg)
                    val major = i % 6 == 0
                    val len = if (major) 6.dp.toPx() else 3.dp.toPx()
                    val ca = cos(a).toFloat()
                    val sa = sin(a).toFloat()
                    drawLine(
                        color = Color.White.copy(alpha = if (major) 0.24f else 0.11f),
                        start = Offset(c.x + ca * rTick, c.y + sa * rTick),
                        end = Offset(c.x + ca * (rTick - len), c.y + sa * (rTick - len)),
                        strokeWidth = if (major) 1.3.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                val tl = Offset(c.x - rArc, c.y - rArc)
                val sz = Size(rArc * 2, rArc * 2)
                drawArc(
                    color = Color.White.copy(alpha = 0.07f),
                    startAngle = 135f, sweepAngle = 270f, useCenter = false,
                    topLeft = tl, size = sz,
                    style = Stroke(width = arcW, cap = StrokeCap.Round)
                )
                if (animPct > 0.002f) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to AohiColors.GoldHi,
                            0.38f to AohiColors.GoldDeep,
                            0.68f to AohiColors.Gold,
                            1.0f to AohiColors.GoldHi,
                            center = c
                        ),
                        startAngle = 135f, sweepAngle = 270f * animPct, useCenter = false,
                        topLeft = tl, size = sz,
                        style = Stroke(width = arcW, cap = StrokeCap.Round)
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = state.tr("CÔNG SUẤT", "POWER"),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp,
                    color = AohiColors.Muted
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (state.hasAnyTelemetry) "${state.totalWatts.roundToInt()}" else "0",
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-2).sp,
                        color = Color.White
                    )
                    Text(
                        text = "W",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                        color = AohiColors.Gold,
                        modifier = Modifier.padding(bottom = 11.dp, start = 3.dp)
                    )
                }
                Text(
                    text = "${(pct * 100).roundToInt()}% / ${maxW.toInt()}W",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.045f))
                        .border(1.dp, AohiColors.Line, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ports.forEach { p ->
                        val on = state.ports[p]?.status == PortStatus.CHARGING
                        Text(
                            text = p.code,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (on) AohiColors.GoldHi else AohiColors.Dim,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (on) AohiColors.Gold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.035f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // 3-column architectural stats footer
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(AohiColors.Line))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.tr("Điện năng", "Energy"), fontSize = 10.5.sp, color = AohiColors.Muted)
                    Text("%.2f Wh".format(state.totalWh), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = AohiColors.Text)
                }
                Box(Modifier.width(1.dp).height(26.dp).background(AohiColors.Line))
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.tr("Thời gian", "Duration"), fontSize = 10.5.sp, color = AohiColors.Muted)
                    Text(AohiProtocol.formatDuration(state.activeSeconds), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = AohiColors.Text)
                }
                Box(Modifier.width(1.dp).height(26.dp).background(AohiColors.Line))
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.tr("Nhiệt độ", "Temp"), fontSize = 10.5.sp, color = AohiColors.Muted)
                    Text(state.temperatureC?.let { "$it°C" } ?: "--°C", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = AohiColors.GoldHi)
                }
            }
        }
    }
}
