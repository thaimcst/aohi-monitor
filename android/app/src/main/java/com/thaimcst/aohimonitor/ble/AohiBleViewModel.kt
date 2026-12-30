package com.thaimcst.aohimonitor.ble

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioAttributes
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.core.content.FileProvider
import java.io.FileOutputStream
import android.os.ParcelUuid
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thaimcst.aohimonitor.R
import com.thaimcst.aohimonitor.protocol.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ConnState {
    IDLE, SCANNING, CONNECTING, CONNECTED, DEMO
}

data class AutoRule(
    val id: String = UUID.randomUUID().toString(),
    val cond: String, // "temp_gte", "tot_gte", "tot_lt", "c1_gte"
    val threshold: Int,
    val action: String // "smart", "turbo", "off_c2", "alloff", "notify"
) {
    val summary: String get() {
        val c = when (cond) {
            "temp_gte" -> "Nhiệt ≥ ${threshold}°C"
            "tot_gte" -> "Tổng ≥ ${threshold}W"
            "tot_lt" -> "Tổng < ${threshold}W"
            "c1_gte" -> "C1 ≥ ${threshold}W"
            else -> "$cond $threshold"
        }
        val a = when (action) {
            "smart" -> "Hạ Smart"
            "turbo" -> "Bật Turbo"
            "off_c2" -> "Tắt C2"
            "alloff" -> "Tắt hết"
            else -> "Cảnh báo"
        }
        return "Nếu $c → $a"
    }
}

data class AohiUiState(
    val profile: ChargerProfile = ChargerProfile.C024,
    val demoProfile: ChargerProfile = ChargerProfile.C024,
    val connState: ConnState = ConnState.IDLE,
    val connectedName: String = "",
    val statusMessage: String = "Tắt hẳn app AOHI trước khi kết nối Bluetooth.",
    val syncBadge: String = "Chưa nối",
    val updateRateHz: Double = 0.0,
    val showScanner: Boolean = false,
    val discovered: List<ScannedCharger> = emptyList(),

    val totalWatts: Double = 0.0,
    val totalAmps: Double = 0.0,
    val activePortCount: Int = 0,
    val peakWatts: Double = 0.0,
    val totalWh: Double = 0.0,
    val activeSeconds: Double = 0.0,
    val temperatureC: Int? = null,
    val currentMode: ChargerMode? = null,
    val pendingMode: ChargerMode? = null,
    val selectedPort: PortId = PortId.C1,
    val pendingPortSwitch: PortId? = null,

    val ports: Map<PortId, PortReading> = PortId.entries.associateWith { PortReading(it) },
    val portLabels: Map<PortId, String> = PortId.entries.associateWith { "" },
    val portEnabled: Map<PortId, Boolean> = PortId.entries.associateWith { true },
    val portAutoCutoff: Map<PortId, Boolean> = PortId.entries.associateWith { false },
    val portTargetPct: Map<PortId, Int> = PortId.entries.associateWith { 0 },
    val portTimerEndMs: Map<PortId, Long> = emptyMap(),
    val portTimerMins: Map<PortId, Int> = emptyMap(),
    val portBatteryWh: Map<PortId, Double> = mapOf(
        PortId.C1 to 72.0,
        PortId.C2 to 18.0,
        PortId.C3 to 32.0,
        PortId.A to 20.0
    ),

    val deviceInfo: DeviceHardwareInfo = DeviceHardwareInfo(),
    val history: List<TelemetrySample> = emptyList(),
    val totalSparkline: List<Double> = emptyList(),
    val tempSparkline: List<Double> = emptyList(),
    val savedSessions: List<SavedSession> = emptyList(),
    val dailyEnergy: Map<String, DailyEnergyRecord> = emptyMap(),
    val registers: Map<Int, Long> = emptyMap(),
    val frameLogs: List<FrameLogEntry> = emptyList(),

    val rxCount: Int = 0,
    val txCount: Int = 0,
    val errorCount: Int = 0,

    val benchPort: PortId = PortId.C1,
    val benchRunningSlot: String? = null,
    val benchRemainingSec: Int = 0,
    val benchSlotA: CableBenchResult? = null,
    val benchSlotB: CableBenchResult? = null,

    val clockSchedules: List<ClockScheduleRule> = emptyList(),
    val backgroundLiveBarEnabled: Boolean = true,
    val autoConnectEnabled: Boolean = true,
    val savedChargerMac: String = "",
    val savedChargerName: String = "",
    val savedChargers: List<SavedChargerProfile> = emptyList(),
    val autoStandbySec: Int = 0, // 0 = off, 30 / 60 / 120 seconds

    val powerCapWatts: Int = 0, // 0 = off, 65 / 100 / 140 / 170 W
    val powerCapExceeded: Boolean = false,
    val quietHoursEnabled: Boolean = false, // 22:00 - 07:00 silent alerts
    val pdEvents: List<PdEventEntry> = emptyList(),

    val language: String = "vi", // "vi" or "en"
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
    val webhookUrl: String = "",
    val webhookPushEnabled: Boolean = false,
    val lastWebhookStatus: String = "",

    val hotThresholdC: Int = 60,
    val thermalAutoProtect: Boolean = true,
    val cutoffDelayMinutes: Int = 5,
    val kwhPriceVnd: Int = 3000,
    val notifyNearFull: Boolean = true,
    val unplugAlertEnabled: Boolean = true,
    val ecoMode: Boolean = false,
    val keepScreenAwake: Boolean = true,
    val deskTheme: DeskTheme = DeskTheme.GOLD,
    val showDeskMode: Boolean = false,
    val nowMs: Long = System.currentTimeMillis(),
    val safetyLocked: Boolean = false,
    val simpleUiMode: Boolean = false,
    val voiceAlertsEnabled: Boolean = false,
    val voiceProfile: String = "google_hd",
    val voiceRate: Float = 0.95f,
    val voiceName: String = "",
    val availableViVoices: List<Pair<String, String>> = emptyList(),
    val activeVoiceLabel: String = "Chị Google HD (Mạng · Tự nhiên)",
    val chartMarkers: List<Pair<Long, String>> = emptyList(),
    val autoRules: List<AutoRule> = emptyList(),
    val standbySavedWh: Double = 0.0,
    val chargerScreenAwake: Boolean = false,
    val portCapWatts: Map<PortId, Double> = emptyMap(),
    val builtInBatteryPct: Int? = null,
    val builtInBatteryTotal: Long = 0L,
    val builtInBatteryCurrent: Long = 0L,
    val builtInBatteryMode: Int? = null,
    val otaBusy: Boolean = false,
    val otaProgress: Float = 0f,
    val otaStatusText: String = "Chưa chọn ảnh chờ",
    val otaLabel: String = "",
    val otaSizeBytes: Int = 0,
    val otaBrightnessPct: Int = 0,
    val otaDelayCs: Int = 7,
    val otaPaceMs: Long = 22L,
    val negotiatedMtu: Int = 0,
    val savedCables: List<SavedCableRecord> = emptyList(),
    val hasSavedCustomPreset: Boolean = false,
    val toastMessage: String? = null
) {
    val isEn: Boolean get() = language == "en"
    fun tr(vi: String, en: String): String = if (isEn) en else vi
    val isOverheated: Boolean get() = (temperatureC ?: 0) >= hotThresholdC
    val hasAnyTelemetry: Boolean get() = profile.ports.any { registers.containsKey(it.vTag(profile)) }
    val shouldKeepAwake: Boolean get() = showDeskMode || (connState == ConnState.CONNECTED && keepScreenAwake && !ecoMode)

    fun formattedCost(wh: Double): String {
        val vnd = (wh / 1000.0) * max(0, kwhPriceVnd)
        return if (vnd < 10.0) "%.1f đ".format(vnd) else "${vnd.roundToInt()} đ"
    }

    fun estimatedBatteryPct(port: PortId): Int {
        val wh = ports[port]?.energyWh ?: 0.0
        val cap = max(5.0, portBatteryWh[port] ?: 72.0)
        return min(100, (((wh * 0.85) / cap) * 100.0).roundToInt())
    }

    fun estimatedEtaText(port: PortId): String {
        val r = ports[port] ?: return "chờ tải"
        if (r.powerW <= 1.5) return "chờ tải"
        val cap = max(5.0, portBatteryWh[port] ?: 72.0)
        val remWh = max(0.0, cap - r.energyWh * 0.85)
        val etaMin = ((remWh / (r.powerW * 0.85)) * 60.0).roundToInt()
        return when {
            etaMin <= 0 -> "đã đầy ước tính"
            etaMin >= 60 -> "còn ~${etaMin / 60}g ${etaMin % 60}p"
            else -> "còn ~${etaMin}p"
        }
    }

    fun cableRating(port: PortId): Pair<String, Boolean> {
        if (port.isUsbA) return "Cáp USB-A" to false
        val r = ports[port] ?: return "Chờ đo tải…" to false
        val pV = max(r.peakV, r.voltageV)
        val pA = max(r.peakA, r.currentA)
        val pW = max(r.peakW, r.powerW)
        return when {
            pV > 21.0 || pW > 102.0 -> "E-Marker EPR 240W" to true
            pA >= 3.2 || pW > 62.0 -> "E-Marker 5A (100W+)" to true
            pW > 1.0 -> "Cáp 3A (≤60W)" to false
            else -> "Chờ đo tải…" to false
        }
    }

    fun rippleInfo(port: PortId): Pair<String, Boolean> {
        val vr = ports[port]?.voltageRing ?: emptyList()
        if (vr.size < 4) return "Đang đo độ ổn định…" to true
        val dv = (vr.maxOrNull() ?: 0.0) - (vr.minOrNull() ?: 0.0)
        val stable = dv < 0.15
        return ("ΔV %.2fV · %s".format(dv, if (stable) "Ổn định" else "Dao động")) to stable
    }

    fun remainingTimerSec(port: PortId): Int {
        val end = portTimerEndMs[port] ?: return 0
        return max(0, ceil((end - nowMs) / 1000.0).toInt())
    }

    /** Charging curve stage (CC / CV / Trickle) */
    fun chargingStage(port: PortId): Pair<String, Int>? {
        val r = ports[port] ?: return null
        if (r.powerW <= 0.5) return null
        if (r.powerW < 5.0) return "Trickle · Nhỏ giọt" to 2
        if (r.peakW > 18.0 && r.powerW < r.peakW * 0.72) return "CV · Bão hòa pin" to 1
        val sp = r.sparkline
        if (sp.size >= 12) {
            val h = sp.subList(sp.size - 12, sp.size - 6).average()
            val t = sp.subList(sp.size - 6, sp.size).average()
            if (h > 15.0 && t < h * 0.88) return "CV · Giảm dòng" to 1
        }
        return "CC · Sạc nhanh" to 0
    }

    /** Slow-Charge Doctor advice if assigned device draws far below expected */
    fun slowChargeAdvice(port: PortId): String? {
        val r = ports[port] ?: return null
        if (r.powerW <= 0.5 || r.activeSec < 8.0) return null
        val nm = portLabels[port].orEmpty()
        val expectedW = when {
            nm.contains("MacBook", true) -> 45.0
            nm.contains("Laptop", true) -> 35.0
            nm.contains("iPad", true) -> 20.0
            nm.contains("Android", true) -> 18.0
            nm.contains("iPhone", true) -> 15.0
            else -> return null
        }
        if (r.powerW >= expectedW * 0.65) return null
        val reason = if (r.voltageV < 6.0) "điện áp đang ở 5V — kiểm tra lại dây cáp"
        else "có thể đang chia công suất hoặc pin đã >80%"
        return "Bác sĩ sạc chậm: $nm chỉ kéo %.1fW (< %.0fW) — $reason.".format(r.powerW, expectedW)
    }

    /** Estimated cable resistance (mΩ) & heat loss (W) */
    fun cableResistanceSummary(port: PortId): String {
        val r = ports[port] ?: return "Nội trở ước tính: chờ có tải"
        if (r.powerW <= 0.5 || r.currentA < 0.2) return "Nội trở ước tính: chờ có tải"
        val vr = r.voltageRing
        val ripple = if (vr.size >= 4) (vr.maxOrNull() ?: 0.0) - (vr.minOrNull() ?: 0.0) else 0.0
        val mOhm = ((ripple / max(0.5, r.currentA)) * 1000.0 + 65.0).roundToInt().coerceIn(45, 420)
        val lossW = r.currentA * r.currentA * (mOhm / 1000.0)
        val grade = when { mOhm <= 120 -> "Rất tốt"; mOhm <= 240 -> "Tốt"; else -> "Nội trở cao" }
        return "Ước tính nội trở ~${mOhm} mΩ ($grade) · Hao phí ~%.2fW".format(lossW)
    }
}

class AohiBleViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val PREFS_NAME = "aohi_monitor_native_v3"
        private const val NOTIF_CHANNEL_ID = "aohi_alerts"
    }

    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var voicePlayer: android.media.MediaPlayer? = null
    private val ruleLastFireMs = mutableMapOf<String, Long>()
    @Volatile private var preparedGifBytes: ByteArray? = null
    @Volatile private var otaCancelRequested: Boolean = false
    @Volatile private var otaWaitCmd: Int = -1
    @Volatile private var otaWaitLatch: CountDownLatch? = null
    @Volatile private var otaWaitStatus: Int = -1
    @Volatile private var otaWaitPayload: ByteArray = ByteArray(0)

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val btAdapter: BluetoothAdapter? =
        (application.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<AohiUiState> = _uiState.asStateFlow()

    private val parser = AohiFrameParser(
        onFrame = { cmd, payload, _, status -> handleParsedFrame(cmd, payload, status) },
        onChecksumError = { _uiState.update { it.copy(errorCount = it.errorCount + 1) } }
    )

    private var bleScanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var activeGatt: BluetoothGatt? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private var userDisconnected = false
    private var seq = 0
    private var pollInFlight = false
    private var lastCmd4TxMs = 0L
    private var lastCmd6RxMs = 0L
    private var lastTelemetryMs = 0L
    private var lastHeatAlertMs = 0L
    private var lastThermalStepdownMs = 0L
    private var lastPowerCapActionMs = 0L
    private var powerCapOverSinceMs = 0L
    private var lastManualControlMs = 0L
    private var lastDailySaveMs = 0L
    private var lastUserInteractionMs = System.currentTimeMillis()
    private var lastLiveNotifMs = 0L
    private var lastWidgetRefreshMs = 0L
    private var logSeq = 0L
    private var eventSeq = 0L
    private val lastPortProto = mutableMapOf<PortId, String>()
    private val rxTimestamps = ArrayDeque<Long>()

    private val txQueue = ArrayDeque<ByteArray>()
    private var txInFlight = false
    private val txWatchdog = Runnable {
        txInFlight = false
        drainTxQueue()
    }

    private val benchSamples = mutableListOf<Triple<Double, Double, Double>>()
    private var benchEndMs = 0L

    private var demoJob: Job? = null
    private var demoStep = 0
    private var toastJob: Job? = null

    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val csvTimeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val sessionFmt = SimpleDateFormat("dd/MM HH:mm", Locale.US)
    private val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val dayShortFmt = SimpleDateFormat("d/M", Locale.US)

    init {
        createNotificationChannel()
        AohiForegroundService.onNotificationAction = { action ->
            mainHandler.post {
                when (action) {
                    AohiForegroundService.ACTION_ALL_OFF -> setAllPortsPower(false)
                    AohiForegroundService.ACTION_DISCONNECT -> disconnect()
                }
            }
        }
        AohiLiveBridge.onQuickTileToggleAllPorts = {
            mainHandler.post {
                val st = _uiState.value
                val anyOn = st.profile.ports.any { st.portEnabled[it] != false }
                setAllPortsPower(!anyOn)
            }
        }
        syncLiveBridgeAndWidget(_uiState.value, force = true)
        startOneSecondLoop()
        startWatchdogLoop()
        ensureTtsInitialized()
    }

    override fun onCleared() {
        try { voicePlayer?.stop(); voicePlayer?.release(); voicePlayer = null } catch (_: Exception) {}
        try { tts?.shutdown() } catch (_: Exception) {}
        AohiForegroundService.onNotificationAction = null
        AohiLiveBridge.onQuickTileToggleAllPorts = null
        AohiForegroundService.stop(getApplication())
        stopScan()
        closeGatt()
        demoJob?.cancel()
        super.onCleared()
    }

    private fun loadInitialState(): AohiUiState {
        val labels = PortId.entries.associateWith { prefs.getString("port_name_${it.code}", "") ?: "" }
        val autoCut = PortId.entries.associateWith { prefs.getBoolean("autocut_${it.code}", false) }
        val tgtPct = PortId.entries.associateWith { prefs.getInt("tgtpct_${it.code}", 0) }
        val batWh = PortId.entries.associateWith { p ->
            val def = when (p) {
                PortId.C1 -> 72f
                PortId.C2 -> 18f
                PortId.C3 -> 32f
                PortId.A -> 20f
            }
            prefs.getFloat("batwh_${p.code}", def).toDouble().coerceAtLeast(5.0)
        }
        return AohiUiState(
            portLabels = labels,
            portAutoCutoff = autoCut,
            portTargetPct = tgtPct,
            portBatteryWh = batWh,
            savedSessions = loadSessionsFromPrefs(),
            dailyEnergy = loadDailyEnergyFromPrefs(),
            clockSchedules = loadClockSchedulesFromPrefs(),
            backgroundLiveBarEnabled = prefs.getBoolean("bg_live_bar", true),
            autoConnectEnabled = prefs.getBoolean("auto_connect", true),
            savedChargerMac = prefs.getString("saved_mac", "") ?: "",
            savedChargerName = prefs.getString("saved_name", "") ?: "",
            savedChargers = loadSavedChargersFromPrefs(),
            autoStandbySec = prefs.getInt("auto_standby_sec", 0),
            powerCapWatts = prefs.getInt("power_cap_w", 0),
            quietHoursEnabled = prefs.getBoolean("quiet_hours", false),
            language = prefs.getString("app_lang", "vi") ?: "vi",
            telegramBotToken = prefs.getString("tg_token", "") ?: "",
            telegramChatId = prefs.getString("tg_chat_id", "") ?: "",
            webhookUrl = prefs.getString("webhook_url", "") ?: "",
            webhookPushEnabled = prefs.getBoolean("webhook_en", false),
            safetyLocked = prefs.getBoolean("safety_lock", false),
            simpleUiMode = prefs.getBoolean("simple_ui", false),
            voiceAlertsEnabled = prefs.getBoolean("voice_tts", false),
            voiceProfile = prefs.getString("voice_profile", "google_hd") ?: "google_hd",
            voiceRate = prefs.getFloat("voice_rate", 0.95f).coerceIn(0.75f, 1.25f),
            voiceName = prefs.getString("voice_name", "") ?: "",
            autoRules = loadAutoRulesFromPrefs(),
            savedCables = loadSavedCablesFromPrefs(),
            hasSavedCustomPreset = !prefs.getString("custom_watt_preset", "").isNullOrBlank(),
            standbySavedWh = prefs.getFloat("saved_wh", 0f).toDouble(),
            hotThresholdC = prefs.getInt("hot_c", 60),
            thermalAutoProtect = prefs.getBoolean("tguard", true),
            cutoffDelayMinutes = prefs.getInt("cut_min", 5),
            kwhPriceVnd = prefs.getInt("kwh_vnd", 3000),
            notifyNearFull = prefs.getBoolean("notify_full", true),
            unplugAlertEnabled = prefs.getBoolean("unplug_alert", true),
            ecoMode = prefs.getBoolean("eco_mode", false),
            keepScreenAwake = prefs.getBoolean("keep_awake", true),
            deskTheme = DeskTheme.fromKey(prefs.getString("desk_theme", "gold"))
        )
    }

    private fun startOneSecondLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val now = System.currentTimeMillis()
                val st = _uiState.value
                _uiState.update { it.copy(nowMs = now) }

                // 1. Countdown timers
                for (p in st.profile.ports) {
                    val end = st.portTimerEndMs[p]
                    if (end != null && now >= end) {
                        _uiState.update { s ->
                            s.copy(
                                portTimerEndMs = s.portTimerEndMs - p,
                                portTimerMins = s.portTimerMins - p
                            )
                        }
                        saveCurrentSession("Hết giờ ${p.label}", p)
                        setPortPower(p, false, "Hết giờ hẹn — đã tự ngắt nguồn ${p.label}!")
                        addPdEvent("TIMER", "Hết giờ hẹn — tự ngắt ${p.label}", "ok")
                        sendNotification("Hết giờ sạc ${p.label}", "AOHI Monitor đã tự ngắt nguồn cổng ${p.label}.")
                    }
                }

                // 2. Clock Schedules (real clock HH:mm)
                if (st.clockSchedules.isNotEmpty() && (st.connState == ConnState.CONNECTED || st.connState == ConnState.DEMO)) {
                    val cal = Calendar.getInstance().apply { timeInMillis = now }
                    val curH = cal.get(Calendar.HOUR_OF_DAY)
                    val curM = cal.get(Calendar.MINUTE)
                    val todayK = dayKeyFmt.format(Date(now))
                    var schedulesChanged = false
                    val updatedList = st.clockSchedules.map { rule ->
                        if (rule.enabled && rule.hour == curH && rule.minute == curM && rule.lastFiredDay != todayK) {
                            schedulesChanged = true
                            val actTxt = if (rule.turnOn) "bật" else "tắt"
                            if (rule.portCode == "ALL") {
                                if (!rule.turnOn) saveCurrentSession("Lịch ${rule.timeLabel}", null)
                                setAllPortsPower(rule.turnOn)
                            } else {
                                val target = PortId.entries.firstOrNull { it.code == rule.portCode }
                                if (target != null) {
                                    if (!rule.turnOn) saveCurrentSession("Lịch ${rule.timeLabel} ${target.code}", target)
                                    setPortPower(target, rule.turnOn, "Lịch ${rule.timeLabel}: Đã tự $actTxt ${target.label}!")
                                }
                            }
                            addPdEvent("LỊCH", "${rule.timeLabel} · Tự $actTxt ${rule.portLabel}", "info")
                            sendNotification("Lịch sạc ${rule.timeLabel}", "Đã tự $actTxt ${rule.portLabel}.")
                            rule.copy(lastFiredDay = todayK)
                        } else rule
                    }
                    if (schedulesChanged) {
                        saveClockSchedulesToPrefs(updatedList)
                        _uiState.update { it.copy(clockSchedules = updatedList) }
                    }
                }

                // 3. Auto StandBy idle trigger
                if (st.autoStandbySec > 0 && !st.showDeskMode &&
                    (st.connState == ConnState.CONNECTED || st.connState == ConnState.DEMO) &&
                    now - lastUserInteractionMs >= st.autoStandbySec * 1000L
                ) {
                    _uiState.update { it.copy(showDeskMode = true) }
                }

                // 4. Refresh Android Foreground Live Bar + Home Widget + Quick Tile every ~2s
                if (st.connState == ConnState.CONNECTED && st.backgroundLiveBarEnabled && now - lastLiveNotifMs >= 2000L) {
                    lastLiveNotifMs = now
                    pushLiveForegroundNotification(st)
                }
                if (now - lastWidgetRefreshMs >= 2000L) {
                    lastWidgetRefreshMs = now
                    syncLiveBridgeAndWidget(st, force = false)
                }

                // 5. Cable Benchmark 10s countdown
                if (st.benchRunningSlot != null && benchEndMs > 0L) {
                    val rem = ceil((benchEndMs - now) / 1000.0).toInt()
                    if (rem <= 0) {
                        finishCableBench()
                    } else {
                        _uiState.update { it.copy(benchRemainingSec = rem) }
                    }
                }
            }
        }
    }

    private fun startWatchdogLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(650L)
                val st = _uiState.value
                if (st.connState != ConnState.CONNECTED) continue
                val now = System.currentTimeMillis()
                val fb = if (st.ecoMode) 3000L else 1800L
                if (now - lastCmd6RxMs > fb && now - lastCmd4TxMs >= fb) {
                    _uiState.update { it.copy(syncBadge = if (it.ecoMode) "Eco · Poll" else "Dự phòng · Poll") }
                    requestTelemetry(force = true)
                }
            }
        }
    }

    // MARK: - BLE Scan & Connect
    fun isBluetoothReady(): Boolean = btAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun startScan() {
        stopDemo()
        val adapter = btAdapter
        if (adapter == null) {
            showToast("Thiết bị này không hỗ trợ Bluetooth LE.")
            return
        }
        if (!adapter.isEnabled) {
            showToast("Hãy bật Bluetooth trên điện thoại trước.")
            return
        }
        stopScan()
        _uiState.update {
            it.copy(
                discovered = emptyList(),
                showScanner = true,
                connState = ConnState.SCANNING,
                statusMessage = "Đang tìm củ sạc AOHI (AOC-*)…"
            )
        }
        bleScanner = adapter.bluetoothLeScanner
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            isScanning = true
            bleScanner?.startScan(null, settings, scanCallback)
            mainHandler.postDelayed({ stopScan() }, 15000L)
        } catch (e: Exception) {
            isScanning = false
            showToast("Lỗi quét BLE: ${e.message ?: "không rõ"}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (isScanning) {
            isScanning = false
            try { bleScanner?.stopScan(scanCallback) } catch (_: Exception) {}
        }
        if (_uiState.value.connState == ConnState.SCANNING) {
            _uiState.update { it.copy(connState = ConnState.IDLE, statusMessage = "Đã dừng quét thiết bị.") }
        }
    }

    fun dismissScanner() {
        stopScan()
        _uiState.update { it.copy(showScanner = false) }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val rec = result.scanRecord
            val rawName = rec?.deviceName ?: dev.name ?: ""
            val uuids = rec?.serviceUuids ?: emptyList()
            val isAohi = rawName.startsWith("AOC-", ignoreCase = true) ||
                rawName.startsWith("AOHI", ignoreCase = true) ||
                uuids.contains(ParcelUuid(AohiConstants.SERVICE_UUID))
            if (!isAohi) return

            val display = rawName.ifBlank { "AOHI Charger" }
            mainHandler.post {
                _uiState.update { st ->
                    val list = st.discovered.toMutableList()
                    val idx = list.indexOfFirst { it.address == dev.address }
                    val item = ScannedCharger(dev, display, dev.address, result.rssi)
                    if (idx >= 0) list[idx] = item else list.add(item)
                    st.copy(discovered = list)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(charger: ScannedCharger) {
        stopDemo()
        stopScan()
        closeGatt()
        userDisconnected = false
        prefs.edit().putString("saved_mac", charger.address).putString("saved_name", charger.name).apply()
        val updatedChargers = upsertChargerProfile(_uiState.value.savedChargers, charger.address, charger.name, _uiState.value.profile.code)
        saveChargersToPrefs(updatedChargers)
        _uiState.update {
            it.copy(
                showScanner = false,
                connState = ConnState.CONNECTING,
                connectedName = charger.name,
                savedChargerMac = charger.address,
                savedChargerName = charger.name,
                savedChargers = updatedChargers,
                statusMessage = "Đang kết nối tới ${charger.name}…",
                syncBadge = "Đang nối"
            )
        }
        addPdEvent("BLE", "Đang kết nối tới ${charger.name}", "info")
        activeGatt = charger.device.connectGatt(getApplication(), false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun connectSavedCharger(address: String) {
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) {
            showToast("Hãy bật Bluetooth trước khi kết nối củ sạc đã lưu.")
            return
        }
        val profileItem = _uiState.value.savedChargers.firstOrNull { it.address == address }
        val name = profileItem?.displayName ?: _uiState.value.savedChargerName.ifBlank { "AOHI Charger" }
        stopDemo()
        stopScan()
        closeGatt()
        userDisconnected = false
        try {
            val dev = adapter.getRemoteDevice(address)
            prefs.edit().putString("saved_mac", address).putString("saved_name", name).apply()
            _uiState.update {
                it.copy(
                    connState = ConnState.CONNECTING,
                    connectedName = name,
                    savedChargerMac = address,
                    savedChargerName = name,
                    statusMessage = "Đang kết nối tới $name…",
                    syncBadge = "Đang nối"
                )
            }
            addPdEvent("BLE", "Kết nối nhanh $name", "info")
            activeGatt = dev.connectGatt(getApplication(), false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (_: Exception) {
            showToast("Không tìm thấy thiết bị Bluetooth $address.")
        }
    }

    fun renameSavedCharger(address: String, nickname: String) {
        val clean = nickname.trim().take(24)
        val updated = _uiState.value.savedChargers.map {
            if (it.address == address) it.copy(nickname = clean) else it
        }
        saveChargersToPrefs(updated)
        _uiState.update { it.copy(savedChargers = updated) }
        showToast(if (clean.isNotEmpty()) "Đã đặt tên củ sạc: $clean" else "Đã xóa tên riêng củ sạc.")
    }

    fun removeSavedCharger(address: String) {
        val updated = _uiState.value.savedChargers.filterNot { it.address == address }
        saveChargersToPrefs(updated)
        val clearLast = _uiState.value.savedChargerMac == address
        if (clearLast) prefs.edit().remove("saved_mac").remove("saved_name").apply()
        _uiState.update {
            it.copy(
                savedChargers = updated,
                savedChargerMac = if (clearLast) "" else it.savedChargerMac,
                savedChargerName = if (clearLast) "" else it.savedChargerName
            )
        }
        showToast("Đã xóa củ sạc khỏi danh sách.")
    }

    @SuppressLint("MissingPermission")
    fun tryAutoConnectSavedCharger() {
        val st = _uiState.value
        if (!st.autoConnectEnabled || st.connState != ConnState.IDLE) return
        val mac = st.savedChargerMac
        if (mac.isBlank()) return
        val adapter = btAdapter ?: return
        if (!adapter.isEnabled) return
        try {
            val dev = adapter.getRemoteDevice(mac)
            val name = st.savedChargers.firstOrNull { it.address == mac }?.displayName
                ?: st.savedChargerName.ifBlank { "AOHI Charger" }
            userDisconnected = false
            _uiState.update {
                it.copy(
                    connState = ConnState.CONNECTING,
                    connectedName = name,
                    statusMessage = "Đang tự nối lại $name…",
                    syncBadge = "Tự nối"
                )
            }
            activeGatt = dev.connectGatt(getApplication(), false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (_: Exception) {
        }
    }

    fun forgetSavedCharger() {
        prefs.edit().remove("saved_mac").remove("saved_name").apply()
        _uiState.update { it.copy(savedChargerMac = "", savedChargerName = "") }
        showToast("Đã xóa củ sạc tự nối gần nhất.")
    }

    fun disconnect() {
        userDisconnected = true
        AohiForegroundService.stop(getApplication())
        stopScan()
        stopDemo()
        closeGatt()
        parser.reset()
        lastPortProto.clear()
        powerCapOverSinceMs = 0L
        _uiState.update {
            it.copy(
                connState = ConnState.IDLE,
                connectedName = "",
                syncBadge = "Đã ngắt",
                updateRateHz = 0.0,
                powerCapExceeded = false,
                statusMessage = "Đã ngắt kết nối. Có thể mở lại app AOHI."
            )
        }
        addPdEvent("BLE", "Đã ngắt kết nối củ sạc", "info")
        syncLiveBridgeAndWidget(_uiState.value, force = true)
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        AohiForegroundService.stop(getApplication())
        mainHandler.removeCallbacks(txWatchdog)
        txQueue.clear()
        txInFlight = false
        txChar = null
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
        } catch (_: Exception) {}
        activeGatt = null
    }

    @SuppressLint("MissingPermission")
    private fun drainTxQueue() {
        if (txInFlight) return
        val gatt = activeGatt ?: return
        val tx = txChar ?: return
        val next = txQueue.pollFirst() ?: return

        txInFlight = true
        mainHandler.removeCallbacks(txWatchdog)
        mainHandler.postDelayed(txWatchdog, 250L)

        val writeType = if ((tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        val ok = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(tx, next, writeType) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                tx.writeType = writeType
                @Suppress("DEPRECATION")
                tx.value = next
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(tx)
            }
        } catch (_: Exception) {
            false
        }
        if (!ok) {
            mainHandler.removeCallbacks(txWatchdog)
            txInFlight = false
            mainHandler.postDelayed({ drainTxQueue() }, 30L)
        }
    }

    private fun sendFrame(cmd: Int, data: ByteArray = ByteArray(0)) {
        if (_uiState.value.connState != ConnState.CONNECTED || txChar == null) return
        val frame = AohiProtocol.buildFrame(seq, cmd, data)
        seq = (seq + 1) and 0xFF
        mainHandler.post {
            txQueue.addLast(frame)
            drainTxQueue()
        }
        _uiState.update { it.copy(txCount = it.txCount + 1) }
        if (cmd != 4) appendLog(isTx = true, cmd = cmd, payload = data, note = if (cmd == 5) "CMD 5" else "")
    }

    private fun requestTelemetry(force: Boolean = false) {
        val st = _uiState.value
        if (st.connState != ConnState.CONNECTED || txChar == null || st.otaBusy) return
        val now = System.currentTimeMillis()
        val gap = if (st.ecoMode) 2400L else 420L
        if (!force && ((pollInFlight && now - lastCmd4TxMs < 1500L) || now - lastCmd4TxMs < gap)) return
        pollInFlight = true
        lastCmd4TxMs = now
        sendFrame(4)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                mainHandler.post {
                    _uiState.update { it.copy(statusMessage = "Đã nối GATT, đang tìm dịch vụ 0xFFFF…") }
                }
                val ok = try { gatt.requestMtu(517) } catch (_: Exception) { false }
                if (!ok) gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val manual = userDisconnected
                mainHandler.post {
                    closeGatt()
                    parser.reset()
                    _uiState.update {
                        it.copy(
                            connState = ConnState.IDLE,
                            syncBadge = "Đã ngắt",
                            updateRateHz = 0.0,
                            statusMessage = if (manual) "Đã ngắt kết nối. Có thể mở lại app AOHI."
                            else "Mất kết nối Bluetooth (mã $status). Bấm Kết nối lại."
                        )
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mainHandler.post { _uiState.update { it.copy(negotiatedMtu = mtu) } }
            }
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                mainHandler.post {
                    closeGatt()
                    showToast("Lỗi tìm dịch vụ GATT ($status)")
                }
                return
            }
            var rx: BluetoothGattCharacteristic? = null
            var tx: BluetoothGattCharacteristic? = null
            val primarySvc = gatt.getService(AohiConstants.SERVICE_UUID)
            if (primarySvc != null) {
                rx = primarySvc.getCharacteristic(AohiConstants.RX_CHAR_UUID)
                tx = primarySvc.getCharacteristic(AohiConstants.TX_CHAR_UUID)
            }
            if (rx == null || tx == null) {
                for (s in gatt.services) {
                    if (rx == null) rx = s.getCharacteristic(AohiConstants.RX_CHAR_UUID)
                    if (tx == null) tx = s.getCharacteristic(AohiConstants.TX_CHAR_UUID)
                }
            }
            if (rx == null || tx == null) {
                mainHandler.post {
                    closeGatt()
                    showToast("Không tìm thấy đặc tính BLE RX/TX của AOHI.")
                }
                return
            }
            txChar = tx
            gatt.setCharacteristicNotification(rx, true)
            val cccd = rx.getDescriptor(AohiConstants.CCCD_UUID)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            } else {
                mainHandler.post { onGattReady() }
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.uuid == AohiConstants.CCCD_UUID) {
                mainHandler.post {
                    if (status == BluetoothGatt.GATT_SUCCESS) onGattReady()
                    else {
                        closeGatt()
                        showToast("Không bật được Notify RX ($status).")
                    }
                }
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            mainHandler.post {
                mainHandler.removeCallbacks(txWatchdog)
                txInFlight = false
                drainTxQueue()
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            mainHandler.post { parser.push(value) }
        }

        @Deprecated("Deprecated in Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                val bytes = characteristic.value?.copyOf() ?: return
                mainHandler.post { parser.push(bytes) }
            }
        }
    }

    private fun onGattReady() {
        parser.reset()
        seq = 0
        pollInFlight = false
        lastTelemetryMs = 0L
        lastCmd6RxMs = 0L
        val name = _uiState.value.connectedName.ifBlank { "AOHI Charger" }
        _uiState.update {
            it.copy(
                connState = ConnState.CONNECTED,
                statusMessage = "Đã kết nối: $name",
                syncBadge = "Đang đồng bộ"
            )
        }
        if (_uiState.value.backgroundLiveBarEnabled) {
            pushLiveForegroundNotification(_uiState.value)
        }
        sendFrame(1)
        sendFrame(4)
        sendFrame(2)
        sendFrame(3)
    }

    // MARK: - Protocol Handling
    private fun handleParsedFrame(cmd: Int, payload: ByteArray, status: Int = 0) {
        val now = System.currentTimeMillis()
        rxTimestamps.addLast(now)
        while (rxTimestamps.isNotEmpty() && now - rxTimestamps.first() > 5000L) {
            rxTimestamps.removeFirst()
        }
        val hz = rxTimestamps.size / 5.0
        _uiState.update { it.copy(rxCount = it.rxCount + 1, updateRateHz = hz) }

        when (cmd) {
            1 -> {
                val t = AohiProtocol.parseTlvRaw(payload)
                val model = AohiProtocol.toAscii(t[2])
                val fw = AohiProtocol.toAscii(t[3])
                _uiState.update { st ->
                    val newProf = when {
                        model.contains("C025", true) -> ChargerProfile.C025
                        model.contains("310", true) -> ChargerProfile.P310
                        model.contains("P017", true) -> ChargerProfile.P017
                        model.contains("100", true) -> ChargerProfile.P100
                        model.contains("C024", true) -> ChargerProfile.C024
                        else -> st.profile
                    }
                    st.copy(
                        profile = newProf,
                        deviceInfo = st.deviceInfo.copy(
                            chip = AohiProtocol.toAscii(t[1]),
                            model = model,
                            firmware = fw,
                            serial = AohiProtocol.toAscii(t[4]),
                            mac = AohiProtocol.toMac(t[5])
                        )
                    )
                }
                appendLog(false, cmd, payload, "$model FW $fw")
            }
            2 -> {
                val t = AohiProtocol.parseTlvRaw(payload)
                val plat = AohiProtocol.toAscii(t[1])
                val proto = AohiProtocol.toAscii(t[3])
                _uiState.update { st ->
                    st.copy(
                        deviceInfo = st.deviceInfo.copy(
                            platform = plat,
                            hwRev = AohiProtocol.toAscii(t[2]),
                            protoVer = proto
                        )
                    )
                }
                appendLog(false, cmd, payload, "$plat v$proto")
            }
            3 -> {
                val t = AohiProtocol.parseTlvRaw(payload)
                val fws = t.mapValues { AohiProtocol.toAscii(it.value) }
                _uiState.update { st ->
                    val prof = if (t.containsKey(4) && st.profile.ports.size < 4) ChargerProfile.C025 else st.profile
                    st.copy(profile = prof, deviceInfo = st.deviceInfo.copy(portFws = fws))
                }
                appendLog(false, cmd, payload, "MCU ${fws.size} cổng")
            }
            4 -> {
                pollInFlight = false
                val delta = AohiProtocol.parseTlvUint(payload)
                _uiState.update { st ->
                    val prof = if ((delta.containsKey(0x15) || delta.containsKey(0x19)) && st.profile.ports.size < 4) ChargerProfile.C025 else st.profile
                    st.copy(profile = prof, registers = st.registers + delta)
                }
                applyTelemetrySnapshot(now)
                appendLog(false, cmd, payload, if (delta.isEmpty()) "không đổi" else "${delta.size} trường")
            }
            5 -> {
                _uiState.update { it.copy(pendingPortSwitch = null) }
                when (status) {
                    0 -> appendLog(false, cmd, payload, "ACK CMD 5 OK")
                    0x01 -> {
                        appendLog(false, cmd, payload, "CMD 5 none (0x01)")
                        showToast("Củ sạc phản hồi không thay đổi / none (0x01).")
                    }
                    0x05 -> {
                        appendLog(false, cmd, payload, "ERR 0x05 Quá nhiệt")
                        showToast("Củ sạc báo quá nhiệt phần cứng (status=0x05)!")
                        addPdEvent("NHIỆT", "Phần cứng từ chối lệnh do quá nhiệt (0x05)", "bad")
                    }
                    0x02 -> {
                        appendLog(false, cmd, payload, "ERR 0x02 Không hỗ trợ")
                        showToast("Lệnh này không được hỗ trợ trên mẫu củ sạc hiện tại (0x02).")
                    }
                    else -> {
                        appendLog(false, cmd, payload, "ERR status=0x%02X".format(status))
                        showToast("Củ sạc phản hồi lỗi phần cứng (0x%02X)".format(status))
                    }
                }
                if (_uiState.value.connState == ConnState.CONNECTED && !_uiState.value.otaBusy) requestTelemetry(force = true)
            }
            6 -> {
                lastCmd6RxMs = now
                if (_uiState.value.connState == ConnState.CONNECTED && !_uiState.value.otaBusy) {
                    _uiState.update { it.copy(syncBadge = if (it.ecoMode) "Eco · cmd=6" else "Tức thì · cmd=6") }
                    if (payload.size >= 3) {
                        val delta = AohiProtocol.parseTlvUint(payload)
                        if (delta.isNotEmpty()) {
                            _uiState.update { st ->
                                val prof = if ((delta.containsKey(0x15) || delta.containsKey(0x19)) && st.profile.ports.size < 4) ChargerProfile.C025 else st.profile
                                st.copy(profile = prof, registers = st.registers + delta)
                            }
                            applyTelemetrySnapshot(now)
                        } else {
                            requestTelemetry(force = false)
                        }
                    } else {
                        requestTelemetry(force = false)
                    }
                }
            }
            7, 8, 9 -> {
                appendLog(isTx = false, cmd = cmd, payload = payload, note = "OTA 0x0$cmd st=$status")
                if (otaWaitCmd == cmd) {
                    otaWaitStatus = status
                    otaWaitPayload = payload
                    otaWaitCmd = -1
                    otaWaitLatch?.countDown()
                }
            }
            10 -> {
                appendLog(false, cmd, payload, "Factory Reset st=$status")
                if (status == 0) {
                    showToast("Củ sạc đã khôi phục cài đặt gốc (CMD 0x0A)!")
                    addPdEvent("RESET", "Đã khôi phục cài đặt gốc phần cứng (CMD 0x0A)", "warn")
                    if (_uiState.value.connState == ConnState.CONNECTED) {
                        mainHandler.postDelayed({ requestTelemetry(force = true) }, 400L)
                    }
                } else {
                    showToast("Khôi phục gốc thất bại (status=0x%02X)".format(status))
                }
            }
            else -> appendLog(false, cmd, payload, "khung khác")
        }
    }

    private fun applyTelemetrySnapshot(now: Long) {
        val dtSec = if (lastTelemetryMs > 0L) min(5.0, max(0.0, (now - lastTelemetryMs) / 1000.0)) else 0.0
        lastTelemetryMs = now

        val st = _uiState.value
        val prof = st.profile
        val regs = st.registers
        val cutDelayMs = max(1, st.cutoffDelayMinutes) * 60_000L

        val newPorts = st.ports.toMutableMap()
        val newEnabled = st.portEnabled.toMutableMap()
        val newTargetPct = st.portTargetPct.toMutableMap()
        var sumW = 0.0
        var sumA = 0.0
        var activeCount = 0

        val actionsToTrigger = mutableListOf<() -> Unit>()

        for (p in prof.ports) {
            val mV = regs[p.vTag(prof)] ?: 0L
            val mA = regs[p.iTag(prof)] ?: 0L
            val pRaw = regs[p.pTag(prof)]
            val stFlag = regs[p.stTag(prof)]
            if (stFlag == 1L) newEnabled[p] = true

            val w = (pRaw ?: 0L) / 10.0
            val v = mV / 1000.0
            val a = mA / 1000.0
            sumW += w
            sumA += a

            val status = when {
                w > 0.5 -> { activeCount++; PortStatus.CHARGING }
                stFlag == 1L || mV > 1000L -> PortStatus.ATTACHED
                else -> PortStatus.EMPTY
            }

            var r = newPorts[p] ?: PortReading(p)
            val proto = if (pRaw == null) "–" else AohiProtocol.detectProtocol(p, mV, mA, w)
            val newVRing = if (status == PortStatus.CHARGING && v > 1.0) {
                (r.voltageRing + v).takeLast(25)
            } else r.voltageRing

            if (status == PortStatus.CHARGING && v > 1.0 && st.benchRunningSlot != null && st.benchPort == p) {
                benchSamples.add(Triple(w, v, a))
            }

            val isPortOn = newEnabled[p] ?: true
            val portDisplayName = st.portLabels[p]?.takeIf { it.isNotBlank() } ?: p.label

            // Unplug Watchdog
            if (st.unplugAlertEnabled && isPortOn && r.prevW >= 10.0 && w < 0.5 && now - lastManualControlMs > 6000L) {
                val prevWVal = r.prevW
                actionsToTrigger.add {
                    val msg = "Cảnh báo: $portDisplayName rớt đột ngột từ %.1fW xuống 0W — kiểm tra lỏng cáp!".format(prevWVal)
                    showToast(msg)
                    sendNotification("Cảnh báo lỏng cáp $portDisplayName!", msg)
                }
            }

            val addWh = if (dtSec > 0 && status == PortStatus.CHARGING) (w * dtSec) / 3600.0 else 0.0
            val addMah = if (dtSec > 0 && status == PortStatus.CHARGING) (mA * dtSec) / 3600.0 else 0.0
            val addSec = if (dtSec > 0 && status == PortStatus.CHARGING) dtSec else 0.0
            val updatedWh = r.energyWh + addWh

            // Target % Auto Cut-off
            val tgt = newTargetPct[p] ?: 0
            if (isPortOn && tgt > 0 && updatedWh > 0.05) {
                val cap = max(5.0, st.portBatteryWh[p] ?: 72.0)
                val pctDone = (((updatedWh * 0.85) / cap) * 100.0).roundToInt()
                if (pctDone >= tgt) {
                    newTargetPct[p] = 0
                    prefs.edit().putInt("tgtpct_${p.code}", 0).apply()
                    actionsToTrigger.add {
                        saveCurrentSession("Đạt +$tgt% ${p.code}", p)
                        setPortPower(p, false, "Đã nạp đủ +$tgt% pin — tự ngắt nguồn $portDisplayName!")
                        sendNotification("Đạt mục tiêu +$tgt% ($portDisplayName)", "AOHI Monitor đã tự ngắt nguồn ${p.label} để bảo vệ pin.")
                    }
                }
            }

            // Near-full & Auto Cut-off (< 2W)
            var wasChg = r.wasCharging
            var lowSince = r.lowPowerSinceMs
            if (w > 5.0) {
                wasChg = true
                lowSince = 0L
            } else if (wasChg && w < 2.0 && isPortOn) {
                if (lowSince == 0L) lowSince = now
                if (now - lowSince >= cutDelayMs) {
                    wasChg = false
                    lowSince = 0L
                    if (st.portAutoCutoff[p] == true) {
                        actionsToTrigger.add {
                            saveCurrentSession("Auto Cut-off ${p.code}", p)
                            setPortPower(p, false, "Auto Cut-off: Đã tự ngắt nguồn $portDisplayName!")
                            sendNotification("Đã tự ngắt nguồn $portDisplayName", "Công suất < 2W sau ${st.cutoffDelayMinutes} phút nên ${p.label} đã được ngắt an toàn.")
                        }
                    } else if (st.notifyNearFull) {
                        actionsToTrigger.add {
                            val msg = "$portDisplayName có vẻ đã sạc gần đầy (%.1f W)".format(w)
                            showToast(msg)
                            sendNotification("Thiết bị sắp đầy pin", msg)
                        }
                    }
                }
            } else {
                lowSince = 0L
            }

            r = r.copy(
                voltageV = v,
                currentA = a,
                powerW = w,
                status = status,
                protocolBadge = proto,
                peakW = max(r.peakW, w),
                peakV = if (status == PortStatus.CHARGING) max(r.peakV, v) else r.peakV,
                peakA = if (status == PortStatus.CHARGING) max(r.peakA, a) else r.peakA,
                prevW = w,
                energyWh = updatedWh,
                chargeMah = r.chargeMah + addMah,
                activeSec = r.activeSec + addSec,
                sparkline = (r.sparkline + w).takeLast(60),
                voltageRing = newVRing,
                wasCharging = wasChg,
                lowPowerSinceMs = lowSince
            )
            newPorts[p] = r

            // Track PD protocol transitions per port
            val prevProto = lastPortProto[p]
            if (prevProto != null && prevProto != proto && proto != "–") {
                val pLbl = st.portLabels[p]?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                if (status == PortStatus.CHARGING) {
                    actionsToTrigger.add {
                        addPdEvent("PD", "${p.code}$pLbl: $prevProto → $proto (%.1fW)".format(w), "ok")
                    }
                } else if (proto == "Trống" && prevProto != "Trống") {
                    actionsToTrigger.add {
                        addPdEvent("RÚT", "${p.code}$pLbl đã ngắt tải ($prevProto)", "info")
                    }
                }
            }
            if (proto != "–") lastPortProto[p] = proto
        }

        val whDelta = if (dtSec > 0) (sumW * dtSec) / 3600.0 else 0.0
        val newTotalWh = st.totalWh + whDelta
        val newActiveSec = st.activeSeconds + (if (dtSec > 0 && sumW > 0.5) dtSec else 0.0)
        val newPeakW = max(st.peakWatts, sumW)

        // Daily energy persistence (only real BLE sessions)
        var newDaily = st.dailyEnergy
        if (st.connState == ConnState.CONNECTED && whDelta > 0 && sumW > 0.5) {
            val k = dayKeyFmt.format(Date(now))
            val prev = newDaily[k] ?: DailyEnergyRecord(0.0, 0.0, 0.0)
            val updated = DailyEnergyRecord(
                wh = prev.wh + whDelta,
                peakW = max(prev.peakW, sumW),
                sec = prev.sec + dtSec
            )
            val mut = newDaily.toMutableMap()
            mut[k] = updated
            if (mut.size > 35) {
                mut.keys.sorted().take(mut.size - 35).forEach { mut.remove(it) }
            }
            newDaily = mut
            if (now - lastDailySaveMs > 10_000L) {
                lastDailySaveMs = now
                saveDailyEnergyToPrefs(newDaily)
            }
        }

        val rawTemp = regs[2]?.let { (it.toInt() and 0xFF).toByte().toInt() }
        val newTmpSpark = if (rawTemp != null) (st.tempSparkline + rawTemp.toDouble()).takeLast(40) else st.tempSparkline
        if (rawTemp != null && rawTemp >= st.hotThresholdC) {
            if (now - lastHeatAlertMs > 120_000L) {
                lastHeatAlertMs = now
                actionsToTrigger.add {
                    addPdEvent("NHIỆT", "Cảnh báo quá nhiệt: $rawTemp°C (ngưỡng ${st.hotThresholdC}°C)", "bad")
                    sendNotification("Cảnh báo nhiệt độ củ sạc", "Củ sạc AOHI đang ở $rawTemp °C (ngưỡng ${st.hotThresholdC} °C).")
                }
            }
            if (st.thermalAutoProtect && st.currentMode == ChargerMode.TURBO && now - lastThermalStepdownMs > 60_000L) {
                lastThermalStepdownMs = now
                actionsToTrigger.add {
                    switchMode(ChargerMode.SMART)
                    addPdEvent("BẢO VỆ", "Quá nhiệt $rawTemp°C — tự hạ Turbo → Smart", "warn")
                    showToast("Bảo vệ nhiệt ($rawTemp°C): Đã tự hạ Turbo → Smart Mode!")
                }
            }
        }

        // Power Cap / Wattage Budget Guard
        val capW = st.powerCapWatts
        val isOverCap = capW > 0 && sumW > capW.toDouble()
        if (isOverCap) {
            if (powerCapOverSinceMs == 0L) powerCapOverSinceMs = now
            if (now - powerCapOverSinceMs >= 4000L && now - lastPowerCapActionMs > 45_000L) {
                lastPowerCapActionMs = now
                actionsToTrigger.add {
                    addPdEvent("CAP", "Vượt giới hạn ${capW}W (đang %.1fW)".format(sumW), "warn")
                    sendNotification("Vượt giới hạn công suất ${capW}W", "Tổng công suất đang là %.1fW (vượt ngưỡng ${capW}W).".format(sumW))
                    if (st.currentMode == ChargerMode.TURBO) {
                        switchMode(ChargerMode.SMART)
                        showToast("Power Cap ${capW}W: Tự hạ Turbo → Smart Mode!")
                    } else {
                        showToast("Cảnh báo Power Cap: Đang dùng %.1fW > ${capW}W!".format(sumW))
                    }
                }
            }
        } else {
            powerCapOverSinceMs = 0L
        }

        val hasAny = prof.ports.any { regs.containsKey(it.vTag(prof)) }
        val newTotSpark = if (hasAny) (st.totalSparkline + sumW).takeLast(40) else st.totalSparkline
        val parsedMode = regs[1]?.toInt()?.let { ChargerMode.fromRaw(it) } ?: st.currentMode
        val newPendingMode = if (st.pendingMode == parsedMode) null else st.pendingMode
        if (st.currentMode != null && parsedMode != null && st.currentMode != parsedMode) {
            actionsToTrigger.add { addPdEvent("MODE", "Chuyển sang ${parsedMode.title}", "info") }
        }

        // Sync hardware per-port target wattage caps (Tags 0x06 / 0x0B / 0x10 / 0x18, u32 BE 0.1W)
        val newPortCaps = st.portCapWatts.toMutableMap()
        for (p in prof.ports) {
            val rawCap = regs[p.capTag(prof)]
            if (rawCap != null && rawCap > 0L) {
                newPortCaps[p] = rawCap / 10.0
            }
        }

        // Sync 2-in-1 / PowerBank built-in battery (Tag 0x13 total, 0x14 current, 0x12 mode)
        val batTot = regs[0x13] ?: 0L
        val batCur = regs[0x14]
        val newBatPct = if (batTot > 0L && batCur != null) {
            ((batCur.toDouble() / batTot.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        } else null
        val newBatMode = regs[0x12]?.toInt()
        val newScreenAwake = regs[0x1A]?.let { it == 1L } ?: st.chargerScreenAwake

        val newHistory = if (hasAny && (st.history.isEmpty() || now - st.history.last().timestampMs >= 450L)) {
            val sample = TelemetrySample(
                timestampMs = now,
                totalW = sumW,
                c1W = newPorts[PortId.C1]?.powerW ?: 0.0,
                c2W = newPorts[PortId.C2]?.powerW ?: 0.0,
                c3W = newPorts[PortId.C3]?.powerW ?: 0.0,
                aW = newPorts[PortId.A]?.powerW ?: 0.0,
                v1 = newPorts[PortId.C1]?.voltageV ?: 0.0, i1 = newPorts[PortId.C1]?.currentA ?: 0.0,
                v2 = newPorts[PortId.C2]?.voltageV ?: 0.0, i2 = newPorts[PortId.C2]?.currentA ?: 0.0,
                v3 = newPorts[PortId.C3]?.voltageV ?: 0.0, i3 = newPorts[PortId.C3]?.currentA ?: 0.0,
                va = newPorts[PortId.A]?.voltageV ?: 0.0, ia = newPorts[PortId.A]?.currentA ?: 0.0,
                tempC = rawTemp,
                mode = parsedMode
            )
            (st.history + sample).takeLast(3600)
        } else st.history

        _uiState.update {
            it.copy(
                ports = newPorts,
                portEnabled = newEnabled,
                portTargetPct = newTargetPct,
                portCapWatts = newPortCaps,
                builtInBatteryPct = newBatPct,
                builtInBatteryTotal = batTot,
                builtInBatteryCurrent = batCur ?: 0L,
                builtInBatteryMode = newBatMode,
                chargerScreenAwake = newScreenAwake,
                totalWatts = sumW,
                totalAmps = sumA,
                activePortCount = activeCount,
                peakWatts = newPeakW,
                totalWh = newTotalWh,
                activeSeconds = newActiveSec,
                temperatureC = rawTemp,
                currentMode = parsedMode,
                pendingMode = newPendingMode,
                powerCapExceeded = isOverCap,
                totalSparkline = newTotSpark,
                tempSparkline = newTmpSpark,
                dailyEnergy = newDaily,
                history = newHistory
            )
        }

        actionsToTrigger.forEach { it() }
    }

    // MARK: - User Actions
    fun selectPort(port: PortId) {
        _uiState.update { it.copy(selectedPort = port) }
    }

    fun switchMode(mode: ChargerMode) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked) { showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để đổi chế độ."); return }
        if (st.connState == ConnState.DEMO) {
            _uiState.update { it.copy(currentMode = mode, registers = it.registers + (1 to mode.rawValue.toLong())) }
            showToast("Xem thử: ${mode.title}")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước khi đổi chế độ.")
            return
        }
        _uiState.update { it.copy(pendingMode = mode) }
        sendFrame(5, byteArrayOf(0x01, 0x01, mode.rawValue.toByte()))
    }

    fun setPortPower(port: PortId, enabled: Boolean, customToast: String? = null) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked && !enabled && (customToast == null || (!customToast.startsWith("Auto Cut-off") && !customToast.startsWith("Đã nạp đủ") && !customToast.startsWith("Quy tắc")))) { showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để tắt cổng."); return }
        val stTag = port.stTag(st.profile)
        if (st.connState == ConnState.DEMO) {
            val regs = st.registers.toMutableMap()
            if (!enabled) {
                regs[port.vTag(st.profile)] = 0L
                regs[port.iTag(st.profile)] = 0L
                regs[port.pTag(st.profile)] = 0L
                regs[stTag] = 0L
            } else {
                regs[stTag] = 1L
            }
            _uiState.update { it.copy(portEnabled = it.portEnabled + (port to enabled), registers = regs) }
            applyTelemetrySnapshot(System.currentTimeMillis())
            showToast(customToast ?: "Xem thử: Đã ${if (enabled) "bật" else "tắt"} nguồn ${port.label}")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước khi bật/tắt cổng.")
            return
        }
        _uiState.update { it.copy(portEnabled = it.portEnabled + (port to enabled), pendingPortSwitch = port) }
        sendFrame(5, byteArrayOf(stTag.toByte(), 0x01, if (enabled) 1 else 0))
        showToast(customToast ?: "Đang ${if (enabled) "bật" else "tắt"} ${port.label} (CMD 5 · 0x%02X=%d)".format(stTag, if (enabled) 1 else 0))
    }

    fun setAllPortsPower(enabled: Boolean) {
        lastManualControlMs = System.currentTimeMillis()
        val msg = if (enabled) "Đã gửi lệnh bật lại tất cả cổng!" else "Đã gửi lệnh tắt khẩn cấp tất cả cổng!"
        for (p in _uiState.value.profile.ports) {
            setPortPower(p, enabled, msg)
        }
    }

    fun applyPreset(preset: ChargingPreset) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked) { showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để chạy kịch bản."); return }
        val canSend = st.connState == ConnState.DEMO || (st.connState == ConnState.CONNECTED && txChar != null)
        when (preset) {
            ChargingPreset.DAY -> {
                setEcoMode(false)
                if (canSend) {
                    switchMode(ChargerMode.TURBO)
                    st.profile.ports.forEach { setPortPower(it, true, "Kịch bản Ban ngày: Turbo Mode · Bật tất cả cổng!") }
                } else showToast("Hãy kết nối với củ sạc hoặc bật Xem thử trước.")
            }
            ChargingPreset.NIGHT -> {
                setEcoMode(true)
                val map = st.portAutoCutoff.toMutableMap()
                st.profile.ports.forEach { p ->
                    map[p] = true
                    prefs.edit().putBoolean("autocut_${p.code}", true).apply()
                }
                _uiState.update { it.copy(portAutoCutoff = map) }
                if (canSend) switchMode(ChargerMode.SMART)
                showToast("Kịch bản Qua đêm: Smart Mode · Tự ngắt đầy pin & Eco!")
            }
            ChargingPreset.LAPTOP -> {
                setEcoMode(false)
                if (canSend) {
                    switchMode(ChargerMode.TURBO)
                    st.profile.ports.forEach { setPortPower(it, it == PortId.C1, "Kịch bản Ưu tiên C1: Turbo · Bật C1, tắt cổng phụ!") }
                } else showToast("Hãy kết nối với củ sạc hoặc bật Xem thử trước.")
            }
        }
    }

    fun sendCustomTlv(tag: Int, value: Int) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        val tHex = "%02X".format(tag and 0xFF)
        val vHex = "%02X".format(value and 0xFF)
        if (st.connState == ConnState.DEMO) {
            _uiState.update { it.copy(registers = it.registers + ((tag and 0xFF) to (value and 0xFF).toLong())) }
            appendLog(true, 5, byteArrayOf(tag.toByte(), 0x01, value.toByte()), "Demo 0x$tHex=$value")
            showToast("Xem thử: Đã gửi CMD 5 · 0x$tHex = 0x$vHex")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước khi gửi lệnh thử nghiệm.")
            return
        }
        sendFrame(5, byteArrayOf(tag.toByte(), 0x01, value.toByte()))
        showToast("Đã gửi CMD 5 · Tag 0x$tHex = $value — xem phản hồi trong nhật ký!")
    }

    fun setPortLabel(port: PortId, text: String) {
        val clean = text.take(28)
        prefs.edit().putString("port_name_${port.code}", clean).apply()
        _uiState.update { it.copy(portLabels = it.portLabels + (port to clean)) }
    }

    fun setPortAutoCutoff(port: PortId, enabled: Boolean) {
        prefs.edit().putBoolean("autocut_${port.code}", enabled).apply()
        _uiState.update { it.copy(portAutoCutoff = it.portAutoCutoff + (port to enabled)) }
        showToast(if (enabled) "Đã bật tự ngắt khi đầy cho ${port.label}" else "Đã tắt tự ngắt cho ${port.label}")
    }

    fun setPortTargetPercent(port: PortId, pct: Int) {
        prefs.edit().putInt("tgtpct_${port.code}", pct).apply()
        _uiState.update { it.copy(portTargetPct = it.portTargetPct + (port to pct)) }
        showToast(if (pct > 0) "Sẽ tự ngắt ${port.label} khi nạp đủ +$pct% pin" else "Đã tắt giới hạn nạp % cho ${port.label}")
    }

    fun setPortTimer(port: PortId, minutes: Int) {
        if (minutes <= 0) {
            _uiState.update { it.copy(portTimerEndMs = it.portTimerEndMs - port, portTimerMins = it.portTimerMins - port) }
            showToast("Đã hủy hẹn giờ ${port.label}")
        } else {
            val end = System.currentTimeMillis() + minutes * 60_000L
            _uiState.update {
                it.copy(
                    portTimerEndMs = it.portTimerEndMs + (port to end),
                    portTimerMins = it.portTimerMins + (port to minutes)
                )
            }
            val lbl = if (minutes >= 60) "${minutes / 60} giờ" else "$minutes phút"
            showToast("Hẹn giờ tự tắt ${port.label} sau $lbl")
        }
    }

    fun setPortBatteryWh(port: PortId, wh: Double) {
        prefs.edit().putFloat("batwh_${port.code}", wh.toFloat()).apply()
        _uiState.update { it.copy(portBatteryWh = it.portBatteryWh + (port to wh)) }
    }

    fun applyQuickDevice(preset: QuickDevicePreset, port: PortId) {
        setPortLabel(port, preset.name)
        setPortBatteryWh(port, preset.wh)
        val isLaptop = preset.name.contains("MacBook", true) || preset.name.contains("Laptop", true)
        val tgtPct = when {
            preset.name.contains("iPhone", true) || preset.name.contains("Android", true) || preset.name.contains("iPad", true) -> 80
            else -> 0
        }
        setPortAutoCutoff(port, !isLaptop)
        setPortTargetPercent(port, tgtPct)
        val note = if (tgtPct > 0) "Tự ngắt +${tgtPct}%" else if (!isLaptop) "Tự ngắt đầy" else "Sạc liên tục"
        showToast("Hồ sơ ${port.label} · ${preset.name}: ${preset.wh.toInt()}Wh · $note")
    }

    // MARK: - Settings Mutators
    fun setHotThreshold(c: Int) { prefs.edit().putInt("hot_c", c).apply(); _uiState.update { it.copy(hotThresholdC = c) } }
    fun setThermalAutoProtect(v: Boolean) { prefs.edit().putBoolean("tguard", v).apply(); _uiState.update { it.copy(thermalAutoProtect = v) } }
    fun setCutoffDelay(m: Int) { prefs.edit().putInt("cut_min", m).apply(); _uiState.update { it.copy(cutoffDelayMinutes = m) } }
    fun setKwhPrice(vnd: Int) { prefs.edit().putInt("kwh_vnd", vnd).apply(); _uiState.update { it.copy(kwhPriceVnd = vnd) } }
    fun setNotifyNearFull(v: Boolean) { prefs.edit().putBoolean("notify_full", v).apply(); _uiState.update { it.copy(notifyNearFull = v) } }
    fun setUnplugAlert(v: Boolean) { prefs.edit().putBoolean("unplug_alert", v).apply(); _uiState.update { it.copy(unplugAlertEnabled = v) } }
    fun setEcoMode(v: Boolean) { prefs.edit().putBoolean("eco_mode", v).apply(); _uiState.update { it.copy(ecoMode = v) } }
    fun setKeepAwake(v: Boolean) { prefs.edit().putBoolean("keep_awake", v).apply(); _uiState.update { it.copy(keepScreenAwake = v) } }
    fun setDeskTheme(t: DeskTheme) { prefs.edit().putString("desk_theme", t.key).apply(); _uiState.update { it.copy(deskTheme = t) } }
    fun setShowDeskMode(show: Boolean) {
        if (!show) lastUserInteractionMs = System.currentTimeMillis()
        _uiState.update { it.copy(showDeskMode = show) }
    }
    fun onUserInteraction() { lastUserInteractionMs = System.currentTimeMillis() }

    fun setBackgroundLiveBar(enabled: Boolean) {
        prefs.edit().putBoolean("bg_live_bar", enabled).apply()
        _uiState.update { it.copy(backgroundLiveBarEnabled = enabled) }
        if (!enabled) {
            AohiForegroundService.stop(getApplication())
        } else if (_uiState.value.connState == ConnState.CONNECTED) {
            pushLiveForegroundNotification(_uiState.value)
        }
    }

    fun setAutoConnect(enabled: Boolean) {
        prefs.edit().putBoolean("auto_connect", enabled).apply()
        _uiState.update { it.copy(autoConnectEnabled = enabled) }
    }

    fun setAutoStandbySec(sec: Int) {
        prefs.edit().putInt("auto_standby_sec", sec).apply()
        lastUserInteractionMs = System.currentTimeMillis()
        _uiState.update { it.copy(autoStandbySec = sec) }
        showToast(if (sec > 0) "Tự bật màn hình chờ StandBy sau ${sec}s không chạm" else "Đã tắt tự động vào màn hình chờ")
    }

    fun setPowerCapWatts(capW: Int) {
        prefs.edit().putInt("power_cap_w", capW).apply()
        powerCapOverSinceMs = 0L
        _uiState.update { it.copy(powerCapWatts = capW, powerCapExceeded = false) }
        showToast(if (capW > 0) "Giới hạn công suất tổng: ${capW}W (tự hạ Turbo nếu vượt)" else "Đã tắt giới hạn công suất tổng")
    }

    fun setQuietHours(enabled: Boolean) {
        prefs.edit().putBoolean("quiet_hours", enabled).apply()
        _uiState.update { it.copy(quietHoursEnabled = enabled) }
        showToast(if (enabled) "Đã bật Giờ yên lặng ban đêm (22:00–07:00)" else "Đã tắt Giờ yên lặng ban đêm")
    }

    fun setLanguage(lang: String) {
        val clean = if (lang == "en") "en" else "vi"
        prefs.edit().putString("app_lang", clean).apply()
        _uiState.update { it.copy(language = clean) }
        showToast(if (clean == "en") "Switched interface to English" else "Đã chuyển giao diện sang Tiếng Việt")
    }

    fun setTelegramConfig(token: String, chatId: String) {
        val t = token.trim()
        val c = chatId.trim()
        prefs.edit().putString("tg_token", t).putString("tg_chat_id", c).apply()
        _uiState.update { it.copy(telegramBotToken = t, telegramChatId = c) }
    }

    fun setWebhookUrl(url: String) {
        val u = url.trim()
        prefs.edit().putString("webhook_url", u).apply()
        _uiState.update { it.copy(webhookUrl = u) }
    }

    fun setWebhookPushEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("webhook_en", enabled).apply()
        _uiState.update { it.copy(webhookPushEnabled = enabled) }
        showToast(if (enabled) "Đã bật đẩy cảnh báo Telegram / Webhook" else "Đã tắt đẩy cảnh báo Telegram / Webhook")
    }

    fun sendTestWebhookAlert() {
        val st = _uiState.value
        if (st.telegramBotToken.isBlank() && st.webhookUrl.isBlank()) {
            showToast(st.tr("Hãy nhập Telegram Bot Token + Chat ID hoặc Webhook URL trước.", "Enter Telegram Bot Token + Chat ID or a Webhook URL first."))
            return
        }
        val body = "%.1fW · %.2f Wh · %s".format(
            st.totalWatts,
            st.totalWh,
            st.temperatureC?.let { "${it}°C" } ?: "--°C"
        )
        dispatchExternalAlert(
            title = "AOHI Monitor Test (${st.profile.code})",
            body = "Kết nối thử nghiệm thành công! $body",
            eventTag = "test",
            force = true
        )
    }

    private fun dispatchExternalAlert(title: String, body: String, eventTag: String, force: Boolean = false) {
        val st = _uiState.value
        if (!force && !st.webhookPushEnabled) return
        val tgToken = st.telegramBotToken.trim()
        val tgChat = st.telegramChatId.trim()
        val whUrl = st.webhookUrl.trim()
        if (tgToken.isBlank() && whUrl.isBlank()) return

        viewModelScope.launch {
            val results = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                if (tgToken.isNotBlank() && tgChat.isNotBlank()) {
                    try {
                        val payload = JSONObject().apply {
                            put("chat_id", tgChat)
                            put("text", "⚡ $title\n$body")
                        }.toString()
                        val code = postJson("https://api.telegram.org/bot$tgToken/sendMessage", payload)
                        results.add(if (code in 200..299) "Telegram OK ($code)" else "Telegram HTTP $code")
                    } catch (e: Exception) {
                        results.add("Telegram lỗi: ${e.javaClass.simpleName}")
                    }
                }
                if (whUrl.startsWith("http://") || whUrl.startsWith("https://")) {
                    try {
                        val portsObj = JSONObject()
                        st.profile.ports.forEach { p ->
                            val r = st.ports[p]
                            portsObj.put(p.code, JSONObject().apply {
                                put("v", r?.voltageV ?: 0.0)
                                put("a", r?.currentA ?: 0.0)
                                put("w", r?.powerW ?: 0.0)
                                put("wh", r?.energyWh ?: 0.0)
                            })
                        }
                        val payload = JSONObject().apply {
                            put("app", "AOHI Monitor")
                            put("version", "7.4.0")
                            put("event", eventTag)
                            put("title", title)
                            put("body", body)
                            put("model", st.profile.code)
                            put("totalWatts", st.totalWatts)
                            put("totalWh", st.totalWh)
                            put("tempC", st.temperatureC ?: JSONObject.NULL)
                            put("ports", portsObj)
                            put("timestamp", System.currentTimeMillis())
                        }.toString()
                        val code = postJson(whUrl, payload)
                        results.add(if (code in 200..299) "Webhook OK ($code)" else "Webhook HTTP $code")
                    } catch (e: Exception) {
                        results.add("Webhook lỗi: ${e.javaClass.simpleName}")
                    }
                }
            }
            if (results.isNotEmpty()) {
                val summary = results.joinToString(" · ")
                _uiState.update { it.copy(lastWebhookStatus = "${csvTimeFmt.format(Date())} · $summary") }
                if (force) showToast(summary)
            }
        }
    }

    private fun postJson(urlStr: String, jsonBody: String): Int {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7000
            readTimeout = 7000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        return try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }

    fun addPdEvent(tag: String, message: String, severity: String = "info") {
        val entry = PdEventEntry(
            id = ++eventSeq,
            timeText = csvTimeFmt.format(Date()),
            tag = tag,
            message = message,
            severity = severity
        )
        _uiState.update { it.copy(pdEvents = (listOf(entry) + it.pdEvents).take(60)) }
    }

    fun clearPdEvents() {
        _uiState.update { it.copy(pdEvents = emptyList()) }
        showToast("Đã xóa nhật ký sự kiện PD.")
    }

    private fun syncLiveBridgeAndWidget(st: AohiUiState, force: Boolean) {
        val ctx = getApplication<Application>()
        val isConn = st.connState == ConnState.CONNECTED
        val isDemo = st.connState == ConnState.DEMO
        AohiLiveBridge.isConnected = isConn
        AohiLiveBridge.isDemo = isDemo
        AohiLiveBridge.totalWatts = st.totalWatts
        AohiLiveBridge.maxWatts = st.profile.maxWatts
        AohiLiveBridge.tempC = st.temperatureC
        AohiLiveBridge.titleText = st.profile.title.uppercase()
        AohiLiveBridge.statusText = when (st.connState) {
            ConnState.CONNECTED -> st.currentMode?.title ?: "Đã nối"
            ConnState.DEMO -> "Xem thử"
            ConnState.CONNECTING -> "Đang nối…"
            ConnState.SCANNING -> "Đang quét…"
            ConnState.IDLE -> "Chưa nối"
        }
        val activePortsStr = st.profile.ports.mapNotNull { p ->
            val r = st.ports[p]
            if (r != null && r.powerW > 0.5) "${p.code} %.0fW".format(r.powerW) else null
        }.joinToString(" · ")
        AohiLiveBridge.portsSummary = when {
            activePortsStr.isNotEmpty() -> "$activePortsStr · %.2f Wh".format(st.totalWh)
            isConn || isDemo -> "Đang chờ tải · %.2f Wh".format(st.totalWh)
            else -> "Chạm để mở AOHI Monitor"
        }
        AohiLiveBridge.anyPortEnabled = st.profile.ports.any { st.portEnabled[it] != false }
        if (force || isConn || isDemo) {
            AohiWidgetProvider.refreshAll(ctx)
            AohiQuickTileService.requestRefresh(ctx)
        }
    }

    // MARK: - Full JSON Backup & Restore
    fun exportBackupJson(): String {
        val st = _uiState.value
        val root = JSONObject()
        root.put("app", "AOHI Monitor")
        root.put("version", "4.0.0")
        root.put("exportedAt", System.currentTimeMillis())

        val settings = JSONObject().apply {
            put("hotThresholdC", st.hotThresholdC)
            put("thermalAutoProtect", st.thermalAutoProtect)
            put("cutoffDelayMinutes", st.cutoffDelayMinutes)
            put("kwhPriceVnd", st.kwhPriceVnd)
            put("notifyNearFull", st.notifyNearFull)
            put("unplugAlertEnabled", st.unplugAlertEnabled)
            put("ecoMode", st.ecoMode)
            put("keepScreenAwake", st.keepScreenAwake)
            put("autoStandbySec", st.autoStandbySec)
            put("autoConnectEnabled", st.autoConnectEnabled)
            put("backgroundLiveBarEnabled", st.backgroundLiveBarEnabled)
            put("powerCapWatts", st.powerCapWatts)
            put("quietHoursEnabled", st.quietHoursEnabled)
            put("deskTheme", st.deskTheme.key)
        }
        root.put("settings", settings)

        val portNames = JSONObject()
        val portBatWh = JSONObject()
        PortId.entries.forEach { p ->
            portNames.put(p.code, st.portLabels[p] ?: "")
            portBatWh.put(p.code, st.portBatteryWh[p] ?: 72.0)
        }
        root.put("portLabels", portNames)
        root.put("portBatteryWh", portBatWh)
        root.put("dailyEnergy", JSONObject(prefs.getString("daily_energy", "{}") ?: "{}"))
        root.put("savedSessions", JSONArray(prefs.getString("saved_sessions", "[]") ?: "[]"))
        root.put("clockSchedules", JSONArray(prefs.getString("clock_schedules", "[]") ?: "[]"))
        root.put("savedChargers", JSONArray(prefs.getString("saved_chargers", "[]") ?: "[]"))
        return root.toString(2)
    }

    fun importBackupJson(raw: String): Boolean {
        return try {
            val root = JSONObject(raw)
            val ed = prefs.edit()
            root.optJSONObject("settings")?.let { s ->
                if (s.has("hotThresholdC")) ed.putInt("hot_c", s.optInt("hotThresholdC", 60))
                if (s.has("thermalAutoProtect")) ed.putBoolean("tguard", s.optBoolean("thermalAutoProtect", true))
                if (s.has("cutoffDelayMinutes")) ed.putInt("cut_min", s.optInt("cutoffDelayMinutes", 5))
                if (s.has("kwhPriceVnd")) ed.putInt("kwh_vnd", s.optInt("kwhPriceVnd", 3000))
                if (s.has("notifyNearFull")) ed.putBoolean("notify_full", s.optBoolean("notifyNearFull", true))
                if (s.has("unplugAlertEnabled")) ed.putBoolean("unplug_alert", s.optBoolean("unplugAlertEnabled", true))
                if (s.has("ecoMode")) ed.putBoolean("eco_mode", s.optBoolean("ecoMode", false))
                if (s.has("keepScreenAwake")) ed.putBoolean("keep_awake", s.optBoolean("keepScreenAwake", true))
                if (s.has("autoStandbySec")) ed.putInt("auto_standby_sec", s.optInt("autoStandbySec", 0))
                if (s.has("autoConnectEnabled")) ed.putBoolean("auto_connect", s.optBoolean("autoConnectEnabled", true))
                if (s.has("backgroundLiveBarEnabled")) ed.putBoolean("bg_live_bar", s.optBoolean("backgroundLiveBarEnabled", true))
                if (s.has("powerCapWatts")) ed.putInt("power_cap_w", s.optInt("powerCapWatts", 0))
                if (s.has("quietHoursEnabled")) ed.putBoolean("quiet_hours", s.optBoolean("quietHoursEnabled", false))
                if (s.has("deskTheme")) ed.putString("desk_theme", s.optString("deskTheme", "gold"))
            }
            root.optJSONObject("portLabels")?.let { pl ->
                PortId.entries.forEach { p -> if (pl.has(p.code)) ed.putString("port_name_${p.code}", pl.optString(p.code, "")) }
            }
            root.optJSONObject("portBatteryWh")?.let { pb ->
                PortId.entries.forEach { p -> if (pb.has(p.code)) ed.putFloat("batwh_${p.code}", pb.optDouble(p.code, 72.0).toFloat()) }
            }
            root.optJSONObject("dailyEnergy")?.let { ed.putString("daily_energy", it.toString()) }
            root.optJSONArray("savedSessions")?.let { ed.putString("saved_sessions", it.toString()) }
            root.optJSONArray("clockSchedules")?.let { ed.putString("clock_schedules", it.toString()) }
            root.optJSONArray("savedChargers")?.let { ed.putString("saved_chargers", it.toString()) }
            ed.apply()

            val reloaded = loadInitialState()
            _uiState.update { cur ->
                cur.copy(
                    portLabels = reloaded.portLabels,
                    portBatteryWh = reloaded.portBatteryWh,
                    dailyEnergy = reloaded.dailyEnergy,
                    savedSessions = reloaded.savedSessions,
                    clockSchedules = reloaded.clockSchedules,
                    savedChargers = reloaded.savedChargers,
                    hotThresholdC = reloaded.hotThresholdC,
                    thermalAutoProtect = reloaded.thermalAutoProtect,
                    cutoffDelayMinutes = reloaded.cutoffDelayMinutes,
                    kwhPriceVnd = reloaded.kwhPriceVnd,
                    notifyNearFull = reloaded.notifyNearFull,
                    unplugAlertEnabled = reloaded.unplugAlertEnabled,
                    ecoMode = reloaded.ecoMode,
                    keepScreenAwake = reloaded.keepScreenAwake,
                    autoStandbySec = reloaded.autoStandbySec,
                    autoConnectEnabled = reloaded.autoConnectEnabled,
                    backgroundLiveBarEnabled = reloaded.backgroundLiveBarEnabled,
                    powerCapWatts = reloaded.powerCapWatts,
                    quietHoursEnabled = reloaded.quietHoursEnabled,
                    deskTheme = reloaded.deskTheme
                )
            }
            showToast("Khôi phục sao lưu JSON thành công!")
            true
        } catch (_: Exception) {
            showToast("File sao lưu JSON không hợp lệ.")
            false
        }
    }

    private fun pushLiveForegroundNotification(st: AohiUiState) {
        val pct = min(100, ((st.totalWatts / st.profile.maxWatts) * 100.0).roundToInt())
        val tempTxt = st.temperatureC?.let { " · ${it}°C" } ?: ""
        val modeTxt = st.currentMode?.title ?: st.profile.code
        val title = "⚡ %.1fW · %s%s".format(st.totalWatts, modeTxt, tempTxt)
        val activeStr = st.profile.ports.mapNotNull { p ->
            val r = st.ports[p]
            if (r != null && r.powerW > 0.5) "${p.code} %.0fW".format(r.powerW) else null
        }.joinToString(" · ")
        val body = if (activeStr.isNotEmpty()) {
            "$activeStr · %.2f Wh (%s)".format(st.totalWh, st.formattedCost(st.totalWh))
        } else {
            "Đang chờ tải · %.2f Wh · Giữ BLE chạy nền".format(st.totalWh)
        }
        AohiForegroundService.startOrUpdate(getApplication(), title, body, pct)
    }

    // MARK: - Clock Schedule CRUD
    fun addClockSchedule(hour: Int, minute: Int, portCode: String, turnOn: Boolean) {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val rule = ClockScheduleRule(
            id = UUID.randomUUID().toString(),
            enabled = true,
            hour = h,
            minute = m,
            portCode = portCode,
            turnOn = turnOn
        )
        val updated = (_uiState.value.clockSchedules + rule).sortedBy { it.hour * 60 + it.minute }
        saveClockSchedulesToPrefs(updated)
        _uiState.update { it.copy(clockSchedules = updated) }
        showToast("Đã thêm lịch ${rule.timeLabel}: ${rule.actionLabel} ${rule.portLabel}")
    }

    fun toggleClockSchedule(id: String, enabled: Boolean) {
        val updated = _uiState.value.clockSchedules.map {
            if (it.id == id) it.copy(enabled = enabled, lastFiredDay = "") else it
        }
        saveClockSchedulesToPrefs(updated)
        _uiState.update { it.copy(clockSchedules = updated) }
    }

    fun deleteClockSchedule(id: String) {
        val updated = _uiState.value.clockSchedules.filterNot { it.id == id }
        saveClockSchedulesToPrefs(updated)
        _uiState.update { it.copy(clockSchedules = updated) }
        showToast("Đã xóa lịch hẹn giờ.")
    }

    private fun saveClockSchedulesToPrefs(list: List<ClockScheduleRule>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(
                JSONObject().apply {
                    put("id", r.id); put("en", r.enabled); put("h", r.hour); put("m", r.minute)
                    put("p", r.portCode); put("on", r.turnOn); put("fired", r.lastFiredDay)
                }
            )
        }
        prefs.edit().putString("clock_schedules", arr.toString()).apply()
    }

    private fun loadClockSchedulesFromPrefs(): List<ClockScheduleRule> {
        val raw = prefs.getString("clock_schedules", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ClockScheduleRule(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    enabled = o.optBoolean("en", true),
                    hour = o.optInt("h", 0),
                    minute = o.optInt("m", 0),
                    portCode = o.optString("p", "ALL"),
                    turnOn = o.optBoolean("on", false),
                    lastFiredDay = o.optString("fired", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // MARK: - Session Curve & Analytics Report
    fun computeSessionReport(): SessionReportSummary {
        val st = _uiState.value
        val active = st.history.filter { it.totalW > 0.5 }
        if (active.isEmpty()) {
            return SessionReportSummary(0, 0.0, st.peakWatts, null, null, 0, 0, 0, "–", "Chưa có dữ liệu sạc")
        }
        val avgW = active.map { it.totalW }.average()
        val peakW = max(st.peakWatts, active.maxOfOrNull { it.totalW } ?: 0.0)
        val temps = active.mapNotNull { it.tempC }
        val avgTemp = if (temps.isNotEmpty()) temps.average() else null
        val maxTemp = temps.maxOrNull()

        val n = active.size.toDouble()
        val fastCount = active.count { it.totalW >= 15.0 }
        val medCount = active.count { it.totalW >= 3.0 && it.totalW < 15.0 }
        val fastPct = ((fastCount / n) * 100.0).roundToInt()
        val medPct = ((medCount / n) * 100.0).roundToInt()
        val tricklePct = max(0, 100 - fastPct - medPct)

        val (grade, note) = when {
            (maxTemp ?: 40) < 52 && avgW >= 30.0 -> "A+" to "Sạc nhanh cực mát & ổn định"
            (maxTemp ?: 40) < 58 && avgW >= 15.0 -> "A" to "Hiệu suất tốt, nhiệt độ an toàn"
            (maxTemp ?: 40) < 64 -> "B" to "Ổn định, củ sạc hơi ấm khi tải cao"
            else -> "C" to "Nhiệt độ cao — nên bật Bảo vệ nhiệt"
        }
        return SessionReportSummary(active.size, avgW, peakW, avgTemp, maxTemp, fastPct, medPct, tricklePct, grade, note)
    }

    fun buildShareableReportText(): String {
        val st = _uiState.value
        val rep = computeSessionReport()
        val model = st.deviceInfo.model.ifEmpty { st.profile.title }
        val mode = st.currentMode?.title ?: "–"
        val portsSummary = st.profile.ports.mapNotNull { p ->
            val r = st.ports[p]
            if (r != null && (r.peakW > 0.5 || r.energyWh > 0.01)) {
                val nm = st.portLabels[p]?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                "• ${p.label}$nm: đỉnh %.1fW · %.2f Wh · %s".format(r.peakW, r.energyWh, st.cableRating(p).first)
            } else null
        }.joinToString("\n")
        return buildString {
            appendLine("⚡ BÁO CÁO PHIÊN SẠC AOHI MONITOR")
            appendLine("Thiết bị: $model ($mode)")
            appendLine("Xếp hạng: ${rep.grade} — ${rep.gradeNote}")
            appendLine("────────────────────")
            appendLine("• Tổng năng lượng: %.2f Wh (%s)".format(st.totalWh, st.formattedCost(st.totalWh)))
            appendLine("• Công suất TB / Đỉnh: %.1f W / %.1f W".format(rep.avgWatts, rep.peakWatts))
            appendLine("• Thời gian sạc: ${AohiProtocol.formatDuration(st.activeSeconds)}")
            rep.maxTempC?.let { appendLine("• Nhiệt độ TB / Đỉnh: %.0f°C / %d°C".format(rep.avgTempC ?: it.toDouble(), it)) }
            appendLine("• Phân bổ: Sạc nhanh ${rep.fastPct}% · Trung bình ${rep.mediumPct}% · Nhỏ giọt ${rep.tricklePct}%")
            if (portsSummary.isNotEmpty()) {
                appendLine("────────────────────")
                appendLine(portsSummary)
            }
        }
    }

    fun resetSession() {
        lastTelemetryMs = 0L
        _uiState.update { st ->
            st.copy(
                peakWatts = 0.0,
                totalWh = 0.0,
                activeSeconds = 0.0,
                history = emptyList(),
                totalSparkline = emptyList(),
                tempSparkline = emptyList(),
                ports = PortId.entries.associateWith { PortReading(it) }
            )
        }
        showToast("Đã đặt lại số đo phiên.")
    }

    fun clearLogs() { _uiState.update { it.copy(frameLogs = emptyList()) } }

    // MARK: - Daily Energy Dashboard Helpers
    fun last7DaysBars(): List<DailyBarPoint> {
        val st = _uiState.value
        val cal = Calendar.getInstance()
        val list = mutableListOf<DailyBarPoint>()
        for (offset in 6 downTo 0) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val k = dayKeyFmt.format(c.time)
            var wh = st.dailyEnergy[k]?.wh ?: 0.0
            if (offset == 0 && st.connState == ConnState.DEMO && wh < st.totalWh) wh = st.totalWh
            list.add(DailyBarPoint(k, if (offset == 0) "Nay" else dayShortFmt.format(c.time), wh, offset == 0))
        }
        return list
    }

    fun last30DaysWh(): Double {
        val st = _uiState.value
        val cal = Calendar.getInstance()
        var sum = 0.0
        for (offset in 0 until 30) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val k = dayKeyFmt.format(c.time)
            var wh = st.dailyEnergy[k]?.wh ?: 0.0
            if (offset == 0 && st.connState == ConnState.DEMO && wh < st.totalWh) wh = st.totalWh
            sum += wh
        }
        return sum
    }

    fun clearDailyEnergy() {
        saveDailyEnergyToPrefs(emptyMap())
        _uiState.update { it.copy(dailyEnergy = emptyMap()) }
        showToast("Đã xóa thống kê điện năng theo ngày.")
    }

    // MARK: - Cable Benchmark A vs B (10s)
    fun setBenchPort(port: PortId) { _uiState.update { it.copy(benchPort = port) } }

    fun startCableBench(slot: String) {
        val st = _uiState.value
        if (st.connState != ConnState.CONNECTED && st.connState != ConnState.DEMO) {
            showToast("Hãy kết nối củ sạc hoặc bật Xem thử trước khi đo cáp.")
            return
        }
        benchSamples.clear()
        benchEndMs = System.currentTimeMillis() + 10_000L
        _uiState.update { it.copy(benchRunningSlot = slot, benchRemainingSec = 10) }
        showToast("Đang đo Cáp $slot trên ${st.benchPort.label} trong 10 giây…")
    }

    fun clearCableBench() {
        benchSamples.clear()
        benchEndMs = 0L
        _uiState.update { it.copy(benchRunningSlot = null, benchRemainingSec = 0, benchSlotA = null, benchSlotB = null) }
    }

    private fun finishCableBench() {
        val slot = _uiState.value.benchRunningSlot ?: return
        val portLbl = _uiState.value.benchPort.label
        benchEndMs = 0L
        if (benchSamples.isEmpty()) {
            _uiState.update { it.copy(benchRunningSlot = null, benchRemainingSec = 0) }
            showToast("Cổng $portLbl không có tải khi đo Cáp $slot!")
            return
        }
        val ws = benchSamples.map { it.first }
        val vs = benchSamples.map { it.second }
        val aVals = benchSamples.map { it.third }
        val avgW = ws.average()
        val peakW = ws.maxOrNull() ?: 0.0
        val peakV = vs.maxOrNull() ?: 0.0
        val peakA = aVals.maxOrNull() ?: 0.0
        val rippleV = (vs.maxOrNull() ?: 0.0) - (vs.minOrNull() ?: 0.0)
        val grade = when {
            peakV > 21.0 || peakW > 102.0 -> "EPR 240W"
            peakA >= 3.2 || peakW > 62.0 -> "E-Marker 5A"
            else -> "Cáp 3A"
        }
        val score = (min(75.0, avgW * 0.9) + max(0.0, 25.0 - rippleV * 80.0)).roundToInt().coerceIn(10, 100)
        val res = CableBenchResult(avgW, peakW, peakV, peakA, rippleV, grade, score, benchSamples.size)
        _uiState.update { st ->
            st.copy(
                benchRunningSlot = null,
                benchRemainingSec = 0,
                benchSlotA = if (slot == "A") res else st.benchSlotA,
                benchSlotB = if (slot == "B") res else st.benchSlotB
            )
        }
        showToast("Đo xong Cáp $slot: TB %.1fW · ΔV %.2fV (%d/100)".format(avgW, rippleV, score))
    }

    // MARK: - Sessions & CSV
    fun saveCurrentSession(reason: String = "Lưu thủ công", portFilter: PortId? = null) {
        val st = _uiState.value
        val wh = if (portFilter != null) (st.ports[portFilter]?.energyWh ?: 0.0) else st.totalWh
        val pk = if (portFilter != null) (st.ports[portFilter]?.peakW ?: 0.0) else st.peakWatts
        val dur = if (portFilter != null) (st.ports[portFilter]?.activeSec ?: 0.0) else st.activeSeconds
        if (wh < 0.01 && pk < 1.0) {
            showToast("Phiên hiện tại chưa có dữ liệu sạc để lưu.")
            return
        }
        val title = if (portFilter != null) {
            val lbl = st.portLabels[portFilter].orEmpty()
            if (lbl.isEmpty()) portFilter.label else "${portFilter.code} · $lbl"
        } else {
            val names = st.profile.ports.filter { (st.ports[it]?.energyWh ?: 0.0) > 0.01 }.map { p ->
                st.portLabels[p]?.takeIf { it.isNotBlank() } ?: p.code
            }
            if (names.isEmpty()) st.profile.code else names.joinToString(" + ")
        }
        val item = SavedSession(
            id = UUID.randomUUID().toString(),
            dateText = sessionFmt.format(Date()),
            title = title,
            reason = reason,
            energyWh = wh,
            peakW = pk,
            durationSec = dur.roundToInt(),
            costText = st.formattedCost(wh)
        )
        val updated = (listOf(item) + st.savedSessions).take(30)
        saveSessionsToPrefs(updated)
        _uiState.update { it.copy(savedSessions = updated) }
        showToast("Đã lưu phiên (%.2f Wh · đỉnh %.1fW)".format(wh, pk))
    }

    fun clearSavedSessions() {
        saveSessionsToPrefs(emptyList())
        _uiState.update { it.copy(savedSessions = emptyList()) }
        showToast("Đã xóa lịch sử các phiên sạc.")
    }

    fun buildCsv(): String {
        val st = _uiState.value
        val is4 = st.profile.ports.contains(PortId.C3)
        val sb = StringBuilder("\uFEFF")
        sb.appendLine(
            if (is4) "Thời gian,Chế độ,Nhiệt độ (°C),Tổng (W),C1 (V),C1 (A),C1 (W),C2 (V),C2 (A),C2 (W),C3 (V),C3 (A),C3 (W),A (V),A (A),A (W)"
            else "Thời gian,Chế độ,Nhiệt độ (°C),Tổng (W),C1 (V),C1 (A),C1 (W),C2 (V),C2 (A),C2 (W),A (V),A (A),A (W)"
        )
        for (r in st.history) {
            val t = csvTimeFmt.format(Date(r.timestampMs))
            val m = r.mode?.title ?: ""
            val tmp = r.tempC?.toString() ?: ""
            if (is4) {
                sb.appendLine(
                    "%s,%s,%s,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f".format(
                        Locale.US, t, m, tmp, r.totalW, r.v1, r.i1, r.c1W, r.v2, r.i2, r.c2W, r.v3, r.i3, r.c3W, r.va, r.ia, r.aW
                    )
                )
            } else {
                sb.appendLine(
                    "%s,%s,%s,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f".format(
                        Locale.US, t, m, tmp, r.totalW, r.v1, r.i1, r.c1W, r.v2, r.i2, r.c2W, r.va, r.ia, r.aW
                    )
                )
            }
        }
        return sb.toString()
    }

    // MARK: - Demo Mode (170W C024 & 240W C025)
    fun toggleDemo() {
        if (_uiState.value.connState == ConnState.DEMO) {
            stopDemo()
            _uiState.update {
                it.copy(
                    connState = ConnState.IDLE,
                    syncBadge = "Chưa nối",
                    updateRateHz = 0.0,
                    statusMessage = "Đã dừng chế độ xem thử."
                )
            }
            return
        }
        if (_uiState.value.connState == ConnState.CONNECTED) disconnect()
        startDemo(_uiState.value.demoProfile)
    }

    fun switchDemoProfile(prof: ChargerProfile) {
        _uiState.update {
            it.copy(
                demoProfile = prof,
                profile = prof,
                selectedPort = if (prof.ports.contains(it.selectedPort)) it.selectedPort else PortId.C1
            )
        }
        if (_uiState.value.connState == ConnState.DEMO) {
            stopDemo()
            startDemo(prof)
        }
    }

    private fun stopDemo() {
        demoJob?.cancel()
        demoJob = null
    }

    private fun startDemo(targetProfile: ChargerProfile) {
        fun encTlv(items: List<Pair<Int, ByteArray>>): ByteArray {
            val out = ArrayList<Byte>()
            for ((tag, v) in items) {
                out.add(tag.toByte())
                out.add(v.size.toByte())
                for (b in v) out.add(b)
            }
            return out.toByteArray()
        }
        fun u32(n: Long) = byteArrayOf(
            ((n ushr 24) and 0xFF).toByte(),
            ((n ushr 16) and 0xFF).toByte(),
            ((n ushr 8) and 0xFF).toByte(),
            (n and 0xFF).toByte()
        )

        parser.reset()
        lastTelemetryMs = 0L
        demoStep = 0
        _uiState.update {
            it.copy(
                profile = targetProfile,
                registers = emptyMap(),
                connState = ConnState.DEMO,
                syncBadge = "Mô phỏng ${targetProfile.code}",
                statusMessage = "Xem thử ${targetProfile.title} (${targetProfile.ports.size} cổng).",
                currentMode = ChargerMode.SMART
            )
        }

        val is240 = targetProfile == ChargerProfile.C025
        parser.push(
            AohiProtocol.buildFrame(
                0, 1, encTlv(
                    listOf(
                        1 to "INJOINIC".toByteArray(),
                        2 to (if (is240) "AOC-C025" else "AOC-C024").toByteArray(),
                        3 to (if (is240) "0.1.2" else "1.0.12").toByteArray(),
                        4 to (if (is240) "C70933732292" else "C7090502F833").toByteArray(),
                        5 to if (is240) byteArrayOf(0xC7.toByte(), 0x09, 0x33, 0x73, 0x22, 0x92.toByte())
                        else byteArrayOf(0xC7.toByte(), 0x09, 0x05, 0x02, 0xF8.toByte(), 0x33)
                    )
                )
            )
        )
        parser.push(AohiProtocol.buildFrame(0, 2, encTlv(listOf(1 to "MISSION".toByteArray(), 2 to "00".toByteArray(), 3 to "0.2.1".toByteArray()))))
        val fwList = if (is240) listOf(1 to "0.4.0".toByteArray(), 2 to "0.2.7".toByteArray(), 3 to "0.1.3".toByteArray(), 4 to "0.2.2".toByteArray())
        else listOf(1 to "0.7.7".toByteArray(), 2 to "0.7.9".toByteArray(), 3 to "0.5.3".toByteArray())
        parser.push(AohiProtocol.buildFrame(0, 3, encTlv(fwList)))

        demoJob = viewModelScope.launch {
            while (isActive) {
                val st = _uiState.value
                val m = st.currentMode ?: ChargerMode.SMART
                val x = demoStep.toDouble()
                demoStep++
                val prof = st.profile
                val tlvs = mutableListOf<Pair<Int, ByteArray>>(1 to byteArrayOf(m.rawValue.toByte()))
                var pSum = 0L
                for (p in prof.ports) {
                    val on = st.portEnabled[p] ?: true
                    var mv = 0L
                    var ma = 0L
                    if (on) {
                        when (p) {
                            PortId.C1 -> {
                                mv = when {
                                    m == ChargerMode.CUSTOM -> 15150L
                                    m == ChargerMode.TURBO -> if (prof == ChargerProfile.C025) 28000L else 20020L
                                    else -> 11190L
                                }
                                ma = when (m) {
                                    ChargerMode.CUSTOM -> max(0L, 3005L + (sin(x / 3.0) * 28).toLong())
                                    ChargerMode.TURBO -> max(0L, 4780L + (sin(x / 2.5) * 140).toLong())
                                    ChargerMode.SMART -> max(0L, 4990L + (sin(x / 3.0) * 45).toLong())
                                }
                            }
                            PortId.C2 -> {
                                mv = if (m == ChargerMode.CUSTOM) 9020L else 15040L
                                ma = max(0L, 1830L + (cos(x / 2.5) * 75).toLong())
                            }
                            PortId.C3 -> {
                                mv = 9010L
                                ma = max(0L, 2150L + (sin(x / 2.0) * 80).toLong())
                            }
                            PortId.A -> {
                                mv = 5007L + (sin(x / 4.0) * 15).toLong()
                                ma = if (m == ChargerMode.TURBO) 1500L else 0L
                            }
                        }
                    }
                    val p10 = (mv * ma) / 100_000L
                    pSum += p10
                    tlvs.add(p.vTag(prof) to u32(mv))
                    tlvs.add(p.iTag(prof) to u32(ma))
                    tlvs.add(p.pTag(prof) to u32(p10))
                    tlvs.add(p.stTag(prof) to byteArrayOf(if (on) 1 else 0))
                }
                val temp = min(62, 28 + (pSum / 65).toInt() + sin(x / 10.0).toInt())
                tlvs.add(1, 2 to byteArrayOf(temp.toByte()))
                parser.push(AohiProtocol.buildFrame(0, 4, encTlv(tlvs)))
                delay(600L)
            }
        }
    }

    // MARK: - Persistence & Notifications
    private fun appendLog(isTx: Boolean, cmd: Int, payload: ByteArray, note: String) {
        val entry = FrameLogEntry(++logSeq, timeFmt.format(Date()), isTx, cmd, payload.size, AohiProtocol.toHex(payload), note)
        _uiState.update { it.copy(frameLogs = (listOf(entry) + it.frameLogs).take(30)) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(4000L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getApplication<Application>().getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val ch = NotificationChannel(NOTIF_CHANNEL_ID, "Cảnh báo AOHI Monitor", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
    }

    private fun sendNotification(title: String, body: String) {
        dispatchExternalAlert(title, body, "alert")
        if (_uiState.value.quietHoursEnabled) {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (h >= 22 || h < 7) return
        }
        val ctx = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val n = NotificationCompat.Builder(ctx, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() and 0x7FFFFFFF).toInt(), n)
    }

    private fun upsertChargerProfile(
        current: List<SavedChargerProfile>,
        address: String,
        defaultName: String,
        modelCode: String
    ): List<SavedChargerProfile> {
        val existing = current.firstOrNull { it.address == address }
        val updatedItem = SavedChargerProfile(
            address = address,
            defaultName = defaultName,
            nickname = existing?.nickname ?: "",
            modelCode = modelCode
        )
        return (listOf(updatedItem) + current.filterNot { it.address == address }).take(10)
    }

    private fun saveChargersToPrefs(list: List<SavedChargerProfile>) {
        val arr = JSONArray()
        for (c in list) {
            arr.put(
                JSONObject().apply {
                    put("addr", c.address); put("name", c.defaultName)
                    put("nick", c.nickname); put("model", c.modelCode)
                }
            )
        }
        prefs.edit().putString("saved_chargers", arr.toString()).apply()
    }

    private fun loadSavedChargersFromPrefs(): List<SavedChargerProfile> {
        val raw = prefs.getString("saved_chargers", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SavedChargerProfile(
                    address = o.optString("addr"),
                    defaultName = o.optString("name", "AOHI Charger"),
                    nickname = o.optString("nick", ""),
                    modelCode = o.optString("model", "AOC-C024")
                )
            }.filter { it.address.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveSessionsToPrefs(list: List<SavedSession>) {
        val arr = JSONArray()
        for (s in list) {
            arr.put(
                JSONObject().apply {
                    put("id", s.id); put("date", s.dateText); put("title", s.title); put("reason", s.reason)
                    put("wh", s.energyWh); put("pk", s.peakW); put("dur", s.durationSec); put("cost", s.costText)
                }
            )
        }
        prefs.edit().putString("saved_sessions", arr.toString()).apply()
    }

    private fun loadSessionsFromPrefs(): List<SavedSession> {
        val raw = prefs.getString("saved_sessions", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SavedSession(
                    o.optString("id", UUID.randomUUID().toString()),
                    o.optString("date"), o.optString("title"), o.optString("reason"),
                    o.optDouble("wh"), o.optDouble("pk"), o.optInt("dur"), o.optString("cost")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveDailyEnergyToPrefs(map: Map<String, DailyEnergyRecord>) {
        val root = JSONObject()
        for ((k, v) in map) {
            root.put(k, JSONObject().apply { put("wh", v.wh); put("pk", v.peakW); put("sec", v.sec) })
        }
        prefs.edit().putString("daily_energy", root.toString()).apply()
    }

    private fun loadDailyEnergyFromPrefs(): Map<String, DailyEnergyRecord> {
        val raw = prefs.getString("daily_energy", null) ?: return emptyMap()
        return try {
            val root = JSONObject(raw)
            val out = LinkedHashMap<String, DailyEnergyRecord>()
            val it = root.keys()
            while (it.hasNext()) {
                val k = it.next()
                val o = root.getJSONObject(k)
                out[k] = DailyEnergyRecord(o.optDouble("wh"), o.optDouble("pk"), o.optDouble("sec"))
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    // MARK: - v7.0.0 Pro Features (Safety Lock, Voice TTS, Markers, Rules, PNG Report)
    fun toggleSafetyLock() {
        val next = !_uiState.value.safetyLocked
        prefs.edit().putBoolean("safety_lock", next).apply()
        _uiState.update { it.copy(safetyLocked = next) }
        showToast(if (next) "Đã bật Khóa an toàn (chống chạm nhầm tắt cổng)." else "Đã mở Khóa an toàn.")
    }

    fun setVoiceAlertsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("voice_tts", enabled).apply()
        _uiState.update { it.copy(voiceAlertsEnabled = enabled) }
        if (enabled) ensureTtsInitialized()
        showToast(if (enabled) "Đã bật đọc thông báo giọng nói tiếng Việt." else "Đã tắt giọng nói.")
    }

    private fun voiceProfileDisplayLabel(profile: String): String = when (profile) {
        "google_hd" -> "Chị Google HD (Mạng · Tự nhiên)"
        "male_warm" -> "Nam Trầm (Ấm · Đĩnh đạc)"
        "female_north" -> "Nữ Miền Bắc (Sáng · Rõ)"
        "female_soft" -> "Nữ Dịu Nhẹ (Êm · Chậm rãi)"
        else -> "Giọng hệ thống tùy chọn"
    }

    fun selectVoiceProfile(profile: String) {
        prefs.edit().putString("voice_profile", profile).apply()
        _uiState.update { it.copy(voiceProfile = profile, activeVoiceLabel = voiceProfileDisplayLabel(profile)) }
        applyBestTtsVoice()
        speakAlert("Xin chào, đây là giọng đọc mới của bộ sạc A O H I.", force = true)
    }

    fun setVoiceRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.25f)
        prefs.edit().putFloat("voice_rate", clamped).apply()
        _uiState.update { it.copy(voiceRate = clamped) }
        try { tts?.setSpeechRate(clamped) } catch (_: Exception) {}
    }

    fun selectViVoice(voiceName: String) {
        prefs.edit().putString("voice_name", voiceName).putString("voice_profile", "custom").apply()
        _uiState.update { it.copy(voiceName = voiceName, voiceProfile = "custom") }
        applyBestTtsVoice()
        speakAlert("Xin chào, đây là giọng đọc mới của bộ sạc A O H I.", force = true)
    }

    fun openAndroidTtsSettings(context: Context) {
        try {
            val intent = Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(installIntent)
            } catch (_: Exception) {
                showToast("Hãy vào Cài đặt máy → Chuyển văn bản thành giọng nói → chọn Google Tiếng Việt.")
            }
        }
    }

    private fun isGoogleTtsInstalled(): Boolean {
        return try {
            getApplication<Application>().packageManager.getPackageInfo("com.google.android.tts", 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizeViSpeech(text: String): String {
        var s = text
        s = s.replace(Regex("AOHI\\s*Monitor", RegexOption.IGNORE_CASE), "Bộ sạc A O H I")
        s = s.replace(Regex("\\bAOHI\\b", RegexOption.IGNORE_CASE), "A O H I")
        s = s.replace(Regex("\\bUSB-C([123])\\b", RegexOption.IGNORE_CASE), "cổng C $1")
        s = s.replace(Regex("\\bUSB-A\\b", RegexOption.IGNORE_CASE), "cổng U S B A")
        s = s.replace(Regex("\\bC([123])\\b"), "cổng C $1")
        s = s.replace(Regex("(\\d+(?:[.,]\\d+)?)\\s*°\\s*C\\b", RegexOption.IGNORE_CASE), "$1 độ Xê")
        s = s.replace(Regex("(\\d+(?:[.,]\\d+)?)\\s*Wh\\b", RegexOption.IGNORE_CASE), "$1 oát giờ")
        s = s.replace(Regex("(\\d+(?:[.,]\\d+)?)\\s*W\\b", RegexOption.IGNORE_CASE), "$1 oát")
        s = s.replace(Regex("(\\d+(?:[.,]\\d+)?)\\s*%"), "$1 phần trăm")
        s = s.replace("→", " sang ").replace("≥", " từ ").replace("≤", " tối đa ").replace("<", " dưới ").replace(">", " trên ")
        s = s.replace(Regex("\\bSmart\\s*Mode\\b", RegexOption.IGNORE_CASE), "chế độ Thông minh")
        s = s.replace(Regex("\\bTurbo\\s*Mode\\b", RegexOption.IGNORE_CASE), "chế độ Tăng tốc")
        s = s.replace(Regex("\\bCustom\\s*Mode\\b", RegexOption.IGNORE_CASE), "chế độ Tùy chỉnh")
        s = s.replace(Regex("\\bSmart\\b", RegexOption.IGNORE_CASE), "Thông minh")
        s = s.replace(Regex("\\bTurbo\\b", RegexOption.IGNORE_CASE), "Tăng tốc")
        s = s.replace(Regex("\\bAuto\\s*Cut-?off\\b", RegexOption.IGNORE_CASE), "tự ngắt nguồn")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun rankAndroidViVoice(v: Voice, profile: String): Int {
        val nm = v.name.lowercase(Locale.US)
        var sc = v.quality
        if (v.locale.country.equals("VN", true)) sc += 80
        // Strongly prefer Google Neural (-network) studio voices over robotic -local voices
        if (v.isNetworkConnectionRequired || nm.contains("network")) sc += 160
        if (nm.contains("neural") || nm.contains("natural") || nm.contains("hd")) sc += 100
        when (profile) {
            "male_warm" -> {
                if (nm.contains("vid")) sc += 260
                else if (nm.contains("vif")) sc += 210
                else if (nm.contains("male") || nm.contains("nam")) sc += 180
            }
            "female_soft" -> {
                if (nm.contains("vie")) sc += 260
                else if (nm.contains("gft")) sc += 210
                else if (nm.contains("vic")) sc += 170
            }
            else -> {
                if (nm.contains("vic")) sc += 260
                else if (nm.contains("vie")) sc += 220
                else if (nm.contains("gft")) sc += 180
            }
        }
        if (nm.contains("espeak") || nm.contains("compact")) sc -= 200
        return sc
    }

    private fun friendlyViVoiceLabel(v: Voice, index: Int): String {
        val nm = v.name.lowercase(Locale.US)
        val kind = when {
            nm.contains("vid") -> "Nam Bắc"
            nm.contains("vif") -> "Nam Trẻ"
            nm.contains("vic") -> "Nữ Bắc"
            nm.contains("vie") -> "Nữ Dịu"
            nm.contains("gft") -> "Nữ Chuẩn"
            else -> "Việt ${index + 1}"
        }
        val tag = if (v.isNetworkConnectionRequired || nm.contains("network")) "HD" else "Offline"
        return "$kind ($tag)"
    }

    private fun applyBestTtsVoice() {
        val engine = tts ?: return
        if (!ttsReady) return
        val st = _uiState.value
        try {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            val profile = st.voiceProfile
            val baseRate = st.voiceRate.coerceIn(0.75f, 1.25f)
            val effRate = when (profile) {
                "male_warm" -> (baseRate - 0.04f).coerceIn(0.75f, 1.25f)
                "female_soft" -> (baseRate - 0.06f).coerceIn(0.75f, 1.25f)
                else -> baseRate
            }
            val effPitch = when (profile) {
                "male_warm" -> 0.90f
                "female_north" -> 1.04f
                "female_soft" -> 1.09f
                else -> 1.0f
            }
            engine.setPitch(effPitch)
            engine.setSpeechRate(effRate)

            val viLocale = Locale("vi", "VN")
            val allVoices = engine.voices?.toList().orEmpty()
            val viVoices = allVoices.filter { v ->
                v.locale.language.equals("vi", true) &&
                    !v.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }.sortedByDescending { rankAndroidViVoice(it, profile) }

            val labeled = viVoices.take(6).mapIndexed { idx, v -> v.name to friendlyViVoiceLabel(v, idx) }

            if (st.isEn) {
                engine.language = Locale.US
                _uiState.update { it.copy(availableViVoices = labeled) }
                return
            }

            val chosen = if (profile == "custom" && st.voiceName.isNotBlank()) {
                viVoices.firstOrNull { it.name == st.voiceName } ?: viVoices.firstOrNull()
            } else {
                viVoices.firstOrNull()
            }
            if (chosen != null) {
                engine.voice = chosen
                val lbl = if (profile == "custom") {
                    labeled.firstOrNull { it.first == chosen.name }?.second ?: chosen.name
                } else {
                    voiceProfileDisplayLabel(profile)
                }
                _uiState.update { it.copy(availableViVoices = labeled, activeVoiceLabel = lbl) }
            } else {
                engine.setLanguage(viLocale)
                _uiState.update { it.copy(availableViVoices = labeled, activeVoiceLabel = voiceProfileDisplayLabel(profile)) }
            }
        } catch (_: Exception) {}
    }

    fun ensureTtsInitialized(onReady: (() -> Unit)? = null) {
        if (tts != null && ttsReady) {
            applyBestTtsVoice()
            onReady?.invoke()
            return
        }
        try {
            val ctx = getApplication<Application>()
            val initListener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    mainHandler.post {
                        applyBestTtsVoice()
                        onReady?.invoke()
                    }
                } else if (isGoogleTtsInstalled()) {
                    try {
                        tts = TextToSpeech(ctx) { fallbackSt ->
                            ttsReady = (fallbackSt == TextToSpeech.SUCCESS)
                            if (ttsReady) {
                                mainHandler.post {
                                    applyBestTtsVoice()
                                    onReady?.invoke()
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
            tts = if (isGoogleTtsInstalled()) {
                TextToSpeech(ctx, initListener, "com.google.android.tts")
            } else {
                TextToSpeech(ctx, initListener)
            }
        } catch (_: Exception) {}
    }

    private fun speakWithAndroidTts(spoken: String) {
        ensureTtsInitialized {
            try {
                applyBestTtsVoice()
                tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "aohi_tts")
            } catch (_: Exception) {}
        }
    }

    fun speakAlert(text: String, force: Boolean = false) {
        val st = _uiState.value
        if (!force && !st.voiceAlertsEnabled) return
        if (!force && st.quietHoursEnabled) {
            val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (hr >= 22 || hr < 7) return
        }
        val spoken = if (st.isEn) text else normalizeViSpeech(text)

        if (!st.isEn && st.voiceProfile == "google_hd") {
            val rate = st.voiceRate.coerceIn(0.8f, 1.25f)
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val q = java.net.URLEncoder.encode(spoken.take(180), "UTF-8")
                    val conn = java.net.URL("https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=vi&q=$q")
                        .openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 3000
                    conn.readTimeout = 3500
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    val code = conn.responseCode
                    val bytes = if (code == 200) conn.inputStream.use { it.readBytes() } else ByteArray(0)
                    conn.disconnect()
                    if (code == 200 && bytes.size > 512) {
                        val outFile = java.io.File(getApplication<Application>().cacheDir, "aohi_tts_vi.mp3")
                        outFile.writeBytes(bytes)
                        mainHandler.post {
                            try {
                                tts?.stop()
                                voicePlayer?.stop()
                                voicePlayer?.release()
                                val mp = android.media.MediaPlayer()
                                mp.setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build()
                                )
                                mp.setDataSource(outFile.absolutePath)
                                mp.prepare()
                                try { mp.playbackParams = mp.playbackParams.setSpeed(rate) } catch (_: Exception) {}
                                mp.setOnCompletionListener { p -> try { p.release() } catch (_: Exception) {}; if (voicePlayer === p) voicePlayer = null }
                                voicePlayer = mp
                                mp.start()
                            } catch (_: Exception) {
                                speakWithAndroidTts(spoken)
                            }
                        }
                    } else {
                        mainHandler.post { speakWithAndroidTts(spoken) }
                    }
                } catch (_: Exception) {
                    mainHandler.post { speakWithAndroidTts(spoken) }
                }
            }
            return
        }

        try { voicePlayer?.stop(); voicePlayer?.release(); voicePlayer = null } catch (_: Exception) {}
        speakWithAndroidTts(spoken)
    }

    fun addChartMarker(label: String) {
        val clean = label.trim().take(22)
        if (clean.isEmpty()) return
        val ts = _uiState.value.history.lastOrNull()?.timestampMs ?: System.currentTimeMillis()
        _uiState.update { it.copy(chartMarkers = (it.chartMarkers + (ts to clean)).takeLast(40)) }
        showToast("Đã gắn mốc \"$clean\" lên biểu đồ.")
    }

    fun addAutoRule(cond: String, threshold: Int, action: String) {
        val next = _uiState.value.autoRules + AutoRule(cond = cond, threshold = threshold, action = action)
        saveAutoRulesToPrefs(next)
        _uiState.update { it.copy(autoRules = next) }
        showToast("Đã thêm quy tắc tự động!")
    }

    fun deleteAutoRule(id: String) {
        val next = _uiState.value.autoRules.filterNot { it.id == id }
        saveAutoRulesToPrefs(next)
        _uiState.update { it.copy(autoRules = next) }
    }

    private fun evaluateAutoRules() {
        val st = _uiState.value
        if (!st.hasAnyTelemetry || st.autoRules.isEmpty()) return
        val now = System.currentTimeMillis()
        val c1W = st.ports[PortId.C1]?.powerW ?: 0.0
        for (r in st.autoRules) {
            if (now - (ruleLastFireMs[r.id] ?: 0L) < 60_000L) continue
            val hit = when (r.cond) {
                "temp_gte" -> (st.temperatureC ?: -1) >= r.threshold
                "tot_gte" -> st.totalWatts >= r.threshold
                "tot_lt" -> st.activeSeconds > 10.0 && st.totalWatts > 0.1 && st.totalWatts < r.threshold
                "c1_gte" -> c1W >= r.threshold
                else -> false
            }
            if (!hit) continue
            ruleLastFireMs[r.id] = now
            val msg = "Quy tắc: ${r.summary}"
            when (r.action) {
                "smart" -> switchMode(ChargerMode.SMART)
                "turbo" -> switchMode(ChargerMode.TURBO)
                "off_c2" -> setPortPower(PortId.C2, false, msg)
                "alloff" -> st.profile.ports.forEach { setPortPower(it, false, msg) }
            }
            showToast(msg)
            speakAlert(msg)
            dispatchExternalAlert("AOHI Automation Rule", msg, "rule")
        }
    }

    fun shareReportPng(context: android.content.Context) {
        try {
            val st = _uiState.value
            val rep = computeSessionReport()
            val bmp = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)

            // Obsidian background + card
            canvas.drawColor(0xFF090A0D.toInt())
            p.color = 0xFF121419.toInt()
            canvas.drawRoundRect(RectF(42f, 42f, 858f, 1158f), 36f, 36f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = 0x1AFFFFFF
            canvas.drawRoundRect(RectF(42f, 42f, 858f, 1158f), 36f, 36f, p)

            p.style = Paint.Style.FILL
            p.color = 0xFFE8B54C.toInt(); p.textSize = 28f; p.isFakeBoldText = true
            canvas.drawText("AOHI MONITOR PRO", 88f, 120f, p)
            p.color = 0xFF9FA7B8.toInt(); p.textSize = 20f; p.isFakeBoldText = false
            canvas.drawText("${st.profile.title} · v7.0.0", 88f, 156f, p)

            // Grade badge
            p.color = 0x2434D399
            canvas.drawRoundRect(RectF(700f, 88f, 810f, 160f), 20f, 20f, p)
            p.color = 0xFF34D399.toInt(); p.textSize = 36f; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER
            canvas.drawText(rep.grade, 755f, 136f, p)
            p.textAlign = Paint.Align.LEFT

            // Peak watts
            p.color = 0xFF9FA7B8.toInt(); p.textSize = 18f; p.isFakeBoldText = true
            canvas.drawText("CÔNG SUẤT ĐỈNH PHIÊN", 88f, 240f, p)
            p.color = 0xFFFFFFFF.toInt(); p.textSize = 98f; p.isFakeBoldText = false
            val peakTxt = "%.1f W".format(st.peakWatts)
            canvas.drawText(peakTxt, 88f, 348f, p)

            // 3 KPI tiles
            val kpis = listOf(
                "ĐIỆN NĂNG" to "%.2f Wh".format(st.totalWh),
                "CHI PHÍ" to st.formattedCost(st.totalWh),
                "ĐỈNH NHIỆT" to (rep.maxTempC?.let { "$it °C" } ?: "--°C")
            )
            kpis.forEachIndexed { i, (lbl, vl) ->
                val x = 88f + i * 246f
                p.color = 0xFF181B22.toInt()
                canvas.drawRoundRect(RectF(x, 404f, x + 228f, 518f), 20f, 20f, p)
                p.color = 0xFF9FA7B8.toInt(); p.textSize = 16f; p.isFakeBoldText = true
                canvas.drawText(lbl, x + 20f, 444f, p)
                p.color = 0xFFFFFFFF.toInt(); p.textSize = 28f; p.isFakeBoldText = true
                canvas.drawText(vl, x + 20f, 492f, p)
            }

            // Curve box
            p.color = 0xFF0D0F14.toInt()
            canvas.drawRoundRect(RectF(88f, 552f, 812f, 842f), 22f, 22f, p)
            p.color = 0xFF9FA7B8.toInt(); p.textSize = 16f
            canvas.drawText("ĐƯỜNG CONG CÔNG SUẤT", 114f, 592f, p)
            val pts = if (st.history.size >= 2) st.history.map { it.totalW } else listOf(0.0, st.peakWatts)
            val hi = max(20.0, pts.maxOrNull() ?: 20.0) * 1.15
            val path = android.graphics.Path()
            pts.forEachIndexed { idx, v ->
                val x = 114f + (idx.toFloat() / max(1, pts.size - 1).toFloat()) * 672f
                val y = 808f - ((v / hi).toFloat() * 190f)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0xFFE8B54C.toInt()
            canvas.drawPath(path, p)
            p.style = Paint.Style.FILL

            // Port summary
            p.color = 0xFF9FA7B8.toInt(); p.textSize = 18f; p.isFakeBoldText = true
            canvas.drawText("TỔNG KẾT CÁC CỔNG", 88f, 896f, p)
            st.profile.ports.forEachIndexed { idx, port ->
                val y = 948f + idx * 46f
                val r = st.ports[port]
                val nm = st.portLabels[port]?.ifBlank { port.label } ?: port.label
                p.color = 0xFFE8B54C.toInt(); p.textSize = 20f; p.isFakeBoldText = true
                canvas.drawText(port.code, 88f, y, p)
                p.color = 0xFFF3F5F8.toInt(); p.isFakeBoldText = false
                canvas.drawText(nm, 154f, y, p)
                p.color = 0xFF9FA7B8.toInt(); p.textAlign = Paint.Align.RIGHT
                canvas.drawText("Đỉnh %.1fW · %.2f Wh".format(r?.peakW ?: 0.0, r?.energyWh ?: 0.0), 812f, y, p)
                p.textAlign = Paint.Align.LEFT
            }

            val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = java.io.File(dir, "aohi-report-${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Chia sẻ ảnh báo cáo AOHI"))
        } catch (e: Exception) {
            showToast("Lỗi xuất ảnh PNG: ${e.message}")
        }
    }

    private fun saveAutoRulesToPrefs(rules: List<AutoRule>) {
        val arr = JSONArray()
        for (r in rules) {
            arr.put(JSONObject().apply {
                put("id", r.id); put("c", r.cond); put("v", r.threshold); put("a", r.action)
            })
        }
        prefs.edit().putString("auto_rules_v7", arr.toString()).apply()
    }

    private fun loadAutoRulesFromPrefs(): List<AutoRule> {
        val raw = prefs.getString("auto_rules_v7", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AutoRule(o.optString("id", UUID.randomUUID().toString()), o.optString("c"), o.optInt("v", 58), o.optString("a", "smart"))
            }
        } catch (_: Exception) { emptyList() }
    }


    // MARK: - v7.1.0 Charger Standby Image (190x190 GIF89a) & Tag 0x1A Keep Screen On
    fun setChargerScreenAwake(enabled: Boolean) {
        val st = _uiState.value
        val v = if (enabled) 1 else 0
        if (st.connState == ConnState.DEMO) {
            _uiState.update { it.copy(chargerScreenAwake = enabled, registers = it.registers + (0x1A to v.toLong())) }
            showToast("Demo: Màn hình củ sạc ${if (enabled) "luôn sáng" else "tự tắt chờ"}")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước.")
            return
        }
        _uiState.update { it.copy(chargerScreenAwake = enabled) }
        sendFrame(5, byteArrayOf(0x1A, 0x01, v.toByte()))
        showToast("Đã gửi lệnh giữ màn hình củ sạc: ${if (enabled) "BẬT" else "TẮT"} (Tag 0x1A)")
    }

    fun setOtaStudioOptions(brightnessPct: Int? = null, delayCs: Int? = null, paceMs: Long? = null) {
        _uiState.update {
            it.copy(
                otaBrightnessPct = brightnessPct ?: it.otaBrightnessPct,
                otaDelayCs = delayCs ?: it.otaDelayCs,
                otaPaceMs = paceMs ?: it.otaPaceMs
            )
        }
    }

    fun preparePresetStandby(kind: String, customText: String) {
        val st = _uiState.value
        val maxW = st.profile.maxWatts.toInt()
        val delayCs = st.otaDelayCs
        val bright = st.otaBrightnessPct
        Thread {
            try {
                val frames = GifStandbyEncoder.generateAnimatedPresetFrames(kind, customText, maxW, frameCount = 16)
                val gif = GifStandbyEncoder.encodeBitmapsToGif89a(frames, delayCs = delayCs, brightnessPct = bright)
                preparedGifBytes = gif
                val chunks = (gif.size + 4 + 127) / 128
                _uiState.update {
                    it.copy(
                        otaLabel = "Mẫu động ${kind.uppercase()} (16f)",
                        otaSizeBytes = gif.size,
                        otaProgress = 0f,
                        otaStatusText = "Sẵn sàng · %.1f KiB · %d gói (16f · %dms)".format(gif.size / 1024.0, chunks, delayCs * 10)
                    )
                }
                showToast("Đã tạo ảnh chờ động ${kind.uppercase()} (16 khung · %.1f KiB)".format(gif.size / 1024.0))
            } catch (e: Exception) {
                showToast("Lỗi tạo ảnh chờ: ${e.message}")
            }
        }.start()
    }

    fun sharePreparedGif(context: android.content.Context, ext: String) {
        val raw = preparedGifBytes
        if (raw == null || raw.isEmpty()) {
            showToast("Hãy chọn hoặc tạo ảnh chờ 190×190 trước.")
            return
        }
        try {
            val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
            val fname = "aohi-standby-190x190.$ext"
            val outFile = java.io.File(dir, fname)
            outFile.writeBytes(raw)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (ext == "gif") "image/gif" else "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fname)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Lưu / Chia sẻ $fname").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            showToast("Không xuất được file .$ext: ${e.message}")
        }
    }

    // MARK: - v7.2.0 / v7.4.0 Hardware Port Wattage Cap, Custom Presets, 2-in-1 Mode & Factory Reset
    fun setPortWattCap(port: PortId, watts: Double) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked) {
            showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để chỉnh công suất cổng.")
            return
        }
        val maxW = port.maxWatts(st.profile).toDouble()
        val clampedW = watts.coerceIn(5.0, maxW)
        val val10 = (clampedW * 10.0).roundToInt()
        val capTag = port.capTag(st.profile)
        val tagHex = "0x%02X".format(capTag)

        if (st.connState == ConnState.DEMO) {
            _uiState.update {
                it.copy(
                    currentMode = ChargerMode.CUSTOM,
                    portCapWatts = it.portCapWatts + (port to clampedW),
                    registers = it.registers + (1 to 3L) + (capTag to val10.toLong())
                )
            }
            showToast("Demo: Đã giới hạn ${port.label} tối đa ${clampedW.toInt()}W ($tagHex)")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước khi đặt giới hạn công suất.")
            return
        }
        val payload = byteArrayOf(
            0x01, 0x01, 0x03,
            capTag.toByte(), 0x04,
            ((val10 ushr 24) and 0xFF).toByte(),
            ((val10 ushr 16) and 0xFF).toByte(),
            ((val10 ushr 8) and 0xFF).toByte(),
            (val10 and 0xFF).toByte()
        )
        sendFrame(5, payload)
        _uiState.update {
            it.copy(
                pendingMode = ChargerMode.CUSTOM,
                portCapWatts = it.portCapWatts + (port to clampedW)
            )
        }
        addPdEvent("CUSTOM", "Đặt giới hạn ${port.label} = ${clampedW.toInt()}W ($tagHex)", "info")
        showToast("Đã gửi giới hạn ${port.label} = ${clampedW.toInt()}W (Custom Mode · $tagHex)")
    }

    fun applyCustomWattPreset(caps: Map<PortId, Double>, label: String) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked) {
            showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để áp dụng hồ sơ.")
            return
        }
        val outBytes = ArrayList<Byte>(32)
        outBytes.add(0x01); outBytes.add(0x01); outBytes.add(0x03)
        val newCaps = st.portCapWatts.toMutableMap()
        val newRegs = st.registers.toMutableMap()
        val summary = mutableListOf<String>()
        for (p in st.profile.ports) {
            val req = caps[p] ?: continue
            val clamped = req.coerceIn(5.0, p.maxWatts(st.profile).toDouble())
            val val10 = (clamped * 10.0).roundToInt()
            val capTag = p.capTag(st.profile)
            outBytes.add(capTag.toByte()); outBytes.add(0x04)
            outBytes.add(((val10 ushr 24) and 0xFF).toByte())
            outBytes.add(((val10 ushr 16) and 0xFF).toByte())
            outBytes.add(((val10 ushr 8) and 0xFF).toByte())
            outBytes.add((val10 and 0xFF).toByte())
            newCaps[p] = clamped
            newRegs[capTag] = val10.toLong()
            summary.add("${p.code}:${clamped.toInt()}W")
        }
        if (st.connState == ConnState.DEMO) {
            newRegs[1] = 3L
            _uiState.update { it.copy(currentMode = ChargerMode.CUSTOM, portCapWatts = newCaps, registers = newRegs) }
            showToast("Demo Custom [$label]: ${summary.joinToString(" · ")}")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước khi áp dụng hồ sơ.")
            return
        }
        sendFrame(5, outBytes.toByteArray())
        _uiState.update { it.copy(pendingMode = ChargerMode.CUSTOM, portCapWatts = newCaps) }
        addPdEvent("CUSTOM", "Hồ sơ $label: ${summary.joinToString(" · ")}", "info")
        showToast("Đã gửi hồ sơ [$label]: ${summary.joinToString(" · ")}")
    }

    fun saveCurrentCustomWattPreset() {
        val st = _uiState.value
        val obj = JSONObject()
        val summary = mutableListOf<String>()
        for (p in st.profile.ports) {
            val w = (st.portCapWatts[p] ?: p.maxWatts(st.profile).toDouble()).roundToInt()
            obj.put(p.code, w)
            summary.add("${p.code}:${w}W")
        }
        prefs.edit().putString("custom_watt_preset", obj.toString()).apply()
        _uiState.update { it.copy(hasSavedCustomPreset = true) }
        showToast("Đã lưu hồ sơ \"Của tôi\": ${summary.joinToString(" · ")}")
    }

    fun applySavedCustomWattPreset() {
        val raw = prefs.getString("custom_watt_preset", "") ?: ""
        if (raw.isBlank()) return
        try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<PortId, Double>()
            for (p in PortId.entries) {
                if (obj.has(p.code)) map[p] = obj.getDouble(p.code)
            }
            if (map.isNotEmpty()) applyCustomWattPreset(map, "Của tôi")
        } catch (_: Exception) {}
    }

    // MARK: - Cable Vault (Sổ đo & xếp hạng dây cáp)
    fun saveBenchCableToVault(slot: String, customName: String) {
        val st = _uiState.value
        val res = if (slot == "A") st.benchSlotA else st.benchSlotB
        if (res == null) {
            showToast("Hãy đo Cáp $slot (10s) trước khi lưu.")
            return
        }
        val cleanName = customName.trim().take(28).ifEmpty { "Cáp $slot (${sessionFmt.format(Date())})" }
        val rec = SavedCableRecord(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            avgW = res.avgW,
            peakW = res.peakW,
            rippleV = res.rippleV,
            grade = res.grade,
            score = res.score
        )
        val updated = (listOf(rec) + st.savedCables).take(20)
        saveSavedCablesToPrefs(updated)
        _uiState.update { it.copy(savedCables = updated) }
        showToast("Đã lưu \"$cleanName\" vào Sổ đo cáp (${res.score}/100)!")
    }

    fun deleteSavedCable(id: String) {
        val updated = _uiState.value.savedCables.filterNot { it.id == id }
        saveSavedCablesToPrefs(updated)
        _uiState.update { it.copy(savedCables = updated) }
    }

    private fun saveSavedCablesToPrefs(list: List<SavedCableRecord>) {
        val arr = JSONArray()
        for (c in list) {
            arr.put(JSONObject().apply {
                put("id", c.id); put("n", c.name); put("aw", c.avgW); put("pw", c.peakW)
                put("rv", c.rippleV); put("g", c.grade); put("s", c.score)
            })
        }
        prefs.edit().putString("cable_vault_v1", arr.toString()).apply()
    }

    private fun loadSavedCablesFromPrefs(): List<SavedCableRecord> {
        val raw = prefs.getString("cable_vault_v1", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SavedCableRecord(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("n", "Cáp USB-C"),
                    avgW = o.optDouble("aw", 0.0),
                    peakW = o.optDouble("pw", 0.0),
                    rippleV = o.optDouble("rv", 0.0),
                    grade = o.optString("g", "Cáp 3A"),
                    score = o.optInt("s", 50)
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    fun setPowerBankMode(mode: Int) {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked) {
            showToast("Đang bật Khóa an toàn — mở ổ khóa để đổi chế độ Pin/Sạc.")
            return
        }
        val m = if (mode == 0) 0 else 1
        if (st.connState == ConnState.DEMO) {
            _uiState.update { it.copy(builtInBatteryMode = m, registers = it.registers + (0x12 to m.toLong())) }
            showToast(if (m == 0) "Demo: Chế độ Pin dự phòng (0x12=0)" else "Demo: Chế độ Củ sạc (0x12=1)")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước.")
            return
        }
        sendFrame(5, byteArrayOf(0x12, 0x01, m.toByte()))
        showToast(if (m == 0) "Đã gửi chuyển chế độ Pin dự phòng (Tag 0x12=0)" else "Đã gửi chuyển chế độ Củ sạc (Tag 0x12=1)")
    }

    fun factoryResetCharger() {
        lastManualControlMs = System.currentTimeMillis()
        val st = _uiState.value
        if (st.safetyLocked) {
            showToast("Đang bật Khóa an toàn — mở ổ khóa để khôi phục gốc.")
            return
        }
        if (st.connState == ConnState.DEMO) {
            _uiState.update { it.copy(currentMode = ChargerMode.SMART, registers = it.registers + (1 to 2L)) }
            showToast("Demo: Đã gửi lệnh khôi phục gốc củ sạc (CMD 0x0A)!")
            return
        }
        if (st.connState != ConnState.CONNECTED || txChar == null) {
            showToast("Hãy kết nối với củ sạc trước khi khôi phục gốc.")
            return
        }
        sendFrame(10, ByteArray(0))
        showToast("Đã gửi lệnh khôi phục cài đặt gốc phần cứng (CMD 0x0A)…")
    }

    fun setSimpleUiMode(enabled: Boolean) {
        prefs.edit().putBoolean("simple_ui", enabled).apply()
        _uiState.update { it.copy(simpleUiMode = enabled) }
        showToast(if (enabled) "Đã chuyển sang Giao diện Đơn giản" else "Đã chuyển sang Giao diện Đầy đủ (Pro)")
    }

    fun prepareStandbyImageFromUri(context: android.content.Context, uri: Uri) {
        val bright = _uiState.value.otaBrightnessPct
        Thread {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Không đọc được file ảnh")
                val gif: ByteArray
                val lbl: String
                if (GifStandbyEncoder.isValid190Gif89a(raw) && bright == 0) {
                    gif = raw
                    lbl = "GIF/.bin chuẩn 190×190 (0xF7)"
                } else {
                    val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                        ?: throw IllegalStateException("Định dạng ảnh / .bin không hợp lệ")
                    gif = GifStandbyEncoder.encodeBitmapToGif89a(bmp, brightnessPct = bright)
                    lbl = "Ảnh đã chuẩn hóa 0xF7"
                }
                if (gif.size > GifStandbyEncoder.OTA_GIF_MAX_BYTES) {
                    throw IllegalStateException("Ảnh vượt quá giới hạn 1.5 MiB")
                }
                preparedGifBytes = gif
                val chunks = (gif.size + 4 + 127) / 128
                _uiState.update {
                    it.copy(
                        otaLabel = lbl,
                        otaSizeBytes = gif.size,
                        otaProgress = 0f,
                        otaStatusText = "$lbl · %.1f KiB · %d gói".format(gif.size / 1024.0, chunks)
                    )
                }
                showToast("Đã chuẩn bị $lbl (%.1f KiB)!".format(gif.size / 1024.0))
            } catch (e: Exception) {
                showToast("Lỗi chọn ảnh chờ: ${e.message}")
            }
        }.start()
    }

    fun cancelStandbyFlash() {
        otaCancelRequested = true
    }

    @SuppressLint("MissingPermission")
    private fun writeOtaFrameWithRetry(cmd: Int, payload: ByteArray): Boolean {
        val frame = AohiProtocol.buildFrame(seq++, cmd, payload)
        for (attempt in 0 until 3) {
            val gatt = activeGatt ?: return false
            val tx = txChar ?: return false
            val writeType = if ((tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            val ok = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(tx, frame, writeType) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    tx.writeType = writeType
                    @Suppress("DEPRECATION")
                    tx.value = frame
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(tx)
                }
            } catch (_: Exception) { false }
            if (ok) {
                _uiState.update { it.copy(txCount = it.txCount + 1) }
                return true
            }
            if (attempt < 2) Thread.sleep(500)
        }
        return false
    }

    fun flashStandbyGif(paceMs: Long = 22L) {
        val raw = preparedGifBytes
        if (raw == null || raw.isEmpty()) {
            showToast("Hãy chọn ảnh hoặc bấm Tạo mẫu ảnh chờ trước.")
            return
        }
        val st = _uiState.value
        if (st.otaBusy) return
        if (st.connState != ConnState.DEMO && (st.connState != ConnState.CONNECTED || txChar == null)) {
            showToast("Hãy kết nối với củ sạc (hoặc bật Demo để thử nghiệm).")
            return
        }
        if (st.connState == ConnState.CONNECTED && st.negotiatedMtu in 1..143) {
            showToast("Cảnh báo: ATT MTU (${st.negotiatedMtu}) < 144 byte — khối 141B có thể không truyền hết.")
        }

        otaCancelRequested = false
        _uiState.update { it.copy(otaBusy = true, otaProgress = 0.02f, otaStatusText = "Đang chuẩn bị nạp ảnh chờ…") }

        Thread {
            try {
                val csum = GifStandbyEncoder.computeGifChecksum32Le(raw)
                val sendData = ByteArray(raw.size + 4)
                raw.copyInto(sendData, 0)
                csum.copyInto(sendData, raw.size)
                val totalChunks = (sendData.size + 127) / 128

                if (st.connState == ConnState.DEMO) {
                    _uiState.update { it.copy(otaProgress = 0.08f, otaStatusText = "Demo: CMD 0x07 xóa Flash…") }
                    Thread.sleep(600)
                    val steps = min(24, totalChunks)
                    for (i in 1..steps) {
                        if (otaCancelRequested) throw IllegalStateException("Đã hủy")
                        val p = 0.08f + (i.toFloat() / steps) * 0.88f
                        _uiState.update { it.copy(otaProgress = p, otaStatusText = "Demo: Gửi gói ${(i * totalChunks) / steps}/$totalChunks…") }
                        Thread.sleep(55)
                    }
                    _uiState.update { it.copy(otaProgress = 1f, otaStatusText = "Demo hoàn tất! (${st.otaLabel})") }
                    showToast("Mô phỏng nạp ảnh chờ thành công!")
                    return@Thread
                }

                // Step 1: CMD 0x07 Begin (type=0x03, totalSize u32 LE)
                _uiState.update { it.copy(otaProgress = 0.04f, otaStatusText = "Bước 1/3: CMD 0x07 xóa Flash (tối đa 45s)…") }
                val startLatch = CountDownLatch(1)
                otaWaitCmd = 7; otaWaitLatch = startLatch; otaWaitStatus = -1
                if (!writeOtaFrameWithRetry(7, GifStandbyEncoder.buildStartPayload(sendData.size))) {
                    throw IllegalStateException("Lỗi ghi GATT CMD 0x07 (đã thử lại 3 lần)")
                }
                if (!startLatch.await(45, TimeUnit.SECONDS)) throw IllegalStateException("Quá hạn chờ CMD 0x07 (45s)")
                if (otaWaitStatus != 0) throw IllegalStateException("Củ sạc từ chối CMD 0x07 (st=$otaWaitStatus)")

                // Step 2: CMD 0x08 Stream 128B chunks with 16B zero padding & 3x 500ms retry
                var offset = 0
                var idx = 0
                while (offset < sendData.size) {
                    if (otaCancelRequested) throw IllegalStateException("Đã hủy bởi người dùng")
                    val end = min(sendData.size, offset + 128)
                    val chunk = sendData.copyOfRange(offset, end)
                    if (!writeOtaFrameWithRetry(8, GifStandbyEncoder.buildChunkPayload(offset, chunk))) {
                        throw IllegalStateException("Lỗi ghi GATT gói ${idx + 1}/$totalChunks sau 3 lần thử")
                    }
                    if (idx % 4 == 0 || end == sendData.size) {
                        val p = 0.06f + ((idx + 1).toFloat() / totalChunks.toFloat()) * 0.88f
                        _uiState.update { it.copy(otaProgress = p, otaStatusText = "Bước 2/3: Đang gửi ${idx + 1}/$totalChunks gói…") }
                    }
                    Thread.sleep(paceMs)
                    offset = end
                    idx++
                }

                // Step 3: Settle 500ms + CMD 0x09 Finish & Verify checksum
                _uiState.update { it.copy(otaProgress = 0.96f, otaStatusText = "Bước 3/3: CMD 0x09 kiểm tra checksum & lưu ảnh…") }
                Thread.sleep(500)
                val endLatch = CountDownLatch(1)
                otaWaitCmd = 9; otaWaitLatch = endLatch; otaWaitStatus = -1; otaWaitPayload = ByteArray(0)
                if (!writeOtaFrameWithRetry(9, ByteArray(0))) {
                    throw IllegalStateException("Lỗi ghi GATT CMD 0x09")
                }
                val endTimeoutSec = max(45L, (totalChunks * 80L / 1000L) + 45L)
                if (!endLatch.await(endTimeoutSec, TimeUnit.SECONDS)) throw IllegalStateException("Quá hạn chờ CMD 0x09")
                val okByte = if (otaWaitPayload.isNotEmpty()) (otaWaitPayload[0].toInt() and 0xFF) else 0
                if (otaWaitStatus != 0 || okByte != 1) {
                    throw IllegalStateException("Xác thực ảnh thất bại (st=$otaWaitStatus, code=$okByte)")
                }

                _uiState.update { it.copy(otaProgress = 1f, otaStatusText = "Đã đổi ảnh chờ thành công! (${it.otaLabel})") }
                showToast("Đổi ảnh chờ màn hình củ sạc thành công!")
                speakAlert("Đã đổi ảnh chờ màn hình củ sạc thành công.")
                addPdEvent("GIF", "Đã nạp ảnh chờ: ${st.otaLabel} (%.1f KiB)".format(raw.size / 1024.0), "ok")
            } catch (e: Exception) {
                _uiState.update { it.copy(otaProgress = 0f, otaStatusText = "Lỗi nạp ảnh: ${e.message}") }
                showToast("Lỗi nạp ảnh chờ: ${e.message}")
            } finally {
                otaWaitCmd = -1; otaWaitLatch = null; otaCancelRequested = false
                _uiState.update { it.copy(otaBusy = false) }
                if (_uiState.value.connState == ConnState.CONNECTED) {
                    mainHandler.postDelayed({ sendFrame(1); sendFrame(4) }, 300L)
                }
            }
        }.start()
    }

}
