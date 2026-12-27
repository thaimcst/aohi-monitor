import SwiftUI

enum UITheme {
    static let bg        = Color(red: 0.035, green: 0.051, blue: 0.078) // #090D14
    static let surface   = Color(red: 0.063, green: 0.090, blue: 0.137) // #101723
    static let surface2  = Color(red: 0.086, green: 0.125, blue: 0.188) // #162030
    static let surface3  = Color(red: 0.110, green: 0.157, blue: 0.231) // #1C283B
    static let line      = Color.white.opacity(0.08)
    static let lineHi    = Color.white.opacity(0.15)
    static let text      = Color(red: 0.933, green: 0.953, blue: 0.984) // #EEF3FB
    static let muted     = Color(red: 0.541, green: 0.608, blue: 0.702) // #8A9BB3
    static let dim       = Color(red: 0.369, green: 0.439, blue: 0.541)
    static let ok        = Color(red: 0.204, green: 0.827, blue: 0.600)
    static let warn      = Color(red: 0.961, green: 0.620, blue: 0.043)
    static let bad       = Color(red: 0.973, green: 0.443, blue: 0.443)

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
