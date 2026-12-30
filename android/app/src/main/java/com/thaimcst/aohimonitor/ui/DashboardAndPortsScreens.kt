package com.thaimcst.aohimonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaimcst.aohimonitor.ble.AohiBleViewModel
import com.thaimcst.aohimonitor.ble.AohiUiState
import com.thaimcst.aohimonitor.ble.ConnState
import com.thaimcst.aohimonitor.protocol.*

// ==================== SIMPLE UI MODE (GIAO DIỆN ĐƠN GIẢN v7.3.0) ====================
@Composable
fun SimpleDashboardScreen(
    state: AohiUiState,
    vm: AohiBleViewModel,
    onRequestScan: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isLive = state.connState == ConnState.CONNECTED || state.connState == ConnState.CONNECTING
    val pct = (state.totalWatts / state.profile.maxWatts.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Compact Connection Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AohiColors.Surface)
                .border(1.dp, AohiColors.Line, RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.statusMessage,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AohiColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.deviceInfo.model.isEmpty()) state.profile.title else "${state.deviceInfo.model} · FW ${state.deviceInfo.firmware}",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isLive) AohiColors.Bad.copy(alpha = 0.16f) else AohiColors.Gold)
                    .border(1.dp, if (isLive) AohiColors.Bad.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                    .clickable { if (isLive) vm.disconnect() else onRequestScan() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (isLive) "Ngắt" else "Kết nối",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isLive) Color(0xFFFCA5A5) else AohiColors.GoldInk
                )
            }
        }

        if (state.isOverheated) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF450A0A))
                    .border(1.dp, AohiColors.Bad.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = AohiColors.Bad, modifier = Modifier.size(18.dp))
                Text(
                    text = "Cảnh báo quá nhiệt: ${state.temperatureC ?: 0} °C!",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFFECACA)
                )
            }
        }

        // Clean Big Watt Hero Card
        AohiCard {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TỔNG CÔNG SUẤT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AohiColors.Muted, letterSpacing = 1.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (state.hasAnyTelemetry) "%.1f".format(state.totalWatts) else "0.0",
                        fontSize = 54.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White
                    )
                    Text(
                        text = " W",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = AohiColors.Gold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { pct },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = AohiColors.Gold,
                    trackColor = AohiColors.Surface2
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${(pct * 100).toInt()}% / ${state.profile.maxWatts.toInt()}W",
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted
                )
                val batPct = state.builtInBatteryPct
                if (batPct != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Pin tích hợp: $batPct%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = AohiColors.Ok
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SimpleKpiBox("Nhiệt độ", state.temperatureC?.let { "${it}°C" } ?: "--°C", Modifier.weight(1f))
                    SimpleKpiBox("Điện năng", "%.2f Wh".format(state.totalWh), Modifier.weight(1f))
                    SimpleKpiBox("Tiền điện", state.formattedCost(state.totalWh), Modifier.weight(1f))
                }
            }
        }

        // 3 Clean Mode Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChargerMode.entries.forEach { m ->
                val isSelected = state.currentMode == m && state.pendingMode == null
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isSelected) Brush.verticalGradient(listOf(AohiColors.Gold.copy(alpha = 0.18f), AohiColors.Surface))
                            else Brush.verticalGradient(listOf(AohiColors.Surface, AohiColors.Surface))
                        )
                        .border(1.dp, if (isSelected) AohiColors.Gold.copy(alpha = 0.65f) else AohiColors.Line, RoundedCornerShape(16.dp))
                        .clickable { vm.switchMode(m) }
                        .padding(vertical = 12.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(m.title.replace(" Mode", ""), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = if (isSelected) Color.White else AohiColors.Muted)
                    Text(m.subtitle, fontSize = 10.sp, color = if (isSelected) AohiColors.Gold else AohiColors.Dim, maxLines = 1)
                }
            }
        }

        // Ports Section Header + All On/Off
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("CÁC CỔNG SẠC", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AohiColors.Muted, letterSpacing = 0.8.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("Bật hết", selected = false) { vm.setAllPortsPower(true) }
                PillButton("Tắt hết", selected = false, accent = AohiColors.Bad) { vm.setAllPortsPower(false) }
            }
        }

        // Direct 1-Tap Port Cards with Hardware ON/OFF Switch
        state.profile.ports.forEach { p ->
            val r = state.ports[p] ?: PortReading(p)
            val live = r.status == PortStatus.CHARGING
            val portOn = state.portEnabled[p] ?: true
            val customName = state.portLabels[p].orEmpty()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AohiColors.Surface)
                    .border(1.dp, if (live) p.color.copy(alpha = 0.5f) else AohiColors.Line, RoundedCornerShape(18.dp))
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (live) p.color.copy(alpha = 0.16f) else AohiColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    Text(p.code, fontSize = 13.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = if (live) p.color else AohiColors.Muted)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (customName.isNotEmpty()) "${p.label} · $customName" else p.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.hasAnyTelemetry) "%.1fV · %.2fA".format(r.voltageV, r.currentA) else "0.0V · 0.00A",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = AohiColors.Muted
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (!portOn && !live) "OFF" else "%.1fW".format(r.powerW),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = if (!portOn && !live) AohiColors.Bad else Color.White
                    )
                    Text(
                        text = if (!portOn && !live) "Đã tắt" else if (state.hasAnyTelemetry) r.protocolBadge else "Trống",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = if (live) p.color else AohiColors.Dim
                    )
                }
                Switch(
                    checked = portOn,
                    onCheckedChange = { vm.setPortPower(p, it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = p.color, checkedThumbColor = AohiColors.GoldInk)
                )
            }
        }

        // Bottom Quick Switch Row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Đồng hồ OLED", selected = false, modifier = Modifier.weight(1f)) { vm.setShowDeskMode(true) }
            PillButton("Ảnh chờ GIF", selected = false, modifier = Modifier.weight(1f)) { onOpenSettings() }
            PillButton("Chế độ Pro", selected = true, modifier = Modifier.weight(1f)) { vm.setSimpleUiMode(false) }
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SimpleKpiBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .border(1.dp, AohiColors.Line, RoundedCornerShape(13.dp))
            .padding(vertical = 9.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 10.sp, color = AohiColors.Muted)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White, maxLines = 1)
    }
}

