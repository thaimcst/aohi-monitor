import Foundation
import UIKit

/// Pure Swift 190x190 GIF89a encoder & BLE OTA helpers for AOHI 170W (AOC-C024) & 240W (AOC-C025).
/// Hardware invariants: 190x190 canvas, 256-entry Global Color Table (0xF7),
/// LZW minCodeSize=8, NETSCAPE2.0 loop, 0x3B trailer, and 4-byte LE additive checksum.
enum GifStandbyEncoder {
    static let canvasSize = 190
    static let otaGifType: UInt8 = 0x03
    static let otaGifMaxBytes = 1_572_864 // 1.5 MiB safety ceiling
    static let otaChunkSize = 128
    static let otaAlignBytes = 16

    static func u32Le(_ v: UInt32) -> [UInt8] {
        [UInt8(v & 0xFF), UInt8((v >> 8) & 0xFF), UInt8((v >> 16) & 0xFF), UInt8((v >> 24) & 0xFF)]
    }

    static func computeGifChecksum32Le(_ raw: Data) -> [UInt8] {
        var sum: UInt32 = 0
        for b in raw { sum = sum &+ UInt32(b) }
        return u32Le(sum)
    }

    static func isValid190Gif89a(_ raw: Data) -> Bool {
        guard raw.count >= 782, raw.count <= otaGifMaxBytes else { return false }
        let bytes = [UInt8](raw)
        guard let sig = String(bytes: bytes[0..<6], encoding: .ascii), sig == "GIF89a" else { return false }
        let w = Int(bytes[6]) | (Int(bytes[7]) << 8)
        let h = Int(bytes[8]) | (Int(bytes[9]) << 8)
        let packed = bytes[10]
        guard w == canvasSize, h == canvasSize else { return false }
        guard (packed & 0x80) != 0 && (packed & 0x07) == 7 else { return false }

        var pos = 13 + 256 * 3
        var frames = 0
        while pos < bytes.count {
            let intro = bytes[pos]
            pos += 1
            if intro == 0x3B {
                return frames >= 1
            } else if intro == 0x21 {
                if pos >= bytes.count { return false }
                pos += 1
                while pos < bytes.count {
                    let subLen = Int(bytes[pos])
                    pos += 1
                    if subLen == 0 { break }
                    pos += subLen
                }
            } else if intro == 0x2C {
                if pos + 9 >= bytes.count { return false }
                let flags = bytes[pos + 8]
                if (flags & 0x80) != 0 { return false } // Local Color Table forbidden
                if (flags & 0x40) != 0 { return false } // Interlaced forbidden
                pos += 9
                if pos >= bytes.count { return false }
                pos += 1 // LZW min code size
                while pos < bytes.count {
                    let subLen = Int(bytes[pos])
                    pos += 1
                    if subLen == 0 { break }
                    pos += subLen
                }
                frames += 1
            } else {
                return false
            }
        }
        return false
    }

    static func buildStartPayload(sendDataLen: Int) -> Data {
        var arr: [UInt8] = [otaGifType]
        arr.append(contentsOf: u32Le(UInt32(sendDataLen)))
        return Data(arr)
    }

    static func buildChunkPayload(offset: Int, chunk: Data) -> Data {
        let pad = (otaAlignBytes - (chunk.count & 0x0F)) & 0x0F
        var out = Data(capacity: 4 + chunk.count + pad)
        out.append(contentsOf: u32Le(UInt32(offset)))
        out.append(chunk)
        if pad > 0 { out.append(contentsOf: [UInt8](repeating: 0, count: pad)) }
        return out
    }

    static func cropSquare190(_ src: UIImage) -> UIImage {
        let target = CGSize(width: canvasSize, height: canvasSize)
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1.0
        fmt.opaque = true
        return UIGraphicsImageRenderer(size: target, format: fmt).image { _ in
            UIColor.black.setFill()
            UIRectFill(CGRect(origin: .zero, size: target))
            let sw = src.size.width, sh = src.size.height
            let scale = max(target.width / max(1, sw), target.height / max(1, sh))
            let dw = sw * scale, dh = sh * scale
            let rect = CGRect(x: (target.width - dw) / 2, y: (target.height - dh) / 2, width: dw, height: dh)
            src.draw(in: rect)
        }
    }

