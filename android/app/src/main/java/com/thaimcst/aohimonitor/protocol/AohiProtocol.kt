package com.thaimcst.aohimonitor.protocol

import android.bluetooth.BluetoothDevice
import androidx.compose.ui.graphics.Color
import java.util.UUID
import kotlin.math.abs

object AohiConstants {
    val SERVICE_UUID: UUID = UUID.fromString("0000ffff-0000-1000-8000-00805f9b34fb")
    val RX_CHAR_UUID: UUID = UUID.fromString("00001234-0000-1000-8000-00805f9b34fb")
    val TX_CHAR_UUID: UUID = UUID.fromString("07af27a5-9c22-11ea-9afe-02fcdc4e7412")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

enum class ChargerProfile(val code: String, val title: String, val maxWatts: Double, val ports: List<PortId>) {
    C024("C024", "170W Smart Charger", 170.0, listOf(PortId.C1, PortId.C2, PortId.A)),
    C025("C025", "240W Smart Charger", 240.0, listOf(PortId.C1, PortId.C2, PortId.C3, PortId.A)),
    P017("P017", "170W 2-in-1 Charger", 170.0, listOf(PortId.C1, PortId.C2, PortId.A)),
    P100("P100", "100W 2-in-1 Charger", 100.0, listOf(PortId.C1, PortId.C2, PortId.A)),
    P310("P310", "310W Smart Powerbank", 310.0, listOf(PortId.C1, PortId.C2, PortId.C3, PortId.A))
}

enum class ChargerMode(val rawValue: Int, val title: String, val subtitle: String) {
    TURBO(1, "Turbo Mode", "Ưu tiên tối đa"),
    SMART(2, "Smart Mode", "Tự cân bằng"),
    CUSTOM(3, "Custom Mode", "Tùy chỉnh");

    companion object {
        fun fromRaw(v: Int): ChargerMode? = entries.firstOrNull { it.rawValue == v }
    }
}

enum class ChargingPreset(val title: String, val subtitle: String) {
    DAY("Ban ngày", "Turbo · Bật hết"),
    NIGHT("Qua đêm", "Smart · Tự ngắt"),
    LAPTOP("Ưu tiên C1", "Turbo · Chỉ C1")
}

enum class DeskTheme(val key: String, val title: String) {
    GOLD("gold", "AOHI Gold"),
    GAUGE("gauge", "Tốc độ"),
    RED("red", "Đêm đỏ");

    companion object {
        fun fromKey(k: String?): DeskTheme = entries.firstOrNull { it.key == k } ?: GOLD
    }
}

enum class PortId(val code: String, val label: String, val isUsbA: Boolean, val color: Color) {
    C1("C1", "USB-C1", false, Color(0xFFE8B54C)),
    C2("C2", "USB-C2", false, Color(0xFF60A5FA)),
    C3("C3", "USB-C3", false, Color(0xFFF09362)),
    A("A", "USB-A", true, Color(0xFF34D399));

    // Verified hardware TLV mapping: C1=0x03..0x07, C2=0x08..0x0C, A1=0x0D..0x11, C3=0x15..0x19
    fun vTag(profile: ChargerProfile): Int = when (this) {
        C1 -> 0x03
        C2 -> 0x08
        A -> 0x0D
        C3 -> 0x15
    }

    fun iTag(profile: ChargerProfile): Int = vTag(profile) + 1
    fun pTag(profile: ChargerProfile): Int = vTag(profile) + 2
    fun capTag(profile: ChargerProfile): Int = vTag(profile) + 3
    fun stTag(profile: ChargerProfile): Int = vTag(profile) + 4

    fun maxWatts(profile: ChargerProfile): Int = when (this) {
        C1 -> if (profile == ChargerProfile.P100) 100 else 140
        C2 -> if (profile == ChargerProfile.C025 || profile == ChargerProfile.P310) 140 else 100
        C3 -> 100
        A -> if (profile == ChargerProfile.C025 || profile == ChargerProfile.P310) 30 else 22
    }

