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
    // v5.0 Titanium & Obsidian Glass palette
    val Bg = Color(0xFF030406)
    val Surface = Color(0xFF121419)
    val Surface2 = Color(0xFF1A1D24)
    val GlassTop = Color(0xCC191C23)
    val GlassBottom = Color(0xE60D0F14)
    val Line = Color(0xFF262A33)
    val LineHi = Color(0xFF3B404C)
    val Gold = Color(0xFFFFB800)
    val GoldHi = Color(0xFFFFD966)
    val GoldDeep = Color(0xFFD99000)
    val GoldInk = Color(0xFF140D00)
    val Cyan = Color(0xFF38BDF8)
    val Ok = Color(0xFF34D399)
    val Warn = Color(0xFFFB923C)
    val Bad = Color(0xFFF87171)
    val Text = Color(0xFFF5F5F7)
    val Muted = Color(0xFF9CA3AF)
    val Dim = Color(0xFF6B7280)
    val NightRed = Color(0xFFFF453A)
    val NightRedDim = Color(0xFF991B1B)

    /** Thin metallic rim: brighter on top edge, fading down (fake specular). */
    val RimBrush: Brush
        get() = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.03f))
        )
    val GoldBrush: Brush
        get() = Brush.verticalGradient(listOf(GoldHi, Gold, GoldDeep))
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

