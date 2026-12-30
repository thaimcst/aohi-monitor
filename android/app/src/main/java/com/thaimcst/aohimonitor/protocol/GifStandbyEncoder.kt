package com.thaimcst.aohimonitor.protocol

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin 190x190 GIF89a encoder & BLE OTA helpers for AOHI 170W (AOC-C024) & 240W (AOC-C025).
 * Matches hardware invariants: 190x190 canvas, 256-color Global Color Table (0xF7),
 * LZW minCodeSize=8, NETSCAPE2.0 loop extension, 0x3B trailer, and 4-byte LE additive checksum.
 */
object GifStandbyEncoder {
    const val CANVAS_SIZE = 190
    const val OTA_GIF_TYPE = 0x03
    const val OTA_GIF_MAX_BYTES = 1_572_864 // 1.5 MiB safety limit
    const val OTA_CHUNK_SIZE = 128
    const val OTA_ALIGN_BYTES = 16

    fun u32Le(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 24) and 0xFF).toByte()
    )

    fun computeGifChecksum32Le(raw: ByteArray): ByteArray {
        var sum = 0L
        for (b in raw) sum = (sum + (b.toInt() and 0xFF)) and 0xFFFFFFFFL
        return u32Le(sum.toInt())
    }

    fun isValid190Gif89a(raw: ByteArray): Boolean {
        if (raw.size < 14 || raw.size > OTA_GIF_MAX_BYTES) return false
        val sig = String(raw, 0, 6, Charsets.US_ASCII)
        if (sig != "GIF89a") return false
        val w = (raw[6].toInt() and 0xFF) or ((raw[7].toInt() and 0xFF) shl 8)
        val h = (raw[8].toInt() and 0xFF) or ((raw[9].toInt() and 0xFF) shl 8)
        val packed = raw[10].toInt() and 0xFF
        val hasGct256 = (packed and 0x80) != 0 && (packed and 0x07) == 7
        if (w != CANVAS_SIZE || h != CANVAS_SIZE || (raw.last().toInt() and 0xFF) != 0x3B || !hasGct256) return false
        var pos = 13 + 256 * 3
        if (pos >= raw.size) return false
        var frames = 0
        while (pos < raw.size) {
            val b = raw[pos++].toInt() and 0xFF
            if (b == 0x3B) break
            if (b == 0x21) {
                if (pos >= raw.size) return false
                pos++
                while (pos < raw.size) {
                    val sz = raw[pos++].toInt() and 0xFF
                    if (sz == 0) break
                    pos += sz
                }
            } else if (b == 0x2C) {
                if (pos + 9 >= raw.size) return false
                val flags = raw[pos + 8].toInt() and 0xFF
                if ((flags and 0x80) != 0 || (flags and 0x40) != 0) return false
                pos += 9
                pos++
                while (pos < raw.size) {
                    val sz = raw[pos++].toInt() and 0xFF
                    if (sz == 0) break
                    pos += sz
                }
                frames++
            } else {
                return false
            }
        }
        return frames >= 1
    }

    fun buildStartPayload(sendDataLen: Int): ByteArray {
        val out = ByteArray(5)
        out[0] = OTA_GIF_TYPE.toByte()
        u32Le(sendDataLen).copyInto(out, 1)
        return out
    }

    fun buildChunkPayload(offset: Int, chunk: ByteArray): ByteArray {
        val pad = (OTA_ALIGN_BYTES - (chunk.size and 0x0F)) and 0x0F
        val out = ByteArray(4 + chunk.size + pad)
        u32Le(offset).copyInto(out, 0)
        chunk.copyInto(out, 4)
        return out
    }

    fun cropSquare190(src: Bitmap): Bitmap {
        val side = min(src.width, src.height)
        val sx = (src.width - side) / 2
        val sy = (src.height - side) / 2
        val out = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFF000000.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(src, Rect(sx, sy, sx + side, sy + side), Rect(0, 0, CANVAS_SIZE, CANVAS_SIZE), p)
        return out
    }

    fun generatePresetBitmap(kind: String, customText: String, maxWatts: Int, phase: Float = 0f): Bitmap {
        val bmp = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val txt = customText.trim().ifEmpty { "AOHI PRO" }.take(14)
        val pulse = 0.5f + 0.5f * kotlin.math.sin(phase * 2.0 * Math.PI).toFloat()

        c.drawColor(0xFF050608.toInt())
        when (kind) {
            "aohi" -> {
                val glowRad = 72f + pulse * 26f
                val glowCol = android.graphics.Color.rgb((32 + pulse * 36).toInt(), (24 + pulse * 28).toInt(), (10 + pulse * 12).toInt())
                p.shader = RadialGradient(95f, 95f, glowRad, glowCol, 0xFF050608.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, 190f, 190f, p)
                p.shader = null
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = 0x55E8B54C
                c.drawCircle(95f, 95f, 76f, p)
                p.strokeWidth = 4.5f; p.color = 0xFFE8B54C.toInt()
                val sweepStart = phase * 360f - 90f
                c.drawArc(RectF(19f, 19f, 171f, 171f), sweepStart, 140f, false, p)
                p.style = Paint.Style.FILL
                p.color = android.graphics.Color.rgb(232 + (pulse * 23).toInt(), 181 + (pulse * 48).toInt(), 76 + (pulse * 60).toInt())
                val bolt = Path().apply {
                    moveTo(104f, 42f); lineTo(74f, 100f); lineTo(96f, 100f)
                    lineTo(86f, 148f); lineTo(116f, 90f); lineTo(94f, 90f); close()
                }
                c.drawPath(bolt, p)
                p.color = 0xFFF3F5F8.toInt(); p.textSize = 15f; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER
                c.drawText(txt, 95f, 174f, p)
            }
            "cyber" -> {
                val rot = phase * 360f
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0xFF60A5FA.toInt()
                c.drawArc(RectF(15f, 15f, 175f, 175f), 45f + rot, 240f, false, p)
                p.strokeWidth = 6f; p.color = 0xFFE8B54C.toInt()
                c.drawArc(RectF(29f, 29f, 161f, 161f), 135f - rot, 210f, false, p)
                p.strokeWidth = 2f; p.color = 0xFF34D399.toInt()
                c.drawArc(RectF(42f, 42f, 148f, 148f), rot * 2f, 90f, false, p)
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
                p.color = 0xFFFFFFFF.toInt(); p.textSize = 24f; p.isFakeBoldText = true
                c.drawText("${maxWatts}W", 95f, 96f, p)
                p.color = 0xFFE8B54C.toInt(); p.textSize = 13f
                c.drawText(txt, 95f, 122f, p)
            }
            "pulse" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = 0x38E8B54C
                for (gy in 35..155 step 30) c.drawLine(10f, gy.toFloat(), 180f, gy.toFloat(), p)
                val wave1 = Path()
                val wave2 = Path()
                val ph = phase * 2.0 * Math.PI
                for (xi in 10..180 step 3) {
                    val x = xi.toFloat()
                    val u = (x - 10f) / 170.0
                    val env = kotlin.math.sin(u * Math.PI)
                    val y1 = (95.0 + kotlin.math.sin(u * Math.PI * 4.0 - ph) * 34.0 * env).toFloat()
                    val y2 = (95.0 + kotlin.math.cos(u * Math.PI * 3.0 + ph) * 20.0 * env).toFloat()
                    if (xi == 10) { wave1.moveTo(x, y1); wave2.moveTo(x, y2) } else { wave1.lineTo(x, y1); wave2.lineTo(x, y2) }
                }
                p.strokeWidth = 3.5f; p.color = 0xFFE8B54C.toInt(); c.drawPath(wave1, p)
                p.strokeWidth = 2f; p.color = 0xFF60A5FA.toInt(); c.drawPath(wave2, p)
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
                p.color = 0xFFFFFFFF.toInt(); p.textSize = 15f; c.drawText(txt, 95f, 34f, p)
                p.color = 0xFF34D399.toInt(); p.textSize = 12f; c.drawText("${maxWatts}W · PULSE", 95f, 170f, p)
            }
            "matrix" -> {
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 12f; p.isFakeBoldText = true
                val fIdx = (phase * 16f).roundToInt()
                for (col in 0 until 10) {
                    val x = 14f + col * 18f
                    val head = (fIdx * 2 + col * 5) % 14
                    for (row in 0 until 12) {
                        val dist = (head - row + 14) % 14
                        if (dist > 6) continue
                        p.color = when {
                            dist == 0 -> 0xFFFFF7D6.toInt()
                            dist <= 2 -> 0xFFE8B54C.toInt()
                            else -> 0x55E8B54C
                        }
                        c.drawText("${(col * 7 + row * 3 + fIdx) % 10}", x, 20f + row * 14f, p)
                    }
                }
                p.color = 0xCC050608.toInt(); c.drawRect(16f, 74f, 174f, 116f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = 0xFFE8B54C.toInt(); c.drawRect(16f, 74f, 174f, 116f, p)
                p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); p.textSize = 17f
                c.drawText(txt.take(12), 95f, 101f, p)
            }
            else -> {
                val alpha = (110 + pulse * 145).toInt().coerceIn(80, 255)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f
                p.color = android.graphics.Color.argb(alpha, 232, 181, 76)
                c.drawRect(14f, 14f, 176f, 176f, p)
                p.style = Paint.Style.FILL; p.color = 0xFFE8B54C.toInt()
                val barW = 24f + pulse * 92f
                c.drawRect(95f - barW / 2f, 124f, 95f + barW / 2f, 127f, p)
                p.textAlign = Paint.Align.CENTER
                p.color = 0xFFE8B54C.toInt(); p.textSize = 12f; p.isFakeBoldText = true
                c.drawText("AOHI · ${maxWatts}W", 95f, 66f, p)
                p.color = 0xFFFFFFFF.toInt(); p.textSize = 22f
                c.drawText(txt.take(12), 95f, 106f, p)
                p.color = 0xFF9FA7B8.toInt(); p.textSize = 11f; p.isFakeBoldText = false
                c.drawText("STANDBY", 95f, 150f, p)
            }
        }
        return bmp
    }

    fun generateAnimatedPresetFrames(kind: String, customText: String, maxWatts: Int, frameCount: Int = 16): List<Bitmap> {
        val count = frameCount.coerceIn(7, 48)
        return (0 until count).map { i ->
            generatePresetBitmap(kind, customText, maxWatts, i.toFloat() / count.toFloat())
        }
    }

    fun encodeBitmapToGif89a(src: Bitmap, brightnessPct: Int = 0): ByteArray = encodeBitmapsToGif89a(listOf(src), delayCs = 10, brightnessPct = brightnessPct)

    fun encodeBitmapsToGif89a(frames: List<Bitmap>, delayCs: Int = 7, brightnessPct: Int = 0): ByteArray {
        require(frames.isNotEmpty()) { "frames must not be empty" }
        val w = CANVAS_SIZE
        val h = CANVAS_SIZE
        val bDelta = brightnessPct * 2.55f

        // 256-color Global Color Table (6x7x6 perceptual cube + 4 extra grays)
        val pal = IntArray(256 * 3)
        var pi = 0
        for (r in 0..5) {
            for (g in 0..6) {
                for (b in 0..5) {
                    pal[pi * 3] = (r * 255.0 / 5.0).roundToInt()
                    pal[pi * 3 + 1] = (g * 255.0 / 6.0).roundToInt()
                    pal[pi * 3 + 2] = (b * 255.0 / 5.0).roundToInt()
                    pi++
                }
            }
        }
        for (gv in intArrayOf(36, 92, 164, 224)) {
            pal[pi * 3] = gv; pal[pi * 3 + 1] = gv; pal[pi * 3 + 2] = gv; pi++
        }

        val out = ByteArrayOutputStream(24_000 * frames.size)
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        out.write(w and 0xFF); out.write((w ushr 8) and 0xFF)
        out.write(h and 0xFF); out.write((h ushr 8) and 0xFF)
        out.write(0xF7); out.write(0x00); out.write(0x00)
        for (v in pal) out.write(v)
        // NETSCAPE2.0 infinite loop extension
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))

        val pixels = IntArray(w * h)
        val buf = FloatArray(w * h * 3)
        val indices = IntArray(w * h)
        val delayLo = (delayCs.coerceIn(3, 100) and 0xFF).toByte()
        val delayHi = ((delayCs.coerceIn(3, 100) ushr 8) and 0xFF).toByte()

        for (src in frames) {
            val bmp = if (src.width == CANVAS_SIZE && src.height == CANVAS_SIZE) src else cropSquare190(src)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val px = pixels[i]
                val a = ((px ushr 24) and 0xFF) / 255f
                buf[i * 3] = (((px ushr 16) and 0xFF) * a + bDelta).coerceIn(0f, 255f)
                buf[i * 3 + 1] = (((px ushr 8) and 0xFF) * a + bDelta).coerceIn(0f, 255f)
                buf[i * 3 + 2] = ((px and 0xFF) * a + bDelta).coerceIn(0f, 255f)
            }
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val idx = y * w + x
                    val off = idx * 3
                    val r = buf[off].coerceIn(0f, 255f)
                    val g = buf[off + 1].coerceIn(0f, 255f)
                    val b = buf[off + 2].coerceIn(0f, 255f)
                    val ri = (r * 5f / 255f).roundToInt()
                    val gi = (g * 6f / 255f).roundToInt()
                    val bi = (b * 5f / 255f).roundToInt()
                    val ci = (ri * 7 + gi) * 6 + bi
                    indices[idx] = ci
                    val er = r - pal[ci * 3]
                    val eg = g - pal[ci * 3 + 1]
                    val eb = b - pal[ci * 3 + 2]
                    fun spread(nx: Int, ny: Int, f: Float) {
                        if (nx < 0 || nx >= w || ny < 0 || ny >= h) return
                        val o = (ny * w + nx) * 3
                        buf[o] += er * f; buf[o + 1] += eg * f; buf[o + 2] += eb * f
                    }
                    spread(x + 1, y, 7f / 16f)
                    spread(x - 1, y + 1, 3f / 16f)
                    spread(x, y + 1, 5f / 16f)
                    spread(x + 1, y + 1, 1f / 16f)
                }
            }

            // Graphic Control Extension (disposal=1, delayCs)
            out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x04, delayLo, delayHi, 0x00, 0x00))
            // Image Descriptor
            out.write(byteArrayOf(
                0x2C, 0x00, 0x00, 0x00, 0x00,
                (w and 0xFF).toByte(), ((w ushr 8) and 0xFF).toByte(),
                (h and 0xFF).toByte(), ((h ushr 8) and 0xFF).toByte(),
                0x00
            ))
            out.write(0x08) // LZW min code size

            val clear = 256
            val eoi = 257
            var codeSize = 9
            var nextCode = 258
            val dict = HashMap<Int, Int>(4096)
            var bitBuf = 0
            var bitCnt = 0
            val lzw = ByteArrayOutputStream(16_384)

            fun emit(code: Int) {
                bitBuf = bitBuf or (code shl bitCnt)
                bitCnt += codeSize
                while (bitCnt >= 8) {
                    lzw.write(bitBuf and 0xFF)
                    bitBuf = bitBuf ushr 8
                    bitCnt -= 8
                }
            }

            emit(clear)
            var prefix = indices[0]
            for (i in 1 until indices.size) {
                val k = indices[i]
                val key = (prefix shl 8) or k
                val found = dict[key]
                if (found != null) {
                    prefix = found
                } else {
                    emit(prefix)
                    if (nextCode < 4096) {
                        dict[key] = nextCode++
                        if (nextCode > (1 shl codeSize) && codeSize < 12) codeSize++
                    } else {
                        emit(clear)
                        dict.clear()
                        codeSize = 9
                        nextCode = 258
                    }
                    prefix = k
                }
            }
            emit(prefix)
            emit(eoi)
            if (bitCnt > 0) lzw.write(bitBuf and 0xFF)

            val lzwArr = lzw.toByteArray()
            var pos = 0
            while (pos < lzwArr.size) {
                val len = min(255, lzwArr.size - pos)
                out.write(len)
                out.write(lzwArr, pos, len)
                pos += len
            }
            out.write(0x00)
        }
        out.write(0x3B)
        return out.toByteArray()
    }
}