// ==================== TAB 1: DASHBOARD (TỔNG QUAN) ====================
@Composable
fun DashboardScreen(
    state: AohiUiState,
    vm: AohiBleViewModel,
    onRequestScan: () -> Unit,
    onJumpToPortControl: (PortId) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Connection Strip
        val isLive = state.connState == ConnState.CONNECTED || state.connState == ConnState.CONNECTING
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AohiColors.Surface)
                .border(1.dp, AohiColors.Line, RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.statusMessage,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AohiColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.deviceInfo.model.isEmpty()) "Hỗ trợ 170W (AOC-C024) & 240W (AOC-C025)"
                    else "${state.deviceInfo.model} · FW ${state.deviceInfo.firmware} · ${state.deviceInfo.mac}",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isLive) AohiColors.Bad.copy(alpha = 0.16f) else AohiColors.Gold)
                    .border(1.dp, if (isLive) AohiColors.Bad.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                    .clickable { if (isLive) vm.disconnect() else onRequestScan() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (isLive) "Ngắt" else "Kết nối",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isLive) Color(0xFFFCA5A5) else AohiColors.GoldInk
                )
            }
        }

        // Overheat Banner
        if (state.isOverheated) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF450A0A))
                    .border(1.dp, AohiColors.Bad.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = AohiColors.Bad, modifier = Modifier.size(18.dp))
                Text(
                    text = "Cảnh báo: Củ sạc đạt ${state.temperatureC ?: 0} °C (ngưỡng ${state.hotThresholdC} °C)!",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFFECACA)
                )
            }
        }

        // Power Cap Exceeded Banner
        if (state.powerCapExceeded && state.powerCapWatts > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF422006))
                    .border(1.dp, AohiColors.Gold.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = AohiColors.Gold, modifier = Modifier.size(18.dp))
                Text(
                    text = "Vượt Power Cap ${state.powerCapWatts}W: Đang kéo %.1fW!".format(state.totalWatts),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFFEF08A)
                )
            }
        }

        // Animated OLED Charger Hero
        HeroChargerStage(state)

        // Built-in Battery Card (only for 2-in-1 / powerbank models reporting Tag 0x13 & 0x14)
        val batPct = state.builtInBatteryPct
        if (batPct != null) {
            AohiCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Pin tích hợp (2-in-1)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Dung lượng: ${state.builtInBatteryCurrent} / ${state.builtInBatteryTotal}",
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = AohiColors.Muted
                        )
                    }
                    Text(
                        "$batPct%",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = if (batPct <= 20) AohiColors.Bad else AohiColors.Ok
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (batPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    color = if (batPct <= 20) AohiColors.Bad else AohiColors.Ok,
                    trackColor = AohiColors.Surface2
                )
                val pbMode = state.builtInBatteryMode
                if (pbMode != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Pin dự phòng (0)", selected = pbMode == 0, modifier = Modifier.weight(1f)) {
                            vm.setPowerBankMode(0)
                        }
                        PillButton("Củ sạc (1)", selected = pbMode == 1, modifier = Modifier.weight(1f)) {
                            vm.setPowerBankMode(1)
                        }
                    }
                }
            }
        }

        // 3 Mode Tiles
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ChargerMode.entries.forEach { m ->
                val isSelected = state.currentMode == m && state.pendingMode == null
                val isPending = state.pendingMode == m
                val icon = when (m) {
                    ChargerMode.TURBO -> Icons.Default.Bolt
                    ChargerMode.SMART -> Icons.Default.Memory
                    ChargerMode.CUSTOM -> Icons.Default.Tune
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (isSelected) Brush.verticalGradient(listOf(AohiColors.Gold.copy(alpha = 0.16f), AohiColors.Surface))
                            else Brush.verticalGradient(listOf(AohiColors.Surface, AohiColors.Surface))
                        )
                        .border(
                            1.dp,
                            if (isSelected || isPending) AohiColors.Gold.copy(alpha = 0.6f) else AohiColors.Line,
                            RoundedCornerShape(18.dp)
                        )
                        .clickable { vm.switchMode(m) }
                        .padding(vertical = 12.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = m.title,
                        tint = if (isSelected || isPending) AohiColors.Gold else AohiColors.Muted,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = m.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) Color.White else AohiColors.Muted,
                        maxLines = 1
                    )
                    Text(
                        text = m.subtitle,
                        fontSize = 10.sp,
                        color = if (isSelected) AohiColors.Gold else AohiColors.Dim,
                        maxLines = 1
                    )
                }
            }
        }

        // 1-Tap Charging Presets
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChargingPreset.entries.forEach { preset ->
                val icon = when (preset) {
                    ChargingPreset.DAY -> Icons.Default.WbSunny
                    ChargingPreset.NIGHT -> Icons.Default.NightsStay
                    ChargingPreset.LAPTOP -> Icons.Default.Laptop
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AohiColors.Surface)
                        .border(1.dp, AohiColors.Line, RoundedCornerShape(14.dp))
                        .clickable { vm.applyPreset(preset) }
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(icon, contentDescription = null, tint = AohiColors.Gold, modifier = Modifier.size(13.dp))
                        Text(preset.title, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    }
                    Text(preset.subtitle, fontSize = 9.5.sp, color = AohiColors.Muted, maxLines = 1)
                }
            }
        }

        // Live 3/4-Port Strip (tap port to inspect & control on Tab 2)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            state.profile.ports.forEach { p ->
                val r = state.ports[p] ?: PortReading(p)
                val live = r.status == PortStatus.CHARGING
                val attached = r.status == PortStatus.ATTACHED
                val portOn = state.portEnabled[p] ?: true
                val remSec = state.remainingTimerSec(p)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AohiColors.Surface)
                        .border(1.dp, if (live) p.color.copy(alpha = 0.45f) else AohiColors.Line, RoundedCornerShape(16.dp))
                        .clickable { onJumpToPortControl(p) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${p.code} ⚡",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (live) p.color else if (attached) AohiColors.Text else AohiColors.Muted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (live) p.color.copy(alpha = 0.16f) else AohiColors.Surface2)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    Text(
                        text = if (!state.hasAnyTelemetry) "--W" else if (!portOn && !live) "OFF" else "%.1fW".format(r.powerW),
                        fontSize = if (state.profile.ports.size == 4) 16.sp else 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (!portOn && !live) AohiColors.Bad else Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = if (state.hasAnyTelemetry) "%.1fV/%.1fA".format(r.voltageV, r.currentA) else "-V/-A",
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = AohiColors.Muted,
                        maxLines = 1
                    )
                    Text(
                        text = if (!portOn && !live) "Đã tắt" else if (state.hasAnyTelemetry) r.protocolBadge else "Trống",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = if (live) p.color else AohiColors.Dim,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (live) p.color.copy(alpha = 0.14f) else AohiColors.Surface2)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                    if (remSec > 0) {
                        Text(
                            text = "⏱ ${AohiProtocol.formatDuration(remSec.toDouble())}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = AohiColors.Gold
                        )
                    }
                }
            }
        }

        // Dual Metric Cards (Total Power + Temperature)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AohiCard(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Power", fontSize = 11.sp, color = AohiColors.Muted)
                    Text(
                        "Đỉnh %.0fW".format(state.peakWatts),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = AohiColors.Muted
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (state.hasAnyTelemetry) "%.1f".format(state.totalWatts) else "--",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White
                    )
                    Text(" W", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                }
                Text(
                    "%.2fA · %s".format(state.totalAmps, state.formattedCost(state.totalWh)),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                RuledSparklineCanvas(
                    values = state.totalSparkline,
                    color = AohiColors.Gold,
                    minScale = 30.0,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                )
            }

            val temp = state.temperatureC
            val isHot = (temp ?: 0) >= state.hotThresholdC
            val isWarm = !isHot && (temp ?: 0) >= state.hotThresholdC - 10
            val tempColor = when {
                temp == null -> AohiColors.Muted
                isHot -> AohiColors.Bad
                isWarm -> AohiColors.Warn
                else -> AohiColors.Ok
            }
            val tempLbl = when {
                temp == null -> "–"
                isHot -> "Nóng"
                isWarm -> "Ấm"
                else -> "Mát"
            }

            AohiCard(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Temperature", fontSize = 11.sp, color = AohiColors.Muted)
                    Text(tempLbl, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = tempColor)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        temp?.toString() ?: "--",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White
                    )
                    Text(" °C", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                }
                Text(
                    "Bảo vệ: ${state.hotThresholdC}°C",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Muted
                )
                Spacer(Modifier.height(6.dp))
                RuledSparklineCanvas(
                    values = state.tempSparkline,
                    color = AohiColors.Cyan,
                    minScale = 45.0,
                    autoFloor = true,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                )
            }
        }

        // Keep Screen On Card
        AohiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keep Screen On", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text("Giữ màn hình điện thoại sáng khi đang nối sạc", fontSize = 11.sp, color = AohiColors.Muted)
                }
                Switch(
                    checked = state.keepScreenAwake,
                    onCheckedChange = { vm.setKeepAwake(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = AohiColors.Gold, checkedThumbColor = AohiColors.GoldInk)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

// ==================== TAB 2: PORT CONTROL (ĐIỀU KHIỂN CỔNG) ====================
@Composable
fun PortControlScreen(state: AohiUiState, vm: AohiBleViewModel) {
    val ports = state.profile.ports
    val p = if (ports.contains(state.selectedPort)) state.selectedPort else PortId.C1
    val r = state.ports[p] ?: PortReading(p)
    val portOn = state.portEnabled[p] ?: true
    val tagHex = "0x%02X".format(p.stTag(state.profile))
    val fw = state.deviceInfo.portFws[p.fwTag(state.profile)].orEmpty()
    val remSec = state.remainingTimerSec(p)
    val activeMins = if (remSec > 0) (state.portTimerMins[p] ?: 0) else 0
    val batPct = state.estimatedBatteryPct(p)
    val tgtPct = state.portTargetPct[p] ?: 0
    val devHint = if (portOn) AohiProtocol.detectDeviceType(r.voltageV, r.currentA, r.powerW, r.protocolBadge) else ""
    val (cableLbl, isEmarker) = state.cableRating(p)
    val (rippleLbl, isStable) = state.rippleInfo(p)

    var nameText by remember(p) { mutableStateOf(state.portLabels[p].orEmpty()) }
    LaunchedEffect(state.portLabels[p]) {
        val cur = state.portLabels[p].orEmpty()
        if (cur != nameText) nameText = cur
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Master Kill Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Port Control · ${if (fw.isEmpty()) "FW –" else "MCU $fw"}",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = AohiColors.Muted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("Bật hết", selected = false, onClick = { vm.setAllPortsPower(true) })
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AohiColors.Bad.copy(alpha = 0.14f))
                        .border(1.dp, AohiColors.Bad.copy(alpha = 0.4f), CircleShape)
                        .clickable { vm.setAllPortsPower(false) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Tắt hết", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFCA5A5))
                }
            }
        }

        // Port Tabs
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ports.forEach { tab ->
                val sel = tab == p
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (sel) AohiColors.Surface2 else AohiColors.Surface)
                        .border(1.dp, if (sel) tab.color.copy(alpha = 0.65f) else AohiColors.Line, RoundedCornerShape(14.dp))
                        .clickable { vm.selectPort(tab) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(tab.code, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else AohiColors.Muted)
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (sel) tab.color else Color.Transparent)
                    )
                }
            }
        }

        // Main Port Detail Card
        AohiCard(bg = AohiColors.Surface2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                !portOn -> AohiColors.Bad
                                r.status == PortStatus.CHARGING -> AohiColors.Ok
                                r.status == PortStatus.ATTACHED -> AohiColors.Warn
                                else -> AohiColors.Dim
                            }
                        )
                )
                Text(
                    text = if (!portOn) "${p.label} · Đã tắt nguồn"
                    else if (r.status == PortStatus.CHARGING) "${p.label} · %.1f W".format(r.powerW)
                    else "${p.label} · ${r.status.label}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AohiColors.Text,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                if (devHint.isNotEmpty()) {
                    Text(
                        text = devHint,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = AohiColors.Gold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AohiColors.Gold.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = if (!portOn) "OFF" else r.protocolBadge,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (!portOn) AohiColors.Bad else p.color,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background((if (!portOn) AohiColors.Bad else p.color).copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            // Controls Box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.36f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(14.dp))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Hardware Power ON/OFF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Port Settings · ${p.label}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(
                            text = when {
                                state.pendingPortSwitch == p -> "Đang gửi lệnh CMD 5 ($tagHex)…"
                                state.registers[p.stTag(state.profile)] == 1L -> "Đang bật nguồn ($tagHex=1)"
                                portOn -> "Sẵn sàng ($tagHex · trống đọc 0)"
                                else -> "Đã ngắt nguồn ($tagHex=0)"
                            },
                            fontSize = 10.5.sp,
                            color = AohiColors.Muted
                        )
                    }
                    Switch(
                        checked = portOn,
                        onCheckedChange = { vm.setPortPower(p, it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = p.color, checkedThumbColor = AohiColors.GoldInk)
                    )
                }

                HorizontalDivider(color = AohiColors.Line)

                // Hardware Per-Port Wattage Cap (Real Custom Mode: Tag 0x06 / 0x0B / 0x10 / 0x18)
                val maxPortW = p.maxWatts(state.profile)
                val capTagHex = "0x%02X".format(p.capTag(state.profile))
                val hwCapW = state.portCapWatts[p]
                var capDraft by remember(p, hwCapW) { mutableFloatStateOf((hwCapW?.toFloat() ?: maxPortW.toFloat()).coerceIn(5f, maxPortW.toFloat())) }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Giới hạn công suất phần cứng (Custom)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Ghi trực tiếp $capTagHex (tự chuyển Custom Mode)", fontSize = 10.sp, color = AohiColors.Muted)
                        }
                        Text(
                            "${capDraft.toInt()}W / ${maxPortW}W",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = AohiColors.Gold
                        )
                    }
                    Slider(
                        value = capDraft,
                        onValueChange = { capDraft = (it / 5f).toInt() * 5f },
                        valueRange = 5f..maxPortW.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = AohiColors.Gold, activeTrackColor = AohiColors.Gold, inactiveTrackColor = AohiColors.Surface2)
                    )
                    val quickCaps = listOf(20, 45, 65, 100, maxPortW).filter { it <= maxPortW }.distinct()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        quickCaps.forEach { w ->
                            val lbl = if (w == maxPortW) "Max" else "${w}W"
                            PillButton(lbl, selected = capDraft.toInt() == w, modifier = Modifier.weight(1f)) {
                                capDraft = w.toFloat()
                                vm.setPortWattCap(p, w.toDouble())
                            }
                        }
                        PillButton("Áp dụng", selected = true, modifier = Modifier.weight(1.2f)) {
                            vm.setPortWattCap(p, capDraft.toDouble())
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Hồ sơ chia công suất 1 chạm (gộp mọi cổng)", fontSize = 10.5.sp, color = AohiColors.Muted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PillButton("Làm việc", selected = false, modifier = Modifier.weight(1f)) {
                            vm.applyCustomWattPreset(mapOf(PortId.C1 to 100.0, PortId.C2 to 45.0, PortId.C3 to 45.0, PortId.A to 18.0), "Làm việc")
                        }
                        PillButton("Tối đa C1", selected = false, modifier = Modifier.weight(1f)) {
                            vm.applyCustomWattPreset(mapOf(PortId.C1 to 140.0, PortId.C2 to 20.0, PortId.C3 to 20.0, PortId.A to 10.0), "Tối đa C1")
                        }
                        PillButton("Mát đêm", selected = false, modifier = Modifier.weight(1f)) {
                            vm.applyCustomWattPreset(mapOf(PortId.C1 to 30.0, PortId.C2 to 20.0, PortId.C3 to 20.0, PortId.A to 10.0), "Mát qua đêm")
                        }
                        if (state.hasSavedCustomPreset) {
                            PillButton("Của tôi", selected = true, modifier = Modifier.weight(0.9f)) {
                                vm.applySavedCustomWattPreset()
                            }
                        }
                        PillButton("+Lưu", selected = false, modifier = Modifier.weight(0.75f)) {
                            vm.saveCurrentCustomWattPreset()
                        }
                    }
                }

                HorizontalDivider(color = AohiColors.Line)

                // Auto Cut-off (< 2W)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tự ngắt khi sạc đầy (Auto Cut-off)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("Tự gửi CMD 5 ngắt cổng khi < 2W liên tục ${state.cutoffDelayMinutes} phút", fontSize = 10.5.sp, color = AohiColors.Muted)
                    }
                    Switch(
                        checked = state.portAutoCutoff[p] == true,
                        onCheckedChange = { vm.setPortAutoCutoff(p, it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = AohiColors.Gold, checkedThumbColor = AohiColors.GoldInk)
                    )
                }

                HorizontalDivider(color = AohiColors.Line)

                // Countdown Timer
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Hẹn giờ tự tắt cổng", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(
                            if (remSec > 0) "Còn ${AohiProtocol.formatDuration(remSec.toDouble())}" else "Không hẹn",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = AohiColors.Gold
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0, 15, 30, 60, 120, 180).forEach { m ->
                            val lbl = if (m == 0) "Tắt" else if (m >= 60) "${m / 60}h" else "${m}p"
                            PillButton(lbl, selected = activeMins == m, modifier = Modifier.weight(1f)) {
                                vm.setPortTimer(p, m)
                            }
                        }
                    }
                }

                HorizontalDivider(color = AohiColors.Line)

                // Target % Auto Cut-off
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tự ngắt khi nạp đủ % pin", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(
                            if (tgtPct > 0) "Hiện +$batPct% / +$tgtPct%" else "Không đặt",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = AohiColors.Ok
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0, 20, 40, 60, 80).forEach { pct ->
                            PillButton(
                                text = if (pct == 0) "Tắt" else "+$pct%",
                                selected = tgtPct == pct,
                                accent = AohiColors.Ok,
                                modifier = Modifier.weight(1f)
                            ) { vm.setPortTargetPercent(p, pct) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 4 Mini Stats
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PortMiniStat("Năng lượng", "%.2f Wh".format(r.energyWh), Modifier.weight(1f))
                PortMiniStat("Dung lượng", "${r.chargeMah.toInt()} mAh", Modifier.weight(1f))
                PortMiniStat("Đỉnh cổng", "%.1f W".format(r.peakW), Modifier.weight(1f))
                PortMiniStat("Thời gian", AohiProtocol.formatDuration(r.activeSec), Modifier.weight(1f))
            }

            Spacer(Modifier.height(10.dp))

            // Battery % + ETA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Pin máy: ${(state.portBatteryWh[p] ?: 72.0).toInt()} Wh",
                    fontSize = 11.5.sp,
                    color = AohiColors.Muted,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "+$batPct% · ${state.estimatedEtaText(p)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = AohiColors.Ok
                )
            }

            Spacer(Modifier.height(8.dp))

            // Cable Quality & Voltage Ripple Box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.36f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Cáp: $cableLbl",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (isEmarker) AohiColors.Gold else AohiColors.Text
                )
                Text(
                    rippleLbl,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = if (isStable) AohiColors.Ok else AohiColors.Warn
                )
            }
            // v7.0 Charging stage + Cable resistance + Slow-Charge Doctor
            val stageInfo = state.chargingStage(p)
            val doctorMsg = state.slowChargeAdvice(p)
            val resSummary = state.cableResistanceSummary(p)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(resSummary, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted, modifier = Modifier.weight(1f))
                if (stageInfo != null) {
                    val sc = when (stageInfo.second) { 2 -> AohiColors.Ok; 1 -> AohiColors.Warn; else -> AohiColors.Gold }
                    Text(
                        stageInfo.first,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = sc,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(sc.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (doctorMsg != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    doctorMsg,
                    fontSize = 11.sp,
                    color = Color(0xFFFDE68A),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AohiColors.Warn.copy(alpha = 0.12f))
                        .border(1.dp, AohiColors.Warn.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(9.dp)
                )
            }

            Spacer(Modifier.height(8.dp))

            // Port Sparkline
            RuledSparklineCanvas(
                values = r.sparkline,
                color = p.color,
                minScale = 10.0,
                showGrid = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.36f))
                    .border(1.dp, AohiColors.Line, RoundedCornerShape(10.dp))
            )

            Spacer(Modifier.height(10.dp))

            // 1-Tap Quick Device Picker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickDevicePreset.ALL.forEach { preset ->
                    val on = nameText == preset.name
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (on) AohiColors.Gold.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.36f))
                            .border(1.dp, if (on) AohiColors.Gold.copy(alpha = 0.6f) else AohiColors.Line, CircleShape)
                            .clickable {
                                vm.applyQuickDevice(preset, p)
                                nameText = preset.name
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "${preset.shortTitle} · ${preset.wh.toInt()}Wh",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (on) AohiColors.Gold else AohiColors.Muted
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Custom Port Name Input
            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it.take(28)
                    vm.setPortLabel(p, nameText)
                },
                placeholder = { Text("Đặt tên thiết bị ở cổng này (vd: MacBook Pro)…", fontSize = 12.sp, color = AohiColors.Dim) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AohiColors.Gold,
                    unfocusedBorderColor = AohiColors.Line,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = AohiColors.Text
                ),
                shape = RoundedCornerShape(12.dp)
            )
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun PortMiniStat(title: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.34f))
            .border(1.dp, AohiColors.Line, RoundedCornerShape(10.dp))
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 9.sp, color = AohiColors.Muted, maxLines = 1)
        Text(value, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White, maxLines = 1)
    }
}
