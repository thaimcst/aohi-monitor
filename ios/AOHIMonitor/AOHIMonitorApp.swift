import SwiftUI

@main
struct AOHIMonitorApp: App {
    @StateObject private var ble = AOHIBLEManager()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(ble)
                .preferredColorScheme(.dark)
        }
    }
}
