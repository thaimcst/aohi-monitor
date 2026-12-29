import SwiftUI

enum UITheme {
    // v7.0 Obsidian Studio — satin obsidian, crisp hairlines, warm champagne gold
    static let bg        = Color(red: 0.035, green: 0.039, blue: 0.051) // #090A0D
    static let surface   = Color(red: 0.071, green: 0.078, blue: 0.098) // #121419
    static let surface2  = Color(red: 0.094, green: 0.106, blue: 0.133) // #181B22
    static let surface3  = Color(red: 0.125, green: 0.141, blue: 0.180) // #20242E
    static let line      = Color.white.opacity(0.075)
    static let lineHi    = Color.white.opacity(0.14)
    static let text      = Color(red: 0.953, green: 0.961, blue: 0.973) // #F3F5F8
    static let muted     = Color(red: 0.624, green: 0.655, blue: 0.722) // #9FA7B8
    static let dim       = Color(red: 0.380, green: 0.412, blue: 0.478) // #61697A
    static let gold      = Color(red: 0.910, green: 0.710, blue: 0.298) // #E8B54C
    static let goldInk   = Color(red: 0.078, green: 0.059, blue: 0.016)
    static let goldHi    = Color(red: 0.957, green: 0.804, blue: 0.471) // #F4CD78
    static let cyan      = Color(red: 0.376, green: 0.647, blue: 0.980) // #60A5FA
    static let glassTop    = Color(red: 0.082, green: 0.094, blue: 0.125)
    static let glassBottom = Color(red: 0.063, green: 0.071, blue: 0.090)
    static let rim = LinearGradient(colors: [lineHi, line], startPoint: .top, endPoint: .bottom)
    static let ok        = Color(red: 0.204, green: 0.827, blue: 0.600) // #34D399
    static let warn      = Color(red: 0.961, green: 0.620, blue: 0.043) // #F59E0B
    static let bad       = Color(red: 0.973, green: 0.443, blue: 0.443) // #F87171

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
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)
        return content
            .padding(padding)
            .background(shape.fill(UITheme.surface).overlay(shape.stroke(UITheme.line, lineWidth: 1)))
    }
}

extension View {
    func instrumentCard(padding: CGFloat = 16) -> some View {
        modifier(InstrumentCardModifier(padding: padding))
    }
}
