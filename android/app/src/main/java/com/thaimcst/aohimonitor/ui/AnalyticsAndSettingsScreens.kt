package com.thaimcst.aohimonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.thaimcst.aohimonitor.ble.AohiBleViewModel
import com.thaimcst.aohimonitor.ble.AohiUiState
import com.thaimcst.aohimonitor.ble.ConnState
import com.thaimcst.aohimonitor.protocol.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ==================== TAB 3: ANALYTICS & CABLE LAB ====================
@Composable
fun AnalyticsScreen(
    state: AohiUiState,
    vm: AohiBleViewModel,
    onShareCsv: () -> Unit,
    onShareReport: () -> Unit
) {
    var windowSec by remember { mutableIntStateOf(60) }
    val filteredHistory = remember(state.history, windowSec, state.nowMs) {
        if (windowSec <= 0 || state.history.isEmpty()) state.history
        else {
            val cutoff = state.history.last().timestampMs - windowSec * 1000L
            state.history.filter { it.timestampMs >= cutoff }
        }
    }

    val bars = vm.last7DaysBars()
    val todayWh = bars.lastOrNull()?.wh ?: 0.0
    val sum7Wh = bars.sumOf { it.wh }
    val sum30Wh = vm.last30DaysWh()
    val maxBarWh = max(5.0, bars.maxOfOrNull { it.wh } ?: 5.0)
    val report = vm.computeSessionReport()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Multi-port Power Chart
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(state.tr("Biểu đồ công suất đa cổng", "Multi-Port Power Chart"), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(60 to "60s", 300 to "5p", 900 to "15p", 0 to state.tr("Tất cả", "All")).forEach { (sec, lbl) ->
                        PillButton(lbl, selected = windowSec == sec) { windowSec = sec }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            MultiPortPowerChartCanvas(
                samples = filteredHistory,
                profile = state.profile,
                markers = state.chartMarkers,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendDot(state.tr("Tổng", "Total"), Color.White)
                state.profile.ports.forEach { p -> LegendDot(p.code, p.color) }
            }
        }

        // Per-Port 3-Layer Lab Waveform (V / A / W Oscilloscope)
        PortLabWaveformCard(state = state, samples = filteredHistory)

        // v7.0 Quick Chart Markers
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Gắn mốc biểu đồ (${state.chartMarkers.size})", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton("+ Game", selected = false) { vm.addChartMarker("Bật game") }
                    PillButton("+ Đổi cáp", selected = false) { vm.addChartMarker("Đổi cáp") }
                    PillButton("+ Mốc", selected = true) { vm.addChartMarker("Mốc #${state.chartMarkers.size + 1}") }
                }
            }
        }

        // Session Curve & Health Report Card
        AohiCard {
            val gradeColor = when (report.grade) {
                "A+" -> AohiColors.Ok
                "A" -> AohiColors.Gold
                "B" -> AohiColors.Warn
                "C" -> AohiColors.Bad
                else -> AohiColors.Muted
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Báo cáo phân tích phiên sạc", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(report.gradeNote, fontSize = 11.sp, color = AohiColors.Muted)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(gradeColor.copy(alpha = 0.16f))
                        .border(1.dp, gradeColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(report.grade, fontSize = 15.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = gradeColor)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                ReportMetricTile("TB Công suất", "%.1f W".format(report.avgWatts), Modifier.weight(1f))
                ReportMetricTile("Đỉnh phiên", "%.1f W".format(report.peakWatts), Modifier.weight(1f))
                ReportMetricTile("Đỉnh nhiệt", report.maxTempC?.let { "$it °C" } ?: "–", Modifier.weight(1f))
            }
            if (report.sampleCount > 0) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(AohiColors.Surface2)
                ) {
                    if (report.fastPct > 0) Box(Modifier.weight(report.fastPct.toFloat()).fillMaxHeight().background(AohiColors.Gold))
                    if (report.mediumPct > 0) Box(Modifier.weight(report.mediumPct.toFloat()).fillMaxHeight().background(AohiColors.Cyan))
                    if (report.tricklePct > 0) Box(Modifier.weight(report.tricklePct.toFloat()).fillMaxHeight().background(AohiColors.Ok))
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LegendDot("Nhanh ${report.fastPct}%", AohiColors.Gold)
                    LegendDot("Vừa ${report.mediumPct}%", AohiColors.Cyan)
                    LegendDot("Nhỏ giọt ${report.tricklePct}%", AohiColors.Ok)
                }
            }
            Spacer(Modifier.height(10.dp))
            val ctxLocal = androidx.compose.ui.platform.LocalContext.current
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Chép báo cáo chữ", selected = false, modifier = Modifier.weight(1f)) {
                    onShareReport()
                }
                PillButton("Tải ảnh PNG", selected = true, modifier = Modifier.weight(1f)) {
                    vm.shareReportPng(ctxLocal)
                }
            }
        }

        // 7-Day / 30-Day Energy & Cost Dashboard
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Thống kê điện năng (7 & 30 ngày)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    "Xóa",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = AohiColors.Bad,
                    modifier = Modifier.clickable { vm.clearDailyEnergy() }.padding(4.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DailyKpiBox("Hôm nay", todayWh, state.formattedCost(todayWh), Modifier.weight(1f))
                DailyKpiBox("7 ngày", sum7Wh, state.formattedCost(sum7Wh), Modifier.weight(1f))
                DailyKpiBox("30 ngày", sum30Wh, state.formattedCost(sum30Wh), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.38f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEach { bar ->
                    val ratio = min(1.0, max(0.06, bar.wh / maxBarWh)).toFloat()
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (bar.wh >= 10.0) "${bar.wh.roundToInt()}" else "%.1f".format(bar.wh),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (bar.isToday) AohiColors.Gold else AohiColors.Muted
                        )
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(62.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.White.copy(alpha = 0.05f)),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(ratio)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (bar.isToday) AohiColors.Gold else AohiColors.Gold.copy(alpha = 0.55f))
                            )
                        }
                        Text(
                            text = bar.label,
                            fontSize = 9.5.sp,
                            fontWeight = if (bar.isToday) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            color = if (bar.isToday) AohiColors.Gold else AohiColors.Dim
                        )
                    }
                }
            }
        }

        // Cable Benchmark A vs B (10s Head-to-Head)
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("So sánh 2 dây cáp (A vs B)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    "Xóa",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = AohiColors.Bad,
                    modifier = Modifier.clickable { vm.clearCableBench() }.padding(4.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.profile.ports.forEach { p ->
                    PillButton(p.code, selected = state.benchPort == p, accent = p.color, modifier = Modifier.weight(1f)) {
                        vm.setBenchPort(p)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BenchSlotCard(
                    title = "Cáp A",
                    slot = "A",
                    res = state.benchSlotA,
                    isRunning = state.benchRunningSlot == "A",
                    remSec = state.benchRemainingSec,
                    isWinner = (state.benchSlotA?.score ?: 0) > (state.benchSlotB?.score ?: 0) && state.benchSlotB != null,
                    modifier = Modifier.weight(1f),
                    onStart = { vm.startCableBench("A") }
                )
                BenchSlotCard(
                    title = "Cáp B",
                    slot = "B",
                    res = state.benchSlotB,
                    isRunning = state.benchRunningSlot == "B",
                    remSec = state.benchRemainingSec,
                    isWinner = (state.benchSlotB?.score ?: 0) > (state.benchSlotA?.score ?: 0) && state.benchSlotA != null,
                    modifier = Modifier.weight(1f),
                    onStart = { vm.startCableBench("B") }
                )
            }
            val a = state.benchSlotA
            val b = state.benchSlotB
            if (a != null && b != null) {
                Spacer(Modifier.height(8.dp))
                val dw = a.avgW - b.avgW
                val msg = when {
                    abs(a.score - b.score) <= 1 -> "Hai dây cáp tương đương nhau (%.1fW vs %.1fW)".format(a.avgW, b.avgW)
                    a.score > b.score -> "🏆 Cáp A tốt hơn (%d vs %d điểm · %+.1fW)".format(a.score, b.score, dw)
                    else -> "🏆 Cáp B tốt hơn (%d vs %d điểm · %+.1fW)".format(b.score, a.score, -dw)
                }
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AohiColors.Gold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AohiColors.Gold.copy(alpha = 0.14f))
                        .border(1.dp, AohiColors.Gold.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(vertical = 8.dp, horizontal = 10.dp)
                )
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 10.dp))
            var cableNameDraft by remember { mutableStateOf("") }
            Text("Sổ đo & xếp hạng dây cáp (${state.savedCables.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = cableNameDraft,
                    onValueChange = { cableNameDraft = it.take(28) },
                    placeholder = { Text("Tên dây cáp (vd: AOHI 240W)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                PillButton("Lưu A", selected = state.benchSlotA != null) {
                    vm.saveBenchCableToVault("A", cableNameDraft)
                    cableNameDraft = ""
                }
                PillButton("Lưu B", selected = state.benchSlotB != null) {
                    vm.saveBenchCableToVault("B", cableNameDraft)
                    cableNameDraft = ""
                }
            }
            if (state.savedCables.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    state.savedCables.sortedByDescending { it.score }.forEachIndexed { idx, c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AohiColors.Surface2)
                                .border(1.dp, AohiColors.Line, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("#${idx + 1} ${c.name} · ${c.score}/100", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("TB %.1fW · Đỉnh %.1fW · ΔV %.2fV · %s".format(c.avgW, c.peakW, c.rippleV, c.grade), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                            }
                            Text("Xóa", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AohiColors.Bad, modifier = Modifier.clickable { vm.deleteSavedCable(c.id) }.padding(4.dp))
                        }
                    }
                }
            }
        }

        // Saved Sessions + Tools
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Lịch sử phiên sạc (${state.savedSessions.size})", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (state.savedSessions.isNotEmpty()) {
                    Text(
                        "Xóa hết",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AohiColors.Bad,
                        modifier = Modifier.clickable { vm.clearSavedSessions() }.padding(4.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("Lưu phiên", selected = true, modifier = Modifier.weight(1f)) { vm.saveCurrentSession() }
                PillButton("Chia sẻ CSV", selected = false, modifier = Modifier.weight(1f)) { onShareCsv() }
                PillButton("Đặt lại", selected = false, modifier = Modifier.weight(1f)) { vm.resetSession() }
            }
            Spacer(Modifier.height(10.dp))
            if (state.savedSessions.isEmpty()) {
                Text("Chưa có phiên nào được lưu.", fontSize = 12.sp, color = AohiColors.Dim)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    state.savedSessions.take(10).forEach { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AohiColors.Surface2)
                                .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${s.dateText} · ${AohiProtocol.formatDuration(s.durationSec.toDouble())} · ${s.reason}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = AohiColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("%.2f Wh".format(s.energyWh), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
                                Text("Đỉnh %.1fW · %s".format(s.peakW, s.costText), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                            }
                        }
                    }
                }
            }
        }

        // PD Protocol & Charging Event Timeline
        AohiCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Nhật ký sự kiện PD & Sạc (${state.pdEvents.size})", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (state.pdEvents.isNotEmpty()) {
                    Text("Xóa", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AohiColors.Bad, modifier = Modifier.clickable { vm.clearPdEvents() })
                }
            }
            Text("Tự ghi lại khi đổi giao thức PD/PPS, cắm/rút máy, bảo vệ nhiệt, Power Cap và lịch hẹn.", fontSize = 10.5.sp, color = AohiColors.Muted)
            Spacer(Modifier.height(8.dp))
            if (state.pdEvents.isEmpty()) {
                Text("Chưa có sự kiện nào — cắm thiết bị hoặc đổi chế độ để xem mốc thời gian.", fontSize = 11.5.sp, color = AohiColors.Dim)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    state.pdEvents.take(16).forEach { ev ->
                        val badgeColor = when (ev.severity) {
                            "ok" -> AohiColors.Ok
                            "warn" -> AohiColors.Warn
                            "bad" -> AohiColors.Bad
                            else -> AohiColors.Gold
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AohiColors.Surface2)
                                .border(1.dp, AohiColors.Line, RoundedCornerShape(10.dp))
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(ev.timeText, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Dim)
                            Text(
                                ev.tag,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = badgeColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(badgeColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                            Text(
                                ev.message,
                                fontSize = 11.sp,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
    }
}

@Composable
private fun DailyKpiBox(title: String, wh: Double, cost: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AohiColors.Surface2)
            .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 10.sp, color = AohiColors.Muted)
        Text("%.1f Wh".format(wh), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White, maxLines = 1)
        Text(cost, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
    }
}

@Composable
private fun BenchSlotCard(
    title: String,
    slot: String,
    res: CableBenchResult?,
    isRunning: Boolean,
    remSec: Int,
    isWinner: Boolean,
    modifier: Modifier,
    onStart: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isWinner) AohiColors.Ok.copy(alpha = 0.08f) else AohiColors.Surface2)
            .border(1.dp, if (isWinner) AohiColors.Ok.copy(alpha = 0.55f) else AohiColors.Line, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            PillButton(if (isRunning) "${remSec}s" else "Đo 10s", selected = isRunning, onClick = onStart)
        }
        if (res != null) {
            Text("TB %.1fW · Đỉnh %.1fW".format(res.avgW, res.peakW), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White)
            Text("%.1fV · %.2fA · Δ%.2fV".format(res.peakV, res.peakA, res.rippleV), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
            Text("${res.grade} · ${res.score}/100", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = if (isWinner) AohiColors.Ok else AohiColors.Gold)
        } else {
            Text(if (isRunning) "Đang lấy mẫu…" else "Chưa đo dữ liệu", fontSize = 11.sp, color = AohiColors.Dim, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun ReportMetricTile(title: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(AohiColors.Surface2)
            .border(1.dp, AohiColors.Line, RoundedCornerShape(11.dp))
            .padding(vertical = 8.dp, horizontal = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 9.5.sp, color = AohiColors.Muted, maxLines = 1)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun PortLabWaveformCard(state: AohiUiState, samples: List<TelemetrySample>) {
    var labPort by remember { mutableStateOf(PortId.C1) }
    val activePort = if (state.profile.ports.contains(labPort)) labPort else PortId.C1

    val vList = remember(samples, activePort) {
        samples.map { s ->
            when (activePort) {
                PortId.C1 -> s.v1; PortId.C2 -> s.v2; PortId.C3 -> s.v3; PortId.A -> s.va
            }
        }
    }
    val aList = remember(samples, activePort) {
        samples.map { s ->
            when (activePort) {
                PortId.C1 -> s.i1; PortId.C2 -> s.i2; PortId.C3 -> s.i3; PortId.A -> s.ia
            }
        }
    }
    val wList = remember(samples, activePort) {
        samples.map { s ->
            when (activePort) {
                PortId.C1 -> s.c1W; PortId.C2 -> s.c2W; PortId.C3 -> s.c3W; PortId.A -> s.aW
            }
        }
    }

    val vActive = vList.filter { it > 0.5 }
    val vMin = vActive.minOrNull() ?: 0.0
    val vMax = vActive.maxOrNull() ?: 0.0
    val aPeak = aList.maxOrNull() ?: 0.0
    val wPeak = wList.maxOrNull() ?: 0.0

    AohiCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(state.tr("Phòng Lab V / A / W từng cổng", "Per-Port V / A / W Lab Scope"), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                state.profile.ports.forEach { p ->
                    PillButton(p.code, selected = activePort == p, accent = p.color) { labPort = p }
                }
            }
        }
        Text(
            state.tr("Soi đồng thời Điện áp (V), Dòng điện (A) và Công suất (W) của cổng ${activePort.label}.", "Simultaneous Voltage (V), Current (A), and Power (W) curves for ${activePort.label}."),
            fontSize = 10.5.sp,
            color = AohiColors.Muted
        )
        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(135.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
        ) {
            val pad = 8.dp.toPx()
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            for (i in 0..4) {
                val y = pad + h * i / 4f
                drawLine(Color.White.copy(alpha = 0.07f), Offset(pad, y), Offset(pad + w, y), strokeWidth = 1f)
            }
            if (samples.size >= 2) {
                fun drawSeries(vals: List<Double>, scaleMax: Double, color: Color, strokePx: Float) {
                    val path = Path()
                    val den = max(1.0, scaleMax)
                    vals.forEachIndexed { idx, value ->
                        val x = pad + w * idx / (vals.size - 1).toFloat()
                        val y = pad + h - (min(1.0, max(0.0, value / den)).toFloat() * h)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = color, style = Stroke(width = strokePx, cap = StrokeCap.Round))
                }
                val wScale = max(20.0, wPeak * 1.15)
                val vScale = max(10.0, vMax * 1.15)
                val aScale = max(2.0, aPeak * 1.2)
                drawSeries(wList, wScale, AohiColors.Gold, 2.6.dp.toPx())
                drawSeries(vList, vScale, AohiColors.Cyan, 2.0.dp.toPx())
                drawSeries(aList, aScale, AohiColors.Ok, 2.0.dp.toPx())
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LegendDot("W (%.1fW)".format(wList.lastOrNull() ?: 0.0), AohiColors.Gold)
            LegendDot("V (%.2fV)".format(vList.lastOrNull() ?: 0.0), AohiColors.Cyan)
            LegendDot("A (%.2fA)".format(aList.lastOrNull() ?: 0.0), AohiColors.Ok)
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ReportMetricTile("ΔV / Max V", "%.2fV / %.1fV".format(max(0.0, vMax - vMin), vMax), Modifier.weight(1f))
            ReportMetricTile(state.tr("Đỉnh Dòng", "Peak Amp"), "%.2f A".format(aPeak), Modifier.weight(1f))
            ReportMetricTile(state.tr("Đỉnh Công suất", "Peak Watt"), "%.1f W".format(wPeak), Modifier.weight(1f))
        }
    }
}

// ==================== TAB 4: SETTINGS & DIAGNOSTICS ====================
@Composable
fun SettingsScreen(
    state: AohiUiState,
    vm: AohiBleViewModel,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onPickStandbyImage: () -> Unit
) {
    var signText by remember { mutableStateOf("AOHI PRO") }
    var customTag by remember { mutableStateOf("1A") }
    var customVal by remember { mutableStateOf("01") }
    var schedHour by remember { mutableIntStateOf(5) }
    var schedMin by remember { mutableIntStateOf(30) }
    var schedPort by remember { mutableStateOf("ALL") }
    var schedTurnOn by remember { mutableStateOf(false) }
    var editingChargerAddr by remember { mutableStateOf<String?>(null) }
    var editingNickname by remember { mutableStateOf("") }
    var tgTokenDraft by remember(state.telegramBotToken) { mutableStateOf(state.telegramBotToken) }
    var tgChatDraft by remember(state.telegramChatId) { mutableStateOf(state.telegramChatId) }
    var webhookDraft by remember(state.webhookUrl) { mutableStateOf(state.webhookUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Bilingual Language Switcher (VI / EN)
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.tr("Ngôn ngữ giao diện (Language)", "App Language (Ngôn ngữ)"), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(state.tr("Chuyển nhanh Tiếng Việt / English", "Switch between Vietnamese and English"), fontSize = 10.5.sp, color = AohiColors.Muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton("Tiếng Việt", selected = !state.isEn) { vm.setLanguage("vi") }
                    PillButton("English", selected = state.isEn) { vm.setLanguage("en") }
                }
            }
        }

        // Telegram Bot & Home Assistant / Webhook Push Alerts
        AohiCard {
            Text(state.tr("Telegram Bot & Home Assistant Webhook", "Telegram Bot & Home Assistant Webhook"), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                state.tr(
                    "Tự gửi cảnh báo quá nhiệt, lỏng cáp, Auto Cut-off, Power Cap và lịch hẹn tới Telegram hoặc Webhook nội bộ.",
                    "Push overheat, unplug, Auto Cut-off, Power Cap, and schedule alerts to Telegram or Home Assistant Webhook."
                ),
                fontSize = 10.5.sp,
                color = AohiColors.Muted
            )
            Spacer(Modifier.height(8.dp))
            SettingSwitchRow(
                state.tr("Bật đẩy cảnh báo ra ngoài", "Enable External Push Alerts"),
                state.tr("Gửi tự động qua mạng khi có sự kiện cảnh báo", "Automatically POST alerts when events fire"),
                state.webhookPushEnabled
            ) { vm.setWebhookPushEnabled(it) }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tgTokenDraft,
                onValueChange = { tgTokenDraft = it },
                label = { Text("Telegram Bot Token", fontSize = 10.5.sp) },
                placeholder = { Text("123456:ABC-DEF...", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = tgChatDraft,
                onValueChange = { tgChatDraft = it },
                label = { Text("Telegram Chat ID", fontSize = 10.5.sp) },
                placeholder = { Text("-1001234567890 hoặc ID cá nhân", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = webhookDraft,
                onValueChange = { webhookDraft = it },
                label = { Text("Webhook / Home Assistant URL", fontSize = 10.5.sp) },
                placeholder = { Text("http://192.168.1.10:8123/api/webhook/aohi", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(state.tr("Lưu cấu hình", "Save Config"), selected = true, modifier = Modifier.weight(1f)) {
                    vm.setTelegramConfig(tgTokenDraft, tgChatDraft)
                    vm.setWebhookUrl(webhookDraft)
                    vm.showToast(state.tr("Đã lưu cấu hình Telegram / Webhook!", "Saved Telegram / Webhook settings!"))
                }
                PillButton(state.tr("Gửi thử (Test)", "Send Test"), selected = false, modifier = Modifier.weight(1f)) {
                    vm.setTelegramConfig(tgTokenDraft, tgChatDraft)
                    vm.setWebhookUrl(webhookDraft)
                    vm.sendTestWebhookAlert()
                }
            }
            if (state.lastWebhookStatus.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(state.lastWebhookStatus, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
            }
        }

        // Background Live Notification + Auto-Connect + Auto StandBy
        AohiCard {
            Text("Chạy nền, Tự kết nối & Màn hình chờ", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))

            SettingSwitchRow(
                "Chạy nền + Thanh công suất trực tiếp",
                "Hiện Watt & nhiệt độ ngoài màn hình khóa, giữ BLE sống cho Auto Cut-off & Lịch",
                state.backgroundLiveBarEnabled
            ) { vm.setBackgroundLiveBar(it) }

            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            SettingSwitchRow(
                "Tự động nối củ sạc đã lưu khi mở app",
                if (state.savedChargerMac.isNotEmpty()) "Đã lưu: ${state.savedChargerName} (${state.savedChargerMac})"
                else "Chưa lưu củ sạc nào — kết nối 1 lần để tự nhớ",
                state.autoConnectEnabled
            ) { vm.setAutoConnect(it) }

            if (state.savedChargerMac.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Nối lại ngay", selected = true) { vm.tryAutoConnectSavedCharger() }
                    PillButton("Quên củ sạc", selected = false) { vm.forgetSavedCharger() }
                }
            }

            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            Text("Màn hình chờ tự động (Auto StandBy + chống burn-in)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("Tự chuyển sang Desk OLED khi không chạm màn hình & tự bừng sáng khi cắm sạc", fontSize = 10.5.sp, color = AohiColors.Muted)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Tắt", 30 to "30s", 60 to "1 phút", 120 to "2 phút").forEach { (sec, lbl) ->
                    PillButton(lbl, selected = state.autoStandbySec == sec, modifier = Modifier.weight(1f)) {
                        vm.setAutoStandbySec(sec)
                    }
                }
            }
        }

        // Multi-Charger Profile Manager
        AohiCard {
            Text("Quản lý nhiều củ sạc AOHI (${state.savedChargers.size})", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Tự lưu các củ sạc từng kết nối — đặt tên riêng (vd: Bàn làm việc, Balo du lịch) và chuyển nhanh 1 chạm.", fontSize = 10.5.sp, color = AohiColors.Muted)
            Spacer(Modifier.height(8.dp))
            if (state.savedChargers.isEmpty()) {
                Text("Chưa có củ sạc nào trong danh sách. Hãy kết nối 1 lần để tự lưu.", fontSize = 11.5.sp, color = AohiColors.Dim)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    state.savedChargers.forEach { ch ->
                        val isCurrent = state.connState == ConnState.CONNECTED && state.savedChargerMac == ch.address
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) AohiColors.Gold.copy(alpha = 0.08f) else AohiColors.Surface2)
                                .border(1.dp, if (isCurrent) AohiColors.Gold.copy(alpha = 0.55f) else AohiColors.Line, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ch.displayName, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${ch.defaultName} · ${ch.address}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted, maxLines = 1)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    PillButton(if (isCurrent) "Đang nối" else "Kết nối", selected = isCurrent) {
                                        if (!isCurrent) vm.connectSavedCharger(ch.address)
                                    }
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Đặt tên",
                                        tint = AohiColors.Gold,
                                        modifier = Modifier.size(18.dp).clickable {
                                            editingChargerAddr = if (editingChargerAddr == ch.address) null else ch.address
                                            editingNickname = ch.nickname
                                        }
                                    )
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Xóa",
                                        tint = AohiColors.Bad,
                                        modifier = Modifier.size(18.dp).clickable { vm.removeSavedCharger(ch.address) }
                                    )
                                }
                            }
                            if (editingChargerAddr == ch.address) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = editingNickname,
                                        onValueChange = { editingNickname = it.take(24) },
                                        placeholder = { Text("Tên riêng (vd: Bàn làm việc)", fontSize = 11.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    PillButton("Lưu", selected = true) {
                                        vm.renameSavedCharger(ch.address, editingNickname)
                                        editingChargerAddr = null
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Real-Time Clock Schedule Card (HH:mm)
        AohiCard {
            Text("Lịch bật/tắt theo khung giờ thực tế", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Tự bật hoặc ngắt cổng đúng giờ mỗi ngày (kết hợp Chạy nền để hoạt động khi tắt màn hình).", fontSize = 10.5.sp, color = AohiColors.Muted)
            Spacer(Modifier.height(8.dp))

            // Quick 1-tap schedule templates
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("+ 01:00 Tắt hết", selected = false, modifier = Modifier.weight(1f)) {
                    vm.addClockSchedule(1, 0, "ALL", false)
                }
                PillButton("+ 05:30 Bật hết", selected = false, modifier = Modifier.weight(1f)) {
                    vm.addClockSchedule(5, 30, "ALL", true)
                }
                PillButton("+ 23:30 Tắt C1", selected = false, modifier = Modifier.weight(1f)) {
                    vm.addClockSchedule(23, 30, "C1", false)
                }
            }

            Spacer(Modifier.height(10.dp))

            // Custom schedule creator
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.34f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Giờ: %02d:%02d".format(schedHour, schedMin), fontSize = 15.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        PillButton("-1g", selected = false) { schedHour = (schedHour + 23) % 24 }
                        PillButton("+1g", selected = false) { schedHour = (schedHour + 1) % 24 }
                        PillButton("+15p", selected = false) { schedMin = (schedMin + 15) % 60 }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val opts = listOf("ALL") + state.profile.ports.map { it.code }
                    opts.forEach { code ->
                        PillButton(if (code == "ALL") "Tất cả" else code, selected = schedPort == code, modifier = Modifier.weight(1f)) {
                            schedPort = code
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton("Tắt nguồn", selected = !schedTurnOn, accent = AohiColors.Bad, modifier = Modifier.weight(1f)) { schedTurnOn = false }
                    PillButton("Bật nguồn", selected = schedTurnOn, accent = AohiColors.Ok, modifier = Modifier.weight(1f)) { schedTurnOn = true }
                    PillButton("Thêm lịch", selected = true, modifier = Modifier.weight(1f)) {
                        vm.addClockSchedule(schedHour, schedMin, schedPort, schedTurnOn)
                    }
                }
            }

            if (state.clockSchedules.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.clockSchedules.forEach { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AohiColors.Surface2)
                                .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${rule.timeLabel} · ${rule.actionLabel} (${rule.portLabel})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rule.enabled) Color.White else AohiColors.Muted
                                )
                                Text(
                                    if (rule.lastFiredDay.isEmpty()) "Lặp lại mỗi ngày" else "Lần chạy gần nhất: ${rule.lastFiredDay}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = AohiColors.Dim
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { vm.toggleClockSchedule(rule.id, it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = AohiColors.Gold, checkedThumbColor = AohiColors.GoldInk)
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Xóa",
                                tint = AohiColors.Bad,
                                modifier = Modifier.size(20.dp).clickable { vm.deleteClockSchedule(rule.id) }
                            )
                        }
                    }
                }
            }
        }

        // Smart Protection Settings + Power Cap + Quiet Hours
        AohiCard {
            Text("Bảo vệ thông minh & Tùy chọn", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))

            SettingSwitchRow("Bảo vệ quá nhiệt chủ động", "Vượt ngưỡng tự hạ Turbo → Smart Mode", state.thermalAutoProtect) {
                vm.setThermalAutoProtect(it)
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            Text("Giới hạn công suất tổng (Power Cap Guard)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("Tiện cho UPS, ổ điện du lịch, máy bay — tự cảnh báo & hạ Turbo → Smart khi vượt.", fontSize = 10.5.sp, color = AohiColors.Muted)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0 to "Tắt", 65 to "65W", 100 to "100W", 140 to "140W", 170 to "170W").forEach { (w, lbl) ->
                    PillButton(lbl, selected = state.powerCapWatts == w, modifier = Modifier.weight(1f)) { vm.setPowerCapWatts(w) }
                }
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            Text("Ngưỡng nhiệt độ cảnh báo (${state.hotThresholdC} °C)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(50, 55, 60, 65, 70).forEach { t ->
                    PillButton("${t}°C", selected = state.hotThresholdC == t, modifier = Modifier.weight(1f)) { vm.setHotThreshold(t) }
                }
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            Text("Thời gian chờ Auto Cut-off (< 2W)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(1, 3, 5, 10).forEach { m ->
                    PillButton("${m}p", selected = state.cutoffDelayMinutes == m, modifier = Modifier.weight(1f)) { vm.setCutoffDelay(m) }
                }
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            SettingSwitchRow("Đọc thông báo giọng nói (TTS)", state.activeVoiceLabel, state.voiceAlertsEnabled) {
                vm.setVoiceAlertsEnabled(it)
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PillButton("Chị Google HD", selected = state.voiceProfile == "google_hd", modifier = Modifier.weight(1f)) { vm.selectVoiceProfile("google_hd") }
                PillButton("Nam Trầm", selected = state.voiceProfile == "male_warm", modifier = Modifier.weight(1f)) { vm.selectVoiceProfile("male_warm") }
            }
            Spacer(Modifier.height(5.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PillButton("Nữ Miền Bắc", selected = state.voiceProfile == "female_north", modifier = Modifier.weight(1f)) { vm.selectVoiceProfile("female_north") }
                PillButton("Nữ Dịu Nhẹ", selected = state.voiceProfile == "female_soft", modifier = Modifier.weight(1f)) { vm.selectVoiceProfile("female_soft") }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tốc độ:", color = AohiColors.Muted, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                listOf(0.82f to "Chậm", 0.95f to "Rõ (chuẩn)", 1.08f to "Nhanh").forEach { (r, lbl) ->
                    val on = kotlin.math.abs(state.voiceRate - r) < 0.04f
                    PillButton(lbl, selected = on, modifier = Modifier.weight(1f)) { vm.setVoiceRate(r) }
                }
            }
            if (state.availableViVoices.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Giọng hệ thống cài trên máy:", color = AohiColors.Muted, fontSize = 10.5.sp)
                Spacer(Modifier.height(4.dp))
                state.availableViVoices.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        pair.forEach { (vName, vLabel) ->
                            val isChosen = state.voiceProfile == "custom" && state.voiceName == vName
                            PillButton(vLabel, selected = isChosen, modifier = Modifier.weight(1f)) { vm.selectViVoice(vName) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            val ttsCtx = androidx.compose.ui.platform.LocalContext.current
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("Nghe thử giọng Việt", selected = true, modifier = Modifier.weight(1f)) {
                    vm.speakAlert("Bộ sạc A O H I đã sẵn sàng thông báo bằng giọng nói tiếng Việt rõ ràng.", force = true)
                }
                PillButton("Tải giọng Google Việt", selected = false, modifier = Modifier.weight(1f)) {
                    vm.openAndroidTtsSettings(ttsCtx)
                }
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            SettingSwitchRow("Giờ yên lặng ban đêm (22:00 – 07:00)", "Tắt chuông thông báo đêm nhưng Auto Cut-off & Lịch vẫn chạy ngầm", state.quietHoursEnabled) {
                vm.setQuietHours(it)
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            SettingSwitchRow("Cảnh báo lỏng cáp / rớt sạc đột ngột", "Báo ngay khi đang sạc ≥ 10W tụt về 0W", state.unplugAlertEnabled) {
                vm.setUnplugAlert(it)
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            SettingSwitchRow("Báo khi thiết bị gần đầy", "Gửi thông báo Android khi công suất < 2W", state.notifyNearFull) {
                vm.setNotifyNearFull(it)
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            SettingSwitchRow("Tiết kiệm pin (Eco Mode)", "Giảm nhịp đồng bộ BLE xuống ~2,5 giây", state.ecoMode) {
                vm.setEcoMode(it)
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            // Price per kWh + Demo Profile
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Đơn giá điện: ${state.kwhPriceVnd} đ/kWh", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton("-500", selected = false) { vm.setKwhPrice(max(1000, state.kwhPriceVnd - 500)) }
                    PillButton("+500", selected = false) { vm.setKwhPrice(min(10000, state.kwhPriceVnd + 500)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("B1" to 1806, "B3" to 2167, "B4" to 2729, "B5" to 3050, "B6" to 3151).forEach { (lbl, pr) ->
                    PillButton(lbl, selected = state.kwhPriceVnd == pr, modifier = Modifier.weight(1f)) { vm.setKwhPrice(pr) }
                }
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))

            Text("Mẫu củ sạc (chế độ Xem thử)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("170W · AOC-C024 (3 cổng)", selected = state.demoProfile == ChargerProfile.C024, modifier = Modifier.weight(1f)) {
                    vm.switchDemoProfile(ChargerProfile.C024)
                }
                PillButton("240W · AOC-C025 (4 cổng)", selected = state.demoProfile == ChargerProfile.C025, modifier = Modifier.weight(1f)) {
                    vm.switchDemoProfile(ChargerProfile.C025)
                }
            }
        }

        // v7.1 Standby Screen Image (190x190 GIF89a) & Tag 0x1A Keep Charger Screen On
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ảnh chờ màn hình củ sạc (190×190)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    if (state.otaBusy) "${(state.otaProgress * 100).toInt()}%" else if (state.otaSizeBytes > 0) "Sẵn sàng" else "GIF89a",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (state.otaBusy) AohiColors.Warn else AohiColors.Gold
                )
            }
            Spacer(Modifier.height(6.dp))
            SettingSwitchRow("Giữ màn hình củ sạc luôn sáng", "Lệnh phần cứng trực tiếp (Tag 0x1A)", state.chargerScreenAwake) {
                vm.setChargerScreenAwake(it)
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 8.dp))
            Text(
                "Hỗ trợ GIF động 190×190 (hoặc file .bin gốc AOHi), 5 mẫu động 16 khung hình hoặc ảnh JPG/PNG — tự kiểm tra chuẩn GCT 256 màu 0xF7.",
                fontSize = 11.sp,
                color = AohiColors.Muted
            )
            Spacer(Modifier.height(8.dp))
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PillButton("Chọn Ảnh/GIF/.bin", selected = true, modifier = Modifier.weight(1.3f)) { onPickStandbyImage() }
                PillButton("Sáng ${if (state.otaBrightnessPct > 0) "+" else ""}${state.otaBrightnessPct}%", selected = state.otaBrightnessPct != 0, modifier = Modifier.weight(0.9f)) {
                    val next = when (state.otaBrightnessPct) { 0 -> 20; 20 -> -20; else -> 0 }
                    vm.setOtaStudioOptions(brightnessPct = next)
                }
                PillButton("${state.otaDelayCs * 10}ms/f", selected = false, modifier = Modifier.weight(0.75f)) {
                    val next = when (state.otaDelayCs) { 5 -> 7; 7 -> 10; else -> 5 }
                    vm.setOtaStudioOptions(delayCs = next)
                }
                PillButton("Gửi ${state.otaPaceMs}ms", selected = state.otaPaceMs >= 50L, modifier = Modifier.weight(0.8f)) {
                    vm.setOtaStudioOptions(paceMs = if (state.otaPaceMs < 40L) 55L else 22L)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PillButton("AOHI", selected = false, modifier = Modifier.weight(1f)) { vm.preparePresetStandby("aohi", signText) }
                PillButton("Cyber", selected = false, modifier = Modifier.weight(1f)) { vm.preparePresetStandby("cyber", signText) }
                PillButton("Pulse", selected = false, modifier = Modifier.weight(1f)) { vm.preparePresetStandby("pulse", signText) }
                PillButton("Matrix", selected = false, modifier = Modifier.weight(1f)) { vm.preparePresetStandby("matrix", signText) }
                PillButton("Chữ ký", selected = false, modifier = Modifier.weight(1f)) { vm.preparePresetStandby("minimal", signText) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = signText,
                onValueChange = { signText = it.take(16) },
                label = { Text("Chữ ký hiển thị trên củ sạc", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.otaProgress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = AohiColors.Gold,
                trackColor = AohiColors.Surface2
            )
            Spacer(Modifier.height(5.dp))
            Text(state.otaStatusText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton(
                    if (state.otaBusy) "Đang nạp…" else "Nạp lên củ sạc",
                    selected = state.otaSizeBytes > 0 && !state.otaBusy,
                    modifier = Modifier.weight(1.4f)
                ) { if (!state.otaBusy) vm.flashStandbyGif(state.otaPaceMs) }
                PillButton("Xuất .gif", selected = false, modifier = Modifier.weight(0.75f)) { vm.sharePreparedGif(ctx, "gif") }
                PillButton("Xuất .bin", selected = false, modifier = Modifier.weight(0.75f)) { vm.sharePreparedGif(ctx, "bin") }
                if (state.otaBusy) {
                    PillButton("Hủy", selected = false, accent = AohiColors.Bad) { vm.cancelStandbyFlash() }
                }
            }
        }

        // v7.2.0 Hardware Factory Reset (CMD 0x0A) with 2-step confirmation
        var showFactoryResetConfirm by remember { mutableStateOf(false) }
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Khôi phục gốc củ sạc (CMD 0x0A)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Đưa chế độ Custom Mode & cài đặt phần cứng trên củ sạc về mặc định (tự khóa khi bật Khóa an toàn).", fontSize = 10.5.sp, color = AohiColors.Muted)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AohiColors.Bad.copy(alpha = 0.16f))
                        .border(1.dp, AohiColors.Bad.copy(alpha = 0.45f), CircleShape)
                        .clickable {
                            if (state.safetyLocked) vm.showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để khôi phục gốc.")
                            else showFactoryResetConfirm = true
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text("Khôi phục", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFCA5A5))
                }
            }
        }
        if (showFactoryResetConfirm) {
            AlertDialog(
                onDismissRequest = { showFactoryResetConfirm = false },
                containerColor = AohiColors.Surface,
                title = { Text("Khôi phục gốc củ sạc (CMD 0x0A)?", color = Color.White, fontWeight = FontWeight.Bold) },
                text = { Text("Mọi cài đặt Custom Mode và tùy chỉnh phần cứng trên củ sạc AOHI sẽ trở về mặc định xuất xưởng.", color = AohiColors.Muted) },
                confirmButton = {
                    TextButton(onClick = {
                        showFactoryResetConfirm = false
                        vm.factoryResetCharger()
                    }) { Text("Xác nhận khôi phục", color = AohiColors.Bad, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { showFactoryResetConfirm = false }) {
                        Text("Hủy", color = AohiColors.Text)
                    }
                }
            )
        }

        // v7.0 IF-THEN Automation Rules
        AohiCard {
            Text("Quy tắc tự động (IF–THEN · ${state.autoRules.size} luật)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("≥58°C→Smart", selected = false, modifier = Modifier.weight(1f)) { vm.addAutoRule("temp_gte", 58, "smart") }
                PillButton("<3W→Tắt hết", selected = false, modifier = Modifier.weight(1f)) { vm.addAutoRule("tot_lt", 3, "alloff") }
                PillButton("C1≥90W→Turbo", selected = false, modifier = Modifier.weight(1f)) { vm.addAutoRule("c1_gte", 90, "turbo") }
            }
            if (state.autoRules.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                state.autoRules.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(r.summary, fontSize = 11.5.sp, color = AohiColors.Text, modifier = Modifier.weight(1f))
                        Text("Xóa", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AohiColors.Bad, modifier = Modifier.clickable { vm.deleteAutoRule(r.id) }.padding(4.dp))
                    }
                }
            }
        }

        // JSON Backup & Restore + Android Widget / Quick Settings Tile Guide
        AohiCard {
            Text("Sao lưu dữ liệu JSON & Tiện ích Android", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                "Sao lưu toàn bộ thống kê điện 30 ngày, lịch hẹn giờ, tên cổng và danh sách củ sạc sang file .json.",
                fontSize = 10.5.sp,
                color = AohiColors.Muted
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Xuất sao lưu JSON", selected = true, modifier = Modifier.weight(1f)) { onExportBackup() }
                PillButton("Khôi phục JSON", selected = false, modifier = Modifier.weight(1f)) { onImportBackup() }
            }
            HorizontalDivider(color = AohiColors.Line, modifier = Modifier.padding(vertical = 10.dp))
            Text(
                "💡 Tiện ích ngoài app: Nhấn giữ màn hình chính → Tiện ích (Widget) → thêm \"AOHI Monitor Live\"; hoặc kéo thanh thông báo trên cùng → Sửa ô nhanh → thêm ô \"AOHI Monitor\".",
                fontSize = 11.sp,
                color = AohiColors.Gold
            )
        }

        // Hardware Info (CMD 1-3)
        AohiCard {
            val info = state.deviceInfo
            val fwPorts = if (info.portFws.isEmpty()) "–" else state.profile.ports.joinToString(" · ") { info.portFws[it.fwTag(state.profile)] ?: "–" }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Thông tin phần cứng (CMD 1–3)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(if (info.isLoaded) "Đã đọc" else "Chờ nối", fontSize = 11.sp, color = AohiColors.Muted)
            }
            Spacer(Modifier.height(8.dp))
            InfoRow("Model / Chip", if (info.model.isEmpty()) "–" else "${info.model} · ${info.chip}")
            InfoRow("Firmware chính", info.firmware.ifEmpty { "–" })
            InfoRow("Nền tảng / Giao thức", if (info.platform.isEmpty()) "–" else "${info.platform} · HW ${info.hwRev} · v${info.protoVer}")
            InfoRow("MAC", info.mac.ifEmpty { "–" })
            InfoRow("Số sê-ri", info.serial.ifEmpty { "–" })
            InfoRow("MCU từng cổng", fwPorts)
        }

        // Tag 0x1A Probe & Custom CMD 5 Sender
        AohiCard {
            Text("Thử nghiệm Tag 0x1A & Gửi CMD 5", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                "Thử tag 0x1A hoặc gửi 1-byte TLV CMD 5 bất kỳ tới củ sạc và xem phản hồi ACK bên dưới.",
                fontSize = 11.sp,
                color = AohiColors.Muted
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Thử 0x1A = 1", selected = true, modifier = Modifier.weight(1f)) { vm.sendCustomTlv(0x1A, 1) }
                PillButton("Thử 0x1A = 0", selected = false, modifier = Modifier.weight(1f)) { vm.sendCustomTlv(0x1A, 0) }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customTag,
                    onValueChange = { customTag = it.take(4) },
                    label = { Text("Tag hex", fontSize = 10.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = customVal,
                    onValueChange = { customVal = it.take(4) },
                    label = { Text("Val hex", fontSize = 10.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                PillButton("Gửi CMD 5", selected = true) {
                    val t = customTag.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16)
                    val v = customVal.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16)
                    if (t == null || v == null || t !in 0..255 || v !in 0..255) {
                        vm.showToast("Nhập mã hex 00–FF (vd: Tag 1A, Val 01)")
                    } else vm.sendCustomTlv(t, v)
                }
            }
        }

        // BLE Diagnostics: Registers + 30 Frame Log
        AohiCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Chẩn đoán BLE · RX ${state.rxCount} / TX ${state.txCount}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Xóa log", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AohiColors.Gold, modifier = Modifier.clickable { vm.clearLogs() })
            }
            Spacer(Modifier.height(8.dp))
            val keys = state.registers.keys.sorted()
            if (keys.isNotEmpty()) {
                Text(
                    text = keys.joinToString("  ") { "0x%02X:%d".format(it, state.registers[it] ?: 0L) },
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted
                )
                Spacer(Modifier.height(8.dp))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(10.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (state.frameLogs.isEmpty()) {
                    Text("Chưa có khung nào.", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Dim)
                } else {
                    state.frameLogs.take(20).forEach { log ->
                        Text(
                            text = "${log.timeText} ${if (log.isTx) "TX" else "RX"} c${log.cmd}(${log.length}B) ${log.note.ifEmpty { log.preview }}",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (log.isTx) AohiColors.Warn else AohiColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(subtitle, fontSize = 10.5.sp, color = AohiColors.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AohiColors.Gold, checkedThumbColor = AohiColors.GoldInk)
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 11.5.sp, color = AohiColors.Muted)
        Text(value, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = Color.White)
    }
}

// ==================== DESK OLED MODE (3 WATCH FACES + AUTO STANDBY + BURN-IN PROTECTION) ====================
@Composable
fun DeskModeScreen(state: AohiUiState, vm: AohiBleViewModel) {
    val maxW = state.profile.maxWatts
    val pct = min(1.0, max(0.0, state.totalWatts / maxW)).toFloat()
    val isRed = state.deskTheme == DeskTheme.RED
    val accent = if (isRed) AohiColors.NightRed else AohiColors.Gold
    val mainText = if (isRed) AohiColors.NightRed else Color.White
    val subText = if (isRed) AohiColors.NightRedDim else AohiColors.Muted
    val clockFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val bigClockFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
    val dateFmt = remember { SimpleDateFormat("EEEE, dd/MM/yyyy", Locale("vi", "VN")) }

    var forceStandbyClock by remember { mutableStateOf(false) }
    val isCharging = state.totalWatts >= 0.5
    // Auto wake from Standby Clock as soon as a device starts charging
    LaunchedEffect(isCharging) {
        if (isCharging) forceStandbyClock = false
    }
    val showStandbyClock = forceStandbyClock || (!isCharging && state.hasAnyTelemetry)

    // Subtle OLED burn-in pixel shift every 60s (±6dp X, ±8dp Y)
    val shiftIdx = ((state.nowMs / 60_000L) % 8L).toInt()
    val shiftOffsets = remember {
        listOf(0 to 0, 5 to -4, 6 to 3, 2 to 7, -4 to 6, -6 to 1, -5 to -5, 1 to -7)
    }
    val (shiftX, shiftY) = shiftOffsets[shiftIdx]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .offset(x = shiftX.dp, y = shiftY.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = clockFmt.format(Date(state.nowMs)),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = subText
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                state.temperatureC?.let { t ->
                    Text(
                        text = "$t °C",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (isRed) accent else if (t >= state.hotThresholdC) AohiColors.Bad else AohiColors.Text,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF121215))
                            .border(1.dp, if (isRed) Color(0xFF450A0A) else AohiColors.Line, CircleShape)
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (showStandbyClock) accent.copy(alpha = 0.16f) else Color(0xFF141418))
                        .border(1.dp, if (showStandbyClock) accent.copy(alpha = 0.55f) else AohiColors.Line, CircleShape)
                        .clickable { forceStandbyClock = !forceStandbyClock }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(if (showStandbyClock) "Công suất" else "Màn chờ", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (showStandbyClock) accent else subText)
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF18181C))
                        .border(1.dp, if (isRed) Color(0xFF551111) else AohiColors.LineHi, CircleShape)
                        .clickable { vm.setShowDeskMode(false) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("✕ Thoát", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = mainText)
                }
            }
        }

        // 3 Watch Face Switcher
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeskTheme.entries.forEach { t ->
                val on = state.deskTheme == t
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (on) accent.copy(alpha = 0.18f) else Color(0xFF101014))
                        .border(1.dp, if (on) accent.copy(alpha = 0.6f) else (if (isRed) Color(0xFF3A0A0A) else AohiColors.Line), CircleShape)
                        .clickable { vm.setDeskTheme(t) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(t.title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (on) accent else subText)
                }
            }
        }

        // Center Display: Auto StandBy Idle Clock OR Speed Gauge OR Giant Digital Wattage
        if (showStandbyClock) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = bigClockFmt.format(Date(state.nowMs)),
                    fontSize = 86.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = mainText.copy(alpha = 0.88f)
                )
                Text(
                    text = dateFmt.format(Date(state.nowMs)).replaceFirstChar { it.uppercase() },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent.copy(alpha = 0.85f)
                )
                Text(
                    text = "Chống burn-in OLED · Cắm thiết bị để tự bừng sáng",
                    fontSize = 11.sp,
                    color = subText,
                    textAlign = TextAlign.Center
                )
            }
        } else if (state.deskTheme == DeskTheme.GAUGE) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                        drawArc(
                            color = Color(0xFF1C1C22),
                            startAngle = 135f,
                            sweepAngle = 270f,
                            useCenter = false,
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(listOf(AohiColors.Gold.copy(alpha = 0.7f), AohiColors.Gold)),
                            startAngle = 135f,
                            sweepAngle = 270f * pct,
                            useCenter = false,
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text((state.currentMode?.title ?: "POWER").uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("%.1f".format(state.totalWatts), fontSize = 48.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = Color.White)
                            Text("W", fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
                        }
                        Text("${(pct * 100).roundToInt()}% / ${maxW.toInt()}W", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                    }
                }
                Text("%.2f Wh · %s".format(state.totalWh, state.formattedCost(state.totalWh)), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    (state.currentMode?.title ?: state.profile.title).uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = accent
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%.1f".format(state.totalWatts), fontSize = 72.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = mainText)
                    Text(" W", fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = accent)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(if (isRed) Color(0xFF200505) else Color(0xFF1A1A20))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(max(0.03f, pct))
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
                Text(
                    "${(pct * 100).roundToInt()}% / ${maxW.toInt()}W · %.2f Wh · %s".format(state.totalWh, state.formattedCost(state.totalWh)),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = subText
                )
            }
        }

        // Live Port Columns
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.profile.ports.forEach { p ->
                val r = state.ports[p] ?: PortReading(p)
                val live = r.status == PortStatus.CHARGING
                val on = state.portEnabled[p] ?: true
                val tint = if (isRed) accent else p.color
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isRed) Color(0xFF0C0202) else Color(0xFF0E0E12))
                        .border(1.dp, if (live) tint.copy(alpha = 0.5f) else (if (isRed) Color(0xFF2D0707) else Color(0xFF222228)), RoundedCornerShape(16.dp))
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(p.code, fontSize = 11.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = if (live) tint else subText)
                    Text(
                        if (!on && !live) "OFF" else "%.1fW".format(r.powerW),
                        fontSize = if (state.profile.ports.size == 4) 16.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (!on && !live) AohiColors.Bad else if (live) mainText else subText.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                    Text("%.1fV·%.1fA".format(r.voltageV, r.currentA), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, color = subText, maxLines = 1)
                }
            }
        }
    }
}

// ==================== BLE SCANNER DIALOG ====================
@Composable
fun BleScannerDialog(state: AohiUiState, vm: AohiBleViewModel) {
    Dialog(onDismissRequest = { vm.dismissScanner() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(AohiColors.Surface)
                .border(1.dp, AohiColors.LineHi, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Chọn củ sạc AOHI", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Đóng", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AohiColors.Gold, modifier = Modifier.clickable { vm.dismissScanner() })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AohiColors.Gold)
                Text("Đang tìm củ sạc AOHI (AOC-*) gần đây…", fontSize = 12.sp, color = AohiColors.Muted)
            }
            if (state.discovered.isEmpty()) {
                Text(
                    "Đảm bảo củ sạc đang cắm điện và app AOHI chính hãng đã tắt hẳn.",
                    fontSize = 12.sp,
                    color = AohiColors.Dim,
                    modifier = Modifier.padding(vertical = 14.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.discovered.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AohiColors.Surface2)
                                .border(1.dp, AohiColors.Line, RoundedCornerShape(14.dp))
                                .clickable { vm.connect(item) }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text(item.address, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                            }
                            Text("${item.rssi} dBm", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Gold)
                        }
                    }
                }
            }
        }
    }
}