    // CMD 0x03 PD versions: 1=C1, 2=C2, 3=A1, 4=C3
    fun fwTag(profile: ChargerProfile): Int = when (this) {
        C1 -> 1
        C2 -> 2
        A -> 3
        C3 -> 4
    }
}

data class SavedCableRecord(
    val id: String,
    val name: String,
    val avgW: Double,
    val peakW: Double,
    val rippleV: Double,
    val grade: String,
    val score: Int
)

enum class PortStatus(val label: String) {
    EMPTY("Trống"),
    ATTACHED("Đã cắm · Chờ"),
    CHARGING("Đang sạc")
}

data class PortReading(
    val id: PortId,
    val voltageV: Double = 0.0,
    val currentA: Double = 0.0,
    val powerW: Double = 0.0,
    val status: PortStatus = PortStatus.EMPTY,
    val protocolBadge: String = "–",
    val peakW: Double = 0.0,
    val peakV: Double = 0.0,
    val peakA: Double = 0.0,
    val prevW: Double = 0.0,
    val energyWh: Double = 0.0,
    val chargeMah: Double = 0.0,
    val activeSec: Double = 0.0,
    val sparkline: List<Double> = emptyList(),
    val voltageRing: List<Double> = emptyList(),
    val wasCharging: Boolean = false,
    val lowPowerSinceMs: Long = 0L
)

data class DeviceHardwareInfo(
    val chip: String = "",
    val model: String = "",
    val firmware: String = "",
    val serial: String = "",
    val mac: String = "",
    val platform: String = "",
    val hwRev: String = "",
    val protoVer: String = "",
    val portFws: Map<Int, String> = emptyMap()
) {
    val isLoaded: Boolean get() = model.isNotEmpty() || firmware.isNotEmpty() || platform.isNotEmpty()
}

data class TelemetrySample(
    val timestampMs: Long,
    val totalW: Double,
    val c1W: Double,
    val c2W: Double,
    val c3W: Double,
    val aW: Double,
    val v1: Double, val i1: Double,
    val v2: Double, val i2: Double,
    val v3: Double, val i3: Double,
    val va: Double, val ia: Double,
    val tempC: Int?,
    val mode: ChargerMode?
)

data class SavedSession(
    val id: String,
    val dateText: String,
    val title: String,
    val reason: String,
    val energyWh: Double,
    val peakW: Double,
    val durationSec: Int,
    val costText: String
)

data class DailyEnergyRecord(
    val wh: Double,
    val peakW: Double,
    val sec: Double
)

data class DailyBarPoint(
    val key: String,
    val label: String,
    val wh: Double,
    val isToday: Boolean
)

data class CableBenchResult(
    val avgW: Double,
    val peakW: Double,
    val peakV: Double,
    val peakA: Double,
    val rippleV: Double,
    val grade: String,
    val score: Int,
    val sampleCount: Int
)

data class QuickDevicePreset(
    val id: String,
    val name: String,
    val wh: Double,
    val shortTitle: String
) {
    companion object {
        val ALL = listOf(
            QuickDevicePreset("macbook", "MacBook Pro", 72.0, "MacBook"),
            QuickDevicePreset("iphone", "iPhone", 18.0, "iPhone"),
            QuickDevicePreset("android", "Android", 20.0, "Android"),
            QuickDevicePreset("ipad", "iPad", 32.0, "iPad"),
            QuickDevicePreset("laptop", "Laptop", 58.0, "Laptop"),
            QuickDevicePreset("powerbank", "Pin dự phòng", 99.0, "Sạc dự phòng"),
            QuickDevicePreset("earbuds", "Tai nghe", 5.0, "Tai nghe")
        )
    }
}

data class FrameLogEntry(
    val id: Long,
    val timeText: String,
    val isTx: Boolean,
    val cmd: Int,
    val length: Int,
    val preview: String,
    val note: String
)

data class ScannedCharger(
    val device: BluetoothDevice,
    val name: String,
    val address: String,
    val rssi: Int
)

data class ClockScheduleRule(
    val id: String,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    val portCode: String, // "ALL", "C1", "C2", "C3", "A"
    val turnOn: Boolean,
    val lastFiredDay: String = ""
) {
    val timeLabel: String get() = "%02d:%02d".format(hour, minute)
    val portLabel: String get() = if (portCode == "ALL") "Tất cả cổng" else "Cổng $portCode"
    val actionLabel: String get() = if (turnOn) "Bật nguồn" else "Tắt nguồn"
}

data class SessionReportSummary(
    val sampleCount: Int,
    val avgWatts: Double,
    val peakWatts: Double,
    val avgTempC: Double?,
    val maxTempC: Int?,
    val fastPct: Int,
    val mediumPct: Int,
    val tricklePct: Int,
    val grade: String,
    val gradeNote: String
)

data class PdEventEntry(
    val id: Long,
    val timeText: String,
    val tag: String,
    val message: String,
    val severity: String // "info", "ok", "warn", "bad"
)

data class SavedChargerProfile(
    val address: String,
    val defaultName: String,
    val nickname: String,
    val modelCode: String
) {
    val displayName: String get() = nickname.ifBlank { defaultName }
}

object AohiProtocol {
    fun buildFrame(seq: Int, cmd: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArray(9 + data.size)
        out[0] = 0x55
        out[1] = 0xAA.toByte()
        out[2] = 0x00
        out[3] = (seq and 0xFF).toByte()
        out[4] = (cmd and 0xFF).toByte()
        out[5] = 0x00
        out[6] = ((data.size shr 8) and 0xFF).toByte()
        out[7] = (data.size and 0xFF).toByte()
        System.arraycopy(data, 0, out, 8, data.size)
        var sum = 0
        for (i in 0 until out.size - 1) {
            sum = (sum + (out[i].toInt() and 0xFF)) and 0xFF
        }
        out[out.size - 1] = sum.toByte()
        return out
    }