    static func generatePresetImage(kind: String, customText: String, maxWatts: Int, phase: CGFloat = 0) -> UIImage {
        let sz = CGSize(width: canvasSize, height: canvasSize)
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1.0
        fmt.opaque = true
        let txt = customText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "AOHI PRO"
            : String(customText.trimmingCharacters(in: .whitespacesAndNewlines).prefix(14))
        let pulse = 0.5 + 0.5 * sin(phase * 2.0 * .pi)

        return UIGraphicsImageRenderer(size: sz, format: fmt).image { ctx in
            let cg = ctx.cgContext
            let gold = UIColor(red: 0.910, green: 0.710, blue: 0.298, alpha: 1)
            let blue = UIColor(red: 0.376, green: 0.647, blue: 0.980, alpha: 1)
            let mint = UIColor(red: 0.204, green: 0.827, blue: 0.600, alpha: 1)
            let muted = UIColor(red: 0.624, green: 0.655, blue: 0.722, alpha: 1)

            UIColor(red: 0.02, green: 0.024, blue: 0.031, alpha: 1).setFill()
            cg.fill(CGRect(origin: .zero, size: sz))

            let pStyle = NSMutableParagraphStyle()
            pStyle.alignment = .center

            if kind == "aohi" {
                gold.withAlphaComponent(0.28).setStroke()
                let bgRing = UIBezierPath(ovalIn: CGRect(x: 19, y: 19, width: 152, height: 152))
                bgRing.lineWidth = 2.5; bgRing.stroke()

                gold.setStroke()
                let sweepStart = phase * 2.0 * .pi - .pi * 0.5
                let arc = UIBezierPath(arcCenter: CGPoint(x: 95, y: 95), radius: 76, startAngle: sweepStart, endAngle: sweepStart + .pi * 0.8, clockwise: true)
                arc.lineWidth = 4.5; arc.stroke()

                let boltCol = UIColor(
                    red: min(1.0, 0.91 + pulse * 0.09),
                    green: min(1.0, 0.71 + pulse * 0.19),
                    blue: min(1.0, 0.30 + pulse * 0.22),
                    alpha: 1
                )
                let bolt = UIBezierPath()
                bolt.move(to: CGPoint(x: 104, y: 42)); bolt.addLine(to: CGPoint(x: 74, y: 100))
                bolt.addLine(to: CGPoint(x: 96, y: 100)); bolt.addLine(to: CGPoint(x: 86, y: 148))
                bolt.addLine(to: CGPoint(x: 116, y: 90)); bolt.addLine(to: CGPoint(x: 94, y: 90))
                bolt.close(); boltCol.setFill(); bolt.fill()

                (txt as NSString).draw(in: CGRect(x: 8, y: 158, width: 174, height: 24),
                    withAttributes: [.font: UIFont.boldSystemFont(ofSize: 15), .foregroundColor: UIColor.white, .paragraphStyle: pStyle])
            } else if kind == "cyber" {
                let rot = phase * 2.0 * .pi
                blue.setStroke()
                let outer = UIBezierPath(arcCenter: CGPoint(x: 95, y: 95), radius: 80, startAngle: .pi * 0.25 + rot, endAngle: .pi * 1.55 + rot, clockwise: true)
                outer.lineWidth = 3; outer.stroke()
                gold.setStroke()
                let inner = UIBezierPath(arcCenter: CGPoint(x: 95, y: 95), radius: 66, startAngle: .pi * 0.75 - rot, endAngle: .pi * 1.90 - rot, clockwise: true)
                inner.lineWidth = 6; inner.stroke()
                mint.setStroke()
                let core = UIBezierPath(arcCenter: CGPoint(x: 95, y: 95), radius: 53, startAngle: rot * 2.0, endAngle: rot * 2.0 + .pi * 0.5, clockwise: true)
                core.lineWidth = 2; core.stroke()

                ("\(maxWatts)W" as NSString).draw(in: CGRect(x: 10, y: 74, width: 170, height: 30),
                    withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 24, weight: .bold), .foregroundColor: UIColor.white, .paragraphStyle: pStyle])
                (txt as NSString).draw(in: CGRect(x: 10, y: 108, width: 170, height: 22),
                    withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 12, weight: .semibold), .foregroundColor: gold, .paragraphStyle: pStyle])
            } else if kind == "pulse" {
                for r in 0..<3 {
                    let frac = (phase + CGFloat(r) / 3.0).truncatingRemainder(dividingBy: 1.0)
                    let rad = 22.0 + frac * 70.0
                    let alpha = max(0.08, 1.0 - frac)
                    gold.withAlphaComponent(alpha * 0.75).setStroke()
                    let ring = UIBezierPath(ovalIn: CGRect(x: 95 - rad, y: 95 - rad, width: rad * 2, height: rad * 2))
                    ring.lineWidth = 2.4; ring.stroke()
                }
                let wave = UIBezierPath()
                for x in stride(from: 18, through: 172, by: 3) {
                    let t = CGFloat(x - 18) / 154.0
                    let env = sin(t * .pi)
                    let y = 95.0 - sin(t * 4.0 * .pi - phase * 2.0 * .pi) * 28.0 * env
                    if x == 18 { wave.move(to: CGPoint(x: CGFloat(x), y: y)) }
                    else { wave.addLine(to: CGPoint(x: CGFloat(x), y: y)) }
                }
                mint.setStroke(); wave.lineWidth = 3.0; wave.stroke()
                ("\(maxWatts)W PULSE" as NSString).draw(in: CGRect(x: 8, y: 24, width: 174, height: 18),
                    withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 11, weight: .bold), .foregroundColor: gold, .paragraphStyle: pStyle])
                (txt as NSString).draw(in: CGRect(x: 8, y: 152, width: 174, height: 22),
                    withAttributes: [.font: UIFont.boldSystemFont(ofSize: 14), .foregroundColor: UIColor.white, .paragraphStyle: pStyle])
            } else if kind == "matrix" {
                let cols = 10
                let chars = ["0", "1", "A", "W", "V", "9", "7", "F"]
                for col in 0..<cols {
                    let x = 14 + col * 17
                    let head = ((phase * 16.0 + CGFloat((col * 5) % 13)).truncatingRemainder(dividingBy: 14.0))
                    for row in 0..<11 {
                        let dist = (head - CGFloat(row) + 14.0).truncatingRemainder(dividingBy: 14.0)
                        guard dist < 5.0 else { continue }
                        let alpha = max(0.15, 1.0 - dist / 5.0)
                        let colr = dist < 1.0 ? UIColor.white : gold.withAlphaComponent(alpha * 0.85)
                        let ch = chars[(col * 3 + row + Int(phase * 16)) % chars.count]
                        (ch as NSString).draw(at: CGPoint(x: CGFloat(x), y: CGFloat(10 + row * 16)),
                            withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 12, weight: .bold), .foregroundColor: colr])
                    }
                }
                UIColor(red: 0.02, green: 0.024, blue: 0.031, alpha: 0.82).setFill()
                let box = UIBezierPath(roundedRect: CGRect(x: 24, y: 68, width: 142, height: 56), cornerRadius: 10)
                box.fill()
                gold.setStroke(); box.lineWidth = 1.6; box.stroke()
                (String(txt.prefix(12)) as NSString).draw(in: CGRect(x: 26, y: 76, width: 138, height: 22),
                    withAttributes: [.font: UIFont.boldSystemFont(ofSize: 16), .foregroundColor: UIColor.white, .paragraphStyle: pStyle])
                ("\(maxWatts)W · GAN" as NSString).draw(in: CGRect(x: 26, y: 100, width: 138, height: 16),
                    withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 10.5, weight: .semibold), .foregroundColor: gold, .paragraphStyle: pStyle])
            } else {
                gold.withAlphaComponent(0.45 + pulse * 0.55).setStroke()
                let frame = UIBezierPath(rect: CGRect(x: 14, y: 14, width: 162, height: 162))
                frame.lineWidth = 2.0; frame.stroke()

                let barW = 24.0 + pulse * 92.0
                gold.setFill()
                cg.fill(CGRect(x: 95.0 - barW / 2.0, y: 118, width: barW, height: 3))

                ("AOHI · \(maxWatts)W" as NSString).draw(in: CGRect(x: 16, y: 50, width: 158, height: 18),
                    withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 11, weight: .semibold), .foregroundColor: gold, .paragraphStyle: pStyle])
                (String(txt.prefix(12)) as NSString).draw(in: CGRect(x: 16, y: 82, width: 158, height: 30),
                    withAttributes: [.font: UIFont.boldSystemFont(ofSize: 21), .foregroundColor: UIColor.white, .paragraphStyle: pStyle])
                ("STANDBY" as NSString).draw(in: CGRect(x: 16, y: 134, width: 158, height: 18),
                    withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 11, weight: .medium), .foregroundColor: muted, .paragraphStyle: pStyle])
            }
        }
    }

    static func generateAnimatedPresetImages(kind: String, customText: String, maxWatts: Int, frameCount: Int = 16) -> [UIImage] {
        let count = max(7, min(48, frameCount))
        return (0..<count).map { i in
            generatePresetImage(kind: kind, customText: customText, maxWatts: maxWatts, phase: CGFloat(i) / CGFloat(count))
        }
    }

    static func encodeImageToGif89a(_ src: UIImage, brightnessPct: Int = 0) -> Data {
        encodeImagesToGif89a([src], delayCs: 10, brightnessPct: brightnessPct)
    }

    static func encodeImagesToGif89a(_ frames: [UIImage], delayCs: Int = 7, brightnessPct: Int = 0) -> Data {
        guard !frames.isEmpty else { return Data() }
        let w = canvasSize, h = canvasSize
        let gain: Float = max(0.4, min(1.6, 1.0 + Float(brightnessPct) / 100.0))

        // 256-color Global Color Table (6x7x6 cube + 4 extra grays)
        var pal = [UInt8](repeating: 0, count: 256 * 3)
        var pi = 0
        for r in 0..<6 {
            for g in 0..<7 {
                for b in 0..<6 {
                    pal[pi * 3] = UInt8((Double(r) * 255.0 / 5.0).rounded())
                    pal[pi * 3 + 1] = UInt8((Double(g) * 255.0 / 6.0).rounded())
                    pal[pi * 3 + 2] = UInt8((Double(b) * 255.0 / 5.0).rounded())
                    pi += 1
                }
            }
        }
        for gv: UInt8 in [36, 92, 164, 224] {
            pal[pi * 3] = gv; pal[pi * 3 + 1] = gv; pal[pi * 3 + 2] = gv; pi += 1
        }

        var out = Data(capacity: 24_000 * frames.count)
        out.append(contentsOf: "GIF89a".utf8)
        out.append(contentsOf: [UInt8(w & 0xFF), UInt8((w >> 8) & 0xFF), UInt8(h & 0xFF), UInt8((h >> 8) & 0xFF), 0xF7, 0x00, 0x00])
        out.append(contentsOf: pal)
        // NETSCAPE2.0 infinite loop extension
        out.append(contentsOf: [0x21, 0xFF, 0x0B])
        out.append(contentsOf: "NETSCAPE2.0".utf8)
        out.append(contentsOf: [0x03, 0x01, 0x00, 0x00, 0x00])

        let cs = CGColorSpaceCreateDeviceRGB()
        var rgba = [UInt8](repeating: 0, count: w * h * 4)
        var buf = [Float](repeating: 0, count: w * h * 3)
        var indices = [Int](repeating: 0, count: w * h)
        let d = max(3, min(100, delayCs))
        let delayLo = UInt8(d & 0xFF)
        let delayHi = UInt8((d >> 8) & 0xFF)

        for src in frames {
            let img = (Int(src.size.width) == canvasSize && Int(src.size.height) == canvasSize) ? src : cropSquare190(src)
            for i in 0..<rgba.count { rgba[i] = 0 }
            if let cgImg = img.cgImage,
               let ctx = CGContext(data: &rgba, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: cs,
                                   bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue) {
                ctx.draw(cgImg, in: CGRect(x: 0, y: 0, width: w, height: h))
            }

            for i in 0..<(w * h) {
                buf[i * 3] = min(255, Float(rgba[i * 4]) * gain)
                buf[i * 3 + 1] = min(255, Float(rgba[i * 4 + 1]) * gain)
                buf[i * 3 + 2] = min(255, Float(rgba[i * 4 + 2]) * gain)
            }

            for y in 0..<h {
                for x in 0..<w {
                    let idx = y * w + x
                    let off = idx * 3
                    let r = min(255, max(0, buf[off]))
                    let g = min(255, max(0, buf[off + 1]))
                    let b = min(255, max(0, buf[off + 2]))
                    let ri = Int((r * 5.0 / 255.0).rounded())
                    let gi = Int((g * 6.0 / 255.0).rounded())
                    let bi = Int((b * 5.0 / 255.0).rounded())
                    let ci = (ri * 7 + gi) * 6 + bi
                    indices[idx] = ci
                    let er = r - Float(pal[ci * 3])
                    let eg = g - Float(pal[ci * 3 + 1])
                    let eb = b - Float(pal[ci * 3 + 2])
                    func spread(_ nx: Int, _ ny: Int, _ f: Float) {
                        guard nx >= 0, nx < w, ny >= 0, ny < h else { return }
                        let o = (ny * w + nx) * 3
                        buf[o] += er * f; buf[o + 1] += eg * f; buf[o + 2] += eb * f
                    }
                    spread(x + 1, y, 7.0 / 16.0)
                    spread(x - 1, y + 1, 3.0 / 16.0)
                    spread(x, y + 1, 5.0 / 16.0)
                    spread(x + 1, y + 1, 1.0 / 16.0)
                }
            }

            // Graphic Control Extension (disposal=1)
            out.append(contentsOf: [0x21, 0xF9, 0x04, 0x04, delayLo, delayHi, 0x00, 0x00])
            // Image Descriptor
            out.append(contentsOf: [0x2C, 0, 0, 0, 0, UInt8(w & 0xFF), UInt8((w >> 8) & 0xFF), UInt8(h & 0xFF), UInt8((h >> 8) & 0xFF), 0x00, 0x08])

            let clear = 256, eoi = 257
            var codeSize = 9, nextCode = 258
            var dict = [Int: Int](minimumCapacity: 4096)
            var bitBuf = 0, bitCnt = 0
            var lzw = [UInt8]()
            lzw.reserveCapacity(16_384)

            func emit(_ code: Int) {
                bitBuf |= (code << bitCnt)
                bitCnt += codeSize
                while bitCnt >= 8 {
                    lzw.append(UInt8(bitBuf & 0xFF))
                    bitBuf >>= 8
                    bitCnt -= 8
                }
            }

            emit(clear)
            var prefix = indices[0]
            for i in 1..<indices.count {
                let k = indices[i]
                let key = (prefix << 8) | k
                if let found = dict[key] {
                    prefix = found
                } else {
                    emit(prefix)
                    if nextCode < 4096 {
                        dict[key] = nextCode
                        nextCode += 1
                        if nextCode > (1 << codeSize) && codeSize < 12 { codeSize += 1 }
                    } else {
                        emit(clear)
                        dict.removeAll(keepingCapacity: true)
                        codeSize = 9
                        nextCode = 258
                    }
                    prefix = k
                }
            }
            emit(prefix)
            emit(eoi)
            if bitCnt > 0 { lzw.append(UInt8(bitBuf & 0xFF)) }

            var pos = 0
            while pos < lzw.count {
                let len = min(255, lzw.count - pos)
                out.append(UInt8(len))
                out.append(contentsOf: lzw[pos..<(pos + len)])
                pos += len
            }
            out.append(0x00)
        }
        out.append(0x3B)
        return out
    }
}
