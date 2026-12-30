package com.thaimcst.aohimonitor

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.thaimcst.aohimonitor.ble.AohiBleViewModel
import com.thaimcst.aohimonitor.ble.AohiUiState
import com.thaimcst.aohimonitor.ble.ConnState
import com.thaimcst.aohimonitor.ui.*
import java.io.File

class MainActivity : ComponentActivity() {

    private val vm: AohiBleViewModel by viewModels()

    private val blePermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasCoreBlePermissions()) {
                triggerScanOrEnableBt()
            } else {
                vm.showToast("Cần cấp quyền Bluetooth để quét củ sạc AOHI.")
            }
        }

    private val enableBtLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (vm.isBluetoothReady()) {
                vm.startScan()
            } else {
                vm.showToast("Bluetooth đang tắt — hãy bật Bluetooth rồi thử lại.")
            }
        }

    private val pickStandbyImageLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) vm.prepareStandbyImageFromUri(this, uri)
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val raw = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (!raw.isNullOrBlank()) {
                    vm.importBackupJson(raw)
                } else {
                    vm.showToast("File sao lưu rỗng.")
                }
            } catch (e: Exception) {
                vm.showToast("Không đọc được file sao lưu: ${e.message ?: ""}")
            }
        }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        vm.onUserInteraction()
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = AndroidColor.BLACK
        window.navigationBarColor = AndroidColor.BLACK

        if (hasCoreBlePermissions()) {
            vm.tryAutoConnectSavedCharger()
        }

        setContent {
            AohiTheme {
                val state by vm.uiState.collectAsState()

                LaunchedEffect(state.shouldKeepAwake) {
                    if (state.shouldKeepAwake) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                AohiNativeRoot(
                    state = state,
                    vm = vm,
                    onRequestScan = { requestPermissionsAndScan() },
                    onShareCsv = { shareCsvFile() },
                    onShareReport = { shareTextReport() },
                    onExportBackup = { shareBackupJsonFile() },
                    onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                    onPickStandbyImage = { pickStandbyImageLauncher.launch(arrayOf("image/*", "application/octet-stream")) }
                )
            }
        }
    }

    private fun requiredPermissions(): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_SCAN)
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            list.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    private fun hasCoreBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissionsAndScan() {
        if (!hasCoreBlePermissions()) {
            blePermLauncher.launch(requiredPermissions())
        } else {
            triggerScanOrEnableBt()
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerScanOrEnableBt() {
        if (!vm.isBluetoothReady()) {
            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            vm.startScan()
        }
    }

    private fun shareCsvFile() {
        val st = vm.uiState.value
        if (st.history.isEmpty()) {
            vm.showToast("Chưa có dữ liệu lịch sử để xuất CSV.")
            return
        }
        try {
            val fname = "aohi-${st.profile.code}-${System.currentTimeMillis()}.csv"
            val dir = File(cacheDir, "exports").apply { mkdirs() }
            val out = File(dir, fname)
            out.writeText(vm.buildCsv(), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fname)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Chia sẻ / Lưu tệp CSV"))
        } catch (e: Exception) {
            vm.showToast("Không xuất được CSV: ${e.message ?: ""}")
        }
    }

    private fun shareTextReport() {
        val text = vm.buildShareableReportText()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, "Báo cáo phiên sạc AOHI Monitor")
        }
        startActivity(Intent.createChooser(intent, "Chia sẻ báo cáo phiên sạc"))
    }

    private fun shareBackupJsonFile() {
        try {
            val fname = "aohi-monitor-backup-${System.currentTimeMillis()}.json"
            val dir = File(cacheDir, "exports").apply { mkdirs() }
            val out = File(dir, fname)
            out.writeText(vm.exportBackupJson(), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fname)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Lưu / Chia sẻ sao lưu JSON"))
        } catch (e: Exception) {
            vm.showToast("Không xuất được sao lưu: ${e.message ?: ""}")
        }
    }
}

