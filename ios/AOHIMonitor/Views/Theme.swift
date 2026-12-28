import SwiftUI

enum UITheme {
    static let bg        = Color(red: 0.012, green: 0.016, blue: 0.024) // #030406 Obsidian
    static let surface   = Color(red: 0.075, green: 0.075, blue: 0.086) // #131316
    static let surface2  = Color(red: 0.110, green: 0.110, blue: 0.129) // #1C1C21
    static let surface3  = Color(red: 0.149, green: 0.149, blue: 0.176) // #26262D
    static let line      = Color.white.opacity(0.08)
    static let lineHi    = Color.white.opacity(0.16)
    static let text      = Color(red: 0.961, green: 0.961, blue: 0.969) // #F5F5F7
    static let muted     = Color(red: 0.557, green: 0.557, blue: 0.576) // #8E8E93
    static let dim       = Color(red: 0.345, green: 0.345, blue: 0.369) // #58585E
    static let gold      = Color(red: 1.000, green: 0.722, blue: 0.000) // #FFB800 AOHI Gold
    static let goldInk   = Color(red: 0.078, green: 0.055, blue: 0.000)
    static let goldHi    = Color(red: 1.000, green: 0.851, blue: 0.400) // #FFD966 champagne highlight
    static let cyan      = Color(red: 0.220, green: 0.741, blue: 0.973) // #38BDF8
    // v5.0 Titanium & Obsidian Glass
    static let glassTop    = Color(red: 0.098, green: 0.110, blue: 0.137).opacity(0.82) // #191C23
    static let glassBottom = Color(red: 0.051, green: 0.059, blue: 0.078).opacity(0.92) // #0D0F14
    static let rim = LinearGradient(colors: [Color.white.opacity(0.17), Color.white.opacity(0.05), Color.white.opacity(0.03)],
                                    startPoint: .top, endPoint: .bottom)
    static let ok        = Color(red: 0.204, green: 0.827, blue: 0.600)
    static let warn      = Color(red: 0.961, green: 0.620, blue: 0.043)
    static let bad       = Color(red: 0.937, green: 0.267, blue: 0.267)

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
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        return content
            .padding(padding)
            .background(
                ZStack {
                    shape.fill(.ultraThinMaterial).opacity(0.35)
                    shape.fill(LinearGradient(colors: [UITheme.glassTop, UITheme.glassBottom], startPoint: .top, endPoint: .bottom))
                    shape.stroke(UITheme.rim, lineWidth: 1)
                }
                .shadow(color: .black.opacity(0.6), radius: 16, y: 10)
            )
            .environment(\.colorScheme, .dark)
    }
}

extension View {
    func instrumentCard(padding: CGFloat = 16) -> some View {
        modifier(InstrumentCardModifier(padding: padding))
    }
}
