import SwiftUI

enum UITheme {
    // v5.1 Luxury Minimal — matte black, hairlines, champagne gold
    static let bg        = Color.black
    static let surface   = Color(red: 0.043, green: 0.043, blue: 0.047) // #0B0B0C matte
    static let surface2  = Color(red: 0.071, green: 0.071, blue: 0.078) // #121214
    static let surface3  = Color(red: 0.090, green: 0.090, blue: 0.102) // #17171A
    static let line      = Color.white.opacity(0.085)
    static let lineHi    = Color.white.opacity(0.16)
    static let text      = Color(red: 0.925, green: 0.925, blue: 0.925) // #ECECEC
    static let muted     = Color(red: 0.549, green: 0.549, blue: 0.549) // #8C8C8C
    static let dim       = Color(red: 0.361, green: 0.361, blue: 0.361) // #5C5C5C
    static let gold      = Color(red: 0.788, green: 0.663, blue: 0.431) // #C9A96E Champagne
    static let goldInk   = Color(red: 0.043, green: 0.035, blue: 0.020)
    static let goldHi    = Color(red: 0.863, green: 0.761, blue: 0.561) // #DCC28F
    static let cyan      = Color(red: 0.616, green: 0.706, blue: 0.784) // #9DB4C8
    static let glassTop    = surface
    static let glassBottom = surface
    static let rim = LinearGradient(colors: [line, line], startPoint: .top, endPoint: .bottom)
    static let ok        = Color(red: 0.561, green: 0.749, blue: 0.604)
    static let warn      = Color(red: 0.839, green: 0.639, blue: 0.361)
    static let bad       = Color(red: 0.843, green: 0.478, blue: 0.447)

    static func formatDuration(_ sec: Double) -> String {
        let s = max(0, Int(sec))
        let h = s / 3600
        let m = (s % 3600) / 60
        let r = s % 60
        if h > 0 { return String(format: "%d:%02d:%02d", h, m, r) }
        return String(format: "%02d:%02d", m, r)
    }
}

struct InstrumentCardModifier: ViewModifier {
    var padding: CGFloat = 16
    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        return content
            .padding(padding + 2)
            .background(shape.fill(UITheme.surface).overlay(shape.stroke(UITheme.line, lineWidth: 1)))
    }
}

extension View {
    func instrumentCard(padding: CGFloat = 16) -> some View {
        modifier(InstrumentCardModifier(padding: padding))
    }
}