@Composable
private fun AohiNativeRoot(
    state: AohiUiState,
    vm: AohiBleViewModel,
    onRequestScan: () -> Unit,
    onShareCsv: () -> Unit,
    onShareReport: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onPickStandbyImage: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }

    if (state.showDeskMode) {
        BackHandler { vm.setShowDeskMode(false) }
        DeskModeScreen(state = state, vm = vm)
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AohiColors.Bg)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(AohiColors.Bg, AohiColors.Bg)
                )
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                AohiTopBar(state = state, vm = vm)
            },
            bottomBar = {
                if (!state.simpleUiMode) {
                    NavigationBar(
                        modifier = Modifier.drawBehind {
                            drawLine(
                                color = Color.White.copy(alpha = 0.085f),
                                start = androidx.compose.ui.geometry.Offset(0f, 0f),
                                end = androidx.compose.ui.geometry.Offset(size.width, 0f),
                                strokeWidth = 1f
                            )
                        },
                        containerColor = Color(0xFF0C0E12),
                        contentColor = AohiColors.Text,
                        tonalElevation = 0.dp
                    ) {
                        val items = listOf(
                            Triple(0, state.tr("Tổng quan", "Overview"), Icons.Default.Speed),
                            Triple(1, state.tr("Cổng sạc", "Ports"), Icons.Default.PowerSettingsNew),
                            Triple(2, state.tr("Thống kê", "Analytics"), Icons.Default.Analytics),
                            Triple(3, state.tr("Cài đặt", "Settings"), Icons.Default.Settings)
                        )
                        items.forEach { (idx, label, icon) ->
                            val sel = activeTab == idx
                            NavigationBarItem(
                                selected = sel,
                                onClick = { activeTab = idx },
                                icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(21.dp)) },
                                label = { Text(label, fontSize = 10.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AohiColors.Gold,
                                    selectedTextColor = AohiColors.Gold,
                                    unselectedIconColor = AohiColors.Muted,
                                    unselectedTextColor = AohiColors.Muted,
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (state.simpleUiMode) {
                    SimpleDashboardScreen(
                        state = state,
                        vm = vm,
                        onRequestScan = onRequestScan,
                        onOpenSettings = {
                            vm.setSimpleUiMode(false)
                            activeTab = 3
                        }
                    )
                } else {
                    when (activeTab) {
                        0 -> DashboardScreen(
                            state = state,
                            vm = vm,
                            onRequestScan = onRequestScan,
                            onJumpToPortControl = { p ->
                                vm.selectPort(p)
                                activeTab = 1
                            }
                        )
                        1 -> PortControlScreen(state = state, vm = vm)
                        2 -> AnalyticsScreen(state = state, vm = vm, onShareCsv = onShareCsv, onShareReport = onShareReport)
                        else -> SettingsScreen(
                            state = state,
                            vm = vm,
                            onExportBackup = onExportBackup,
                            onImportBackup = onImportBackup,
                            onPickStandbyImage = onPickStandbyImage
                        )
                    }
                }
            }
        }

        // Floating Toast Banner
        state.toastMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AohiColors.Surface2)
                    .border(1.dp, AohiColors.Gold.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(msg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }

        if (state.showScanner) {
            BleScannerDialog(state = state, vm = vm)
        }
    }
}

@Composable
private fun AohiTopBar(state: AohiUiState, vm: AohiBleViewModel) {
    val isDemo = state.connState == ConnState.DEMO
    val dotColor = when (state.connState) {
        ConnState.CONNECTED -> AohiColors.Ok
        ConnState.DEMO -> AohiColors.Cyan
        ConnState.SCANNING, ConnState.CONNECTING -> AohiColors.Gold
        ConnState.IDLE -> AohiColors.Dim
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AohiColors.Bg)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Demo toggle + 1-tap Simple/Pro UI mode switch
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isDemo) AohiColors.Gold.copy(alpha = 0.18f) else AohiColors.Surface)
                    .border(1.dp, if (isDemo) AohiColors.Gold.copy(alpha = 0.55f) else AohiColors.Line, CircleShape)
                    .clickable { vm.toggleDemo() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isDemo) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = "Xem thử",
                    tint = if (isDemo) AohiColors.Gold else AohiColors.Text,
                    modifier = Modifier.size(17.dp)
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (state.simpleUiMode) AohiColors.Gold.copy(alpha = 0.18f) else AohiColors.Surface)
                    .border(1.dp, if (state.simpleUiMode) AohiColors.Gold.copy(alpha = 0.6f) else AohiColors.Line, CircleShape)
                    .clickable { vm.setSimpleUiMode(!state.simpleUiMode) }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.simpleUiMode) "Pro" else "Đơn giản",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (state.simpleUiMode) AohiColors.Gold else AohiColors.Text,
                    maxLines = 1
                )
            }
        }

        // Title + live sync status
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(state.profile.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(6.5.dp).clip(CircleShape).background(dotColor))
                Text(state.syncBadge, fontSize = 10.sp, color = AohiColors.Muted)
                if (state.updateRateHz > 0.0) {
                    Text("· %.1fHz".format(state.updateRateHz), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = AohiColors.Muted)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Safety Lock button (v7.0)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (state.safetyLocked) AohiColors.Gold.copy(alpha = 0.16f) else AohiColors.Surface)
                    .border(1.dp, if (state.safetyLocked) AohiColors.Gold.copy(alpha = 0.55f) else AohiColors.Line, CircleShape)
                    .clickable { vm.toggleSafetyLock() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.safetyLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Khóa an toàn",
                    tint = if (state.safetyLocked) AohiColors.Gold else AohiColors.Muted,
                    modifier = Modifier.size(16.dp)
                )
            }
            // Desk OLED Mode button
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(AohiColors.Surface)
                    .border(1.dp, AohiColors.Line, CircleShape)
                    .clickable { vm.setShowDeskMode(true) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DesktopWindows,
                    contentDescription = "Desk OLED Mode",
                    tint = AohiColors.Gold,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}
