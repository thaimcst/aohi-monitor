import SwiftUI

enum UITheme {
    static let bg        = Color.black                                  // #000000 True OLED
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
        content
            .padding(padding)
            .background(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(UITheme.surface)
                    .overlay(
                        RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .stroke(UITheme.line, lineWidth: 1)
                    )
            )
    }
}

extension View {
    func instrumentCard(padding: CGFloat = 16) -> some View {
        modifier(InstrumentCardModifier(padding: padding))
    }
}
