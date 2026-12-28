package com.thaimcst.aohimonitor.ble

object AohiLiveBridge {
    @Volatile var isConnected: Boolean = false
    @Volatile var isDemo: Boolean = false
    @Volatile var totalWatts: Double = 0.0
    @Volatile var maxWatts: Double = 170.0
    @Volatile var tempC: Int? = null
    @Volatile var titleText: String = "AOHI MONITOR"
    @Volatile var statusText: String = "Chưa kết nối"
    @Volatile var portsSummary: String = "Chạm để mở AOHI Monitor"
    @Volatile var anyPortEnabled: Boolean = true

    @Volatile var onQuickTileToggleAllPorts: (() -> Unit)? = null
}