/** Obsidian glass card — translucent gradient (no real blur needed, works on Android 7+). */
@Composable
fun AohiCard(
    modifier: Modifier = Modifier,
    bg: Color = AohiColors.Surface,
    border: Color = AohiColors.Line,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val fill = if (bg == AohiColors.Surface) {
        Brush.verticalGradient(listOf(AohiColors.GlassTop, AohiColors.GlassBottom))
    } else {
        Brush.verticalGradient(listOf(bg.copy(alpha = 0.92f), bg.copy(alpha = 0.78f)))
    }
    val rim = if (border == AohiColors.Line) AohiColors.RimBrush else Brush.verticalGradient(listOf(border, border.copy(alpha = 0.4f)))
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .border(1.dp, rim, shape)
            .padding(15.dp),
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
    val bgBrush = if (selected) {
        if (accent == AohiColors.Gold) AohiColors.GoldBrush
        else Brush.verticalGradient(listOf(accent.copy(alpha = 0.95f), accent.copy(alpha = 0.75f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.025f)))
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.dp, if (selected) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), accent.copy(alpha = 0.6f))) else AohiColors.RimBrush, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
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
    val animPct by animateFloatAsState(targetValue = pct, animationSpec = tween(450), label = "chronoPct")
    val ports = state.profile.ports
    val live = state.totalWatts > 0.5
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD61F222B), Color(0xEB0E1015), Color(0xF708090C))
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(AohiColors.Gold.copy(alpha = 0.11f), Color.Transparent),
                    radius = 700f
                )
            )
            .border(1.dp, AohiColors.RimBrush, shape)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        // Live status dot (top-left)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(9.dp)
                .clip(CircleShape)
                .background(if (live) AohiColors.Gold else Color.White.copy(alpha = 0.15f))
        )
        // Max watt badge (top-right)
        Text(
            text = "${maxW.toInt()}W",
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            color = Color(0xFFD4D8E2).copy(alpha = 0.6f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.045f))
                .border(1.dp, Color.White.copy(alpha = 0.09f), CircleShape)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Apple Watch Ultra–style luminous chrono ring
            Box(modifier = Modifier.size(224.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val rBezel = size.minDimension / 2f - 2.dp.toPx()
                    val rTick = rBezel - 7.dp.toPx()
                    val rArc = rBezel - 22.dp.toPx()
                    val arcW = 12.dp.toPx()

                    // Titanium bezel
                    drawCircle(
                        brush = Brush.verticalGradient(listOf(Color(0xFF8A909C), Color(0xFF3A3E48), Color(0xFF1A1C22))),
                        radius = rBezel,
                        center = c,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    // Minute ticks (60) + hour ticks (12)
                    for (i in 0 until 60) {
                        val a = Math.toRadians(i * 6.0 - 90.0)
                        val major = i % 5 == 0
                        val len = if (major) 8.dp.toPx() else 4.dp.toPx()
                        val cosA = kotlin.math.cos(a).toFloat()
                        val sinA = kotlin.math.sin(a).toFloat()
                        drawLine(
                            color = Color.White.copy(alpha = if (major) 0.45f else 0.18f),
                            start = Offset(c.x + cosA * (rTick + len / 2), c.y + sinA * (rTick + len / 2)),
                            end = Offset(c.x + cosA * (rTick - len / 2), c.y + sinA * (rTick - len / 2)),
                            strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    val tl = Offset(c.x - rArc, c.y - rArc)
                    val sz = Size(rArc * 2, rArc * 2)
                    // Track (270°, gap at bottom)
                    drawArc(
                        color = Color.White.copy(alpha = 0.07f),
                        startAngle = 135f, sweepAngle = 270f, useCenter = false,
                        topLeft = tl, size = sz,
                        style = Stroke(width = arcW, cap = StrokeCap.Round)
                    )
                    if (animPct > 0.003f) {
                        val sweep = 270f * animPct
                        // Glow layers (wide, low alpha) — fake bloom without RenderEffect
                        for ((w, a) in listOf(30.dp.toPx() to 0.07f, 22.dp.toPx() to 0.12f, 16.dp.toPx() to 0.2f)) {
                            drawArc(
                                color = AohiColors.Gold.copy(alpha = a),
                                startAngle = 135f, sweepAngle = sweep, useCenter = false,
                                topLeft = tl, size = sz,
                                style = Stroke(width = w, cap = StrokeCap.Round)
                            )
                        }
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.0f to AohiColors.GoldHi,
                                0.375f to AohiColors.GoldDeep,
                                0.6f to AohiColors.Gold,
                                1.0f to AohiColors.GoldHi,
                                center = c
                            ),
                            startAngle = 135f, sweepAngle = sweep, useCenter = false,
                            topLeft = tl, size = sz,
                            style = Stroke(width = arcW, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    Text(
                        text = "TOTAL OUTPUT",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.5.sp,
                        color = AohiColors.Muted
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (state.hasAnyTelemetry) "${state.totalWatts.roundToInt()}" else "0",
                            fontSize = 44.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White
                        )
                        Text(
                            text = "W",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = AohiColors.GoldHi,
                            modifier = Modifier.padding(bottom = 7.dp, start = 2.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(top = 6.dp)) {
                        ports.forEach { p ->
                            val on = state.ports[p]?.status == PortStatus.CHARGING
                            Text(
                                text = p.code,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (on) AohiColors.GoldHi else AohiColors.Dim,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (on) AohiColors.Gold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, if (on) AohiColors.Gold.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f), CircleShape)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Machined titanium port strip
            Box(
                modifier = Modifier
                    .width(248.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF525763), Color(0xFF252830), Color(0xFF181A20))))
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(11.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFFFFD65A), AohiColors.GoldDeep)))
                        .padding(2.5.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(9.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFF23262E), Color(0xFF14161B))))
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ports.forEach { p ->
                            val active = state.ports[p]?.status == PortStatus.CHARGING
                            val slotShape = RoundedCornerShape(if (p.isUsbA) 3.dp else 99.dp)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .width(if (p.isUsbA) 11.dp else 8.dp)
                                        .height(19.dp)
                                        .clip(slotShape)
                                        .background(Color(0xFF08090C))
                                        .border(1.5.dp, if (active) AohiColors.GoldHi else Color(0xFF484D59), slotShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(if (p.isUsbA) 3.dp else 2.5.dp)
                                            .height(11.dp)
                                            .background(AohiColors.Gold, RoundedCornerShape(1.dp))
                                    )
                                }
                                Text(
                                    text = p.code,
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (active) AohiColors.GoldHi else Color(0xFF9AA1B2)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.Black.copy(alpha = 0.36f))
                    .border(1.dp, Color.White.copy(alpha = 0.065f), RoundedCornerShape(13.dp))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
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
                        .background(Color.White.copy(alpha = 0.065f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
    }
}
