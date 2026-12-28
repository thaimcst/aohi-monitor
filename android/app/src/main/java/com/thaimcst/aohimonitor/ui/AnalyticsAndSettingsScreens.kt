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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    onShareCsv: () -> Unit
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
                Text("Biểu đồ công suất đa cổng", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(60 to "60s", 300 to "5p", 900 to "15p", 0 to "Tất cả").forEach { (sec, lbl) ->
                        PillButton(lbl, selected = windowSec == sec) { windowSec = sec }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            MultiPortPowerChartCanvas(
                samples = filteredHistory,
                profile = state.profile,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendDot("Tổng", Color.White)
                state.profile.ports.forEach { p -> LegendDot(p.code, p.color) }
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

// ==================== TAB 4: SETTINGS & DIAGNOSTICS ====================
@Composable
fun SettingsScreen(state: AohiUiState, vm: AohiBleViewModel) {
    var customTag by remember { mutableStateOf("1A") }
    var customVal by remember { mutableStateOf("01") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Smart Protection Settings
        AohiCard {
            Text("Bảo vệ thông minh & Tùy chọn", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))

            SettingSwitchRow("Bảo vệ quá nhiệt chủ động", "Vượt ngưỡng tự hạ Turbo → Smart Mode", state.thermalAutoProtect) {
                vm.setThermalAutoProtect(it)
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

// ==================== DESK OLED MODE (3 WATCH FACES) ====================
@Composable
fun DeskModeScreen(state: AohiUiState, vm: AohiBleViewModel) {
    val maxW = state.profile.maxWatts
    val pct = min(1.0, max(0.0, state.totalWatts / maxW)).toFloat()
    val isRed = state.deskTheme == DeskTheme.RED
    val accent = if (isRed) AohiColors.NightRed else AohiColors.Gold
    val mainText = if (isRed) AohiColors.NightRed else Color.White
    val subText = if (isRed) AohiColors.NightRedDim else AohiColors.Muted
    val clockFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                state.temperatureC?.let { t ->
                    Text(
                        text = "$t °C",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (isRed) accent else if (t >= state.hotThresholdC) AohiColors.Bad else AohiColors.Text,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF121215))
                            .border(1.dp, if (isRed) Color(0xFF450A0A) else AohiColors.Line, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF18181C))
                        .border(1.dp, if (isRed) Color(0xFF551111) else AohiColors.LineHi, CircleShape)
                        .clickable { vm.setShowDeskMode(false) }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text("✕ Thoát", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = mainText)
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

        // Center Display
        if (state.deskTheme == DeskTheme.GAUGE) {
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