    fun parseTlvRaw(payload: ByteArray): Map<Int, ByteArray> {
        val map = LinkedHashMap<Int, ByteArray>()
        var idx = 0
        while (idx + 2 <= payload.size) {
            val tag = payload[idx].toInt() and 0xFF
            val len = payload[idx + 1].toInt() and 0xFF
            if (idx + 2 + len > payload.size) break
            map[tag] = payload.copyOfRange(idx + 2, idx + 2 + len)
            idx += 2 + len
        }
        return map
    }

    fun parseTlvUint(payload: ByteArray): Map<Int, Long> {
        val raw = parseTlvRaw(payload)
        val out = LinkedHashMap<Int, Long>()
        for ((tag, bytes) in raw) {
            var n = 0L
            for (b in bytes) {
                n = (n shl 8) or (b.toInt() and 0xFF).toLong()
            }
            out[tag] = n
        }
        return out
    }

    fun toAscii(bytes: ByteArray?): String {
        if (bytes == null) return ""
        val sb = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E) sb.append(c.toChar())
        }
        return sb.toString().trim()
    }

    fun toMac(bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return ""
        return bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    fun toHex(bytes: ByteArray, maxBytes: Int = 20): String {
        if (bytes.isEmpty()) return "(trống)"
        val slice = if (bytes.size > maxBytes) bytes.copyOf(maxBytes) else bytes
        val s = slice.joinToString(" ") { "%02x".format(it.toInt() and 0xFF) }
        return if (bytes.size > maxBytes) "$s …" else s
    }

    fun detectProtocol(port: PortId, mV: Long, mA: Long, watts: Double): String {
        if (watts <= 0.5 && mV < 1000) return "Trống"
        val v = mV / 1000.0
        if (watts <= 0.5) return "%.1fV Chờ".format(v)
        if (port.isUsbA) {
            if (v > 10.5) return "QC 12V"
            if (v > 7.5) return "QC 9V"
            return "USB 5V"
        }
        val std = doubleArrayOf(5.0, 9.0, 12.0, 15.0, 20.0, 28.0)
        val near = std.firstOrNull { abs(v - it) <= 0.45 }
        if (near == null && v in 3.3..21.5) {
            return if (mA >= 3500) "PPS 5A" else "PPS"
        }
        return when (near) {
            28.0 -> "PD EPR 28V"
            20.0 -> if (mA >= 3500) "PD 20V 5A" else "PD 20V"
            15.0 -> "PD 15V"
            12.0 -> "PD 12V"
            9.0 -> "PD 9V"
            else -> "USB-C 5V"
        }
    }

    fun detectDeviceType(voltageV: Double, currentA: Double, watts: Double, proto: String): String {
        if (watts <= 0.5) return ""
        if (voltageV > 21.0 || watts > 102.0) return "Laptop EPR"
        if (voltageV >= 18.5 && watts >= 25.0) return "Laptop PD"
        if (voltageV >= 13.5 && watts >= 15.0) return "iPad / Tablet"
        if ((voltageV in 7.5..11.5 && currentA >= 3.1) || (proto.contains("PPS") && watts >= 22.0)) {
            return "Android PPS"
        }
        if (watts >= 10.0) return "Điện thoại PD"
        return "Tai nghe / Phụ kiện"
    }

    fun formatDuration(seconds: Double): String {
        val s = seconds.toInt().coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val rem = s % 60
        return when {
            h > 0 -> "%dg %02dp".format(h, m)
            m > 0 -> "%dp %02ds".format(m, rem)
            else -> "${rem}s"
        }
    }
}

class AohiFrameParser(
    private val onFrame: (cmd: Int, payload: ByteArray, seq: Int, status: Int) -> Unit,
    private val onChecksumError: () -> Unit
) {
    private val buf = ArrayList<Byte>(512)

    fun reset() {
        buf.clear()
    }

    fun push(chunk: ByteArray) {
        for (b in chunk) buf.add(b)
        var head = 0
        while (buf.size - head >= 9) {
            if ((buf[head].toInt() and 0xFF) != 0x55 || (buf[head + 1].toInt() and 0xFF) != 0xAA) {
                head++
                continue
            }
            val plen = ((buf[head + 6].toInt() and 0xFF) shl 8) or (buf[head + 7].toInt() and 0xFF)
            val total = 9 + plen
            if (total > 512) {
                head++
                continue
            }
            if (buf.size - head < total) break
            var sum = 0
            for (i in head until (head + total - 1)) {
                sum = (sum + (buf[i].toInt() and 0xFF)) and 0xFF
            }
            if (sum == (buf[head + total - 1].toInt() and 0xFF)) {
                val seq = buf[head + 3].toInt() and 0xFF
                val cmd = buf[head + 4].toInt() and 0xFF
                val status = buf[head + 5].toInt() and 0xFF
                val payload = ByteArray(plen) { idx -> buf[head + 8 + idx] }
                onFrame(cmd, payload, seq, status)
            } else {
                onChecksumError()
            }
            head += total
        }
        if (head > 0) {
            buf.subList(0, head).clear()
        }
    }
}
