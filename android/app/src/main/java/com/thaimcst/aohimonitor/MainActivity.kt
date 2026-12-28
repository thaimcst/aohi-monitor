package com.thaimcst.aohimonitor

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque
import java.util.UUID

class MainActivity : AppCompatActivity() {

    companion object {
        private val SVC_UUID: UUID = UUID.fromString("0000ffff-0000-1000-8000-00805f9b34fb")
        private val RX_UUID: UUID = UUID.fromString("00001234-0000-1000-8000-00805f9b34fb")
        private val TX_UUID: UUID = UUID.fromString("07af27a5-9c22-11ea-9afe-02fcdc4e7412")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val REQ_BLE_PERMS = 1001
        private const val NOTIF_CHANNEL_ID = "aohi_alerts"
    }

    private data class ScannedItem(
        val device: BluetoothDevice,
        var name: String,
        var rssi: Int
    ) {
        val address: String get() = device.address
        fun displayLine(): String = "$name  (${rssi} dBm)\n$address"
    }

    private lateinit var webView: WebView
    private val mainHandler = Handler(Looper.getMainLooper())

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var pendingScanAfterPerm = false

    private var activeGatt: BluetoothGatt? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var activeDeviceName: String = "AOHI Charger"
    private var userInitiatedDisconnect = false

    // Serialized GATT TX write queue so rapid CMD 1/4/2/3/5 writes never drop on Android chipsets
    private val txQueue = ArrayDeque<ByteArray>()
    private var txInFlight = false
    private val txWatchdog = Runnable {
        txInFlight = false
        drainTxQueue()
    }

    // Native dark scanner dialog state
    private val scannedDevices = mutableListOf<ScannedItem>()
    private var scannerDialog: AlertDialog? = null
    private var scannerAdapter: ArrayAdapter<String>? = null
    private val stopScanRunnable = Runnable { stopBleScan() }

    // File chooser callback for .pklg replay inside WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val filePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            filePathCallback?.onReceiveValue(uris)
            filePathCallback = null
        }

    private val enableBtLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (bluetoothAdapter?.isEnabled == true) {
                beginScanAndShowPicker()
            } else {
                callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Bluetooth đang tắt — hãy bật Bluetooth rồi thử lại.")})")
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = btManager?.adapter
        createNotificationChannel()

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mediaPlaybackRequiresUserGesture = false
            overScrollMode = WebView.OVER_SCROLL_NEVER

            addJavascriptInterface(AndroidBridge(), "AohiAndroid")

            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = filePathCallback
                    return try {
                        val intent = fileChooserParams?.createIntent()
                            ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                            }
                        filePickerLauncher.launch(intent)
                        true
                    } catch (_: Exception) {
                        this@MainActivity.filePathCallback = null
                        false
                    }
                }
            }
        }

        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "(window.__aohiNative && window.__aohiNative.onBackPressed) ? window.__aohiNative.onBackPressed() : 'exit'"
                ) { res ->
                    if (res == null || !res.contains("handled")) {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    override fun onDestroy() {
        stopBleScan()
        closeGattInternal()
        super.onDestroy()
    }

    // MARK: - JS Bridge exposed as window.AohiAndroid
    inner class AndroidBridge {
        @JavascriptInterface
        fun startScan() {
            mainHandler.post { requestBlePermissionsAndScan() }
        }

        @JavascriptInterface
        fun disconnect() {
            mainHandler.post {
                userInitiatedDisconnect = true
                stopBleScan()
                closeGattInternal()
            }
        }

        @JavascriptInterface
        fun writeHex(hex: String) {
            val bytes = hexToBytes(hex) ?: return
            mainHandler.post {
                txQueue.addLast(bytes)
                drainTxQueue()
            }
        }

        @JavascriptInterface
        fun setKeepAwake(keep: Boolean) {
            mainHandler.post {
                if (keep) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        @JavascriptInterface
        fun notify(title: String, body: String) {
            mainHandler.post { showLocalNotification(title, body) }
        }

        @JavascriptInterface
        fun shareCsv(filename: String, content: String) {
            mainHandler.post { shareCsvFile(filename, content) }
        }
    }

    // MARK: - Permissions
    private fun requiredBlePermissions(): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_SCAN)
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            list.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    private fun hasCoreBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestBlePermissionsAndScan() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Thiết bị này không hỗ trợ Bluetooth LE.")})")
            return
        }
        if (!hasCoreBlePermissions()) {
            pendingScanAfterPerm = true
            ActivityCompat.requestPermissions(this, requiredBlePermissions(), REQ_BLE_PERMS)
            return
        }
        if (!adapter.isEnabled) {
            @SuppressLint("MissingPermission")
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBtLauncher.launch(intent)
            return
        }
        beginScanAndShowPicker()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_BLE_PERMS && pendingScanAfterPerm) {
            pendingScanAfterPerm = false
            if (hasCoreBlePermissions()) {
                requestBlePermissionsAndScan()
            } else {
                callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Cần cấp quyền Bluetooth để tìm củ sạc AOHI.")})")
            }
        }
    }

    // MARK: - BLE Scanning + Native Dark Picker
    @SuppressLint("MissingPermission")
    private fun beginScanAndShowPicker() {
        stopBleScan()
        scannedDevices.clear()

        val adapterList = ArrayAdapter<String>(
            this,
            android.R.layout.simple_list_item_1,
            mutableListOf("Đang quét củ sạc AOHI (AOC-*) gần đây…")
        )
        scannerAdapter = adapterList

        scannerDialog?.dismiss()
        scannerDialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chọn củ sạc AOHI")
            .setAdapter(adapterList) { _, which ->
                if (which in scannedDevices.indices) {
                    val chosen = scannedDevices[which]
                    stopBleScan()
                    connectToDevice(chosen)
                }
            }
            .setNegativeButton("Hủy") { _, _ ->
                stopBleScan()
                callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Đã hủy chọn thiết bị.")})")
            }
            .setOnCancelListener {
                stopBleScan()
                callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Đã hủy chọn thiết bị.")})")
            }
            .show()

        bleScanner = bluetoothAdapter?.bluetoothLeScanner
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            isScanning = true
            bleScanner?.startScan(null, settings, scanCallback)
            mainHandler.removeCallbacks(stopScanRunnable)
            mainHandler.postDelayed(stopScanRunnable, 15000)
        } catch (e: Exception) {
            isScanning = false
            scannerDialog?.dismiss()
            callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Lỗi quét BLE: " + (e.message ?: "không rõ"))})")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        mainHandler.removeCallbacks(stopScanRunnable)
        if (isScanning) {
            isScanning = false
            try {
                bleScanner?.stopScan(scanCallback)
            } catch (_: Exception) {
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val rec = result.scanRecord
            val name = rec?.deviceName ?: dev.name ?: ""
            val svcUuids = rec?.serviceUuids ?: emptyList()
            val matchesAohi = name.startsWith("AOC-", ignoreCase = true) ||
                svcUuids.contains(ParcelUuid(SVC_UUID))
            if (!matchesAohi) return

            val displayName = if (name.isNotBlank()) name else "AOHI Charger"
            mainHandler.post {
                val idx = scannedDevices.indexOfFirst { it.address == dev.address }
                if (idx >= 0) {
                    scannedDevices[idx].name = displayName
                    scannedDevices[idx].rssi = result.rssi
                } else {
                    scannedDevices.add(ScannedItem(dev, displayName, result.rssi))
                }
                refreshScannerAdapter()
            }
        }
    }

    private fun refreshScannerAdapter() {
        val adapter = scannerAdapter ?: return
        adapter.clear()
        if (scannedDevices.isEmpty()) {
            adapter.add("Đang quét củ sạc AOHI (AOC-*) gần đây…")
        } else {
            for (item in scannedDevices) {
                adapter.add(item.displayLine())
            }
        }
        adapter.notifyDataSetChanged()
    }

    // MARK: - BLE GATT Lifecycle
    @SuppressLint("MissingPermission")
    private fun connectToDevice(item: ScannedItem) {
        closeGattInternal()
        userInitiatedDisconnect = false
        activeDeviceName = item.name
        callJs("window.__aohiNative && window.__aohiNative.onConnecting(${JSONObject.quote(item.name)})")
        activeGatt = item.device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    private fun closeGattInternal() {
        mainHandler.removeCallbacks(txWatchdog)
        txQueue.clear()
        txInFlight = false
        txCharacteristic = null
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
        } catch (_: Exception) {
        }
        activeGatt = null
    }

    @SuppressLint("MissingPermission")
    private fun drainTxQueue() {
        if (txInFlight) return
        val gatt = activeGatt ?: return
        val tx = txCharacteristic ?: return
        val next = txQueue.pollFirst() ?: return

        txInFlight = true
        mainHandler.removeCallbacks(txWatchdog)
        mainHandler.postDelayed(txWatchdog, 250)

        val writeType = if ((tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        val ok: Boolean = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(tx, next, writeType) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                tx.writeType = writeType
                @Suppress("DEPRECATION")
                tx.value = next
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(tx)
            }
        } catch (_: Exception) {
            false
        }

        if (!ok) {
            mainHandler.removeCallbacks(txWatchdog)
            txInFlight = false
            mainHandler.postDelayed({ drainTxQueue() }, 30)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                mainHandler.post {
                    callJs("window.__aohiNative && window.__aohiNative.onStatus('busy', ${JSONObject.quote("Đã nối GATT, đang tìm dịch vụ 0xFFFF…")}, 'Tìm dịch vụ')")
                }
                val mtuReq = try { gatt.requestMtu(517) } catch (_: Exception) { false }
                if (!mtuReq) {
                    gatt.discoverServices()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val wasManual = userInitiatedDisconnect
                mainHandler.post {
                    closeGattInternal()
                    val msg = if (wasManual) {
                        "Đã ngắt kết nối. Có thể mở lại app AOHI."
                    } else {
                        "Mất kết nối Bluetooth (mã $status). Bấm Kết nối lại."
                    }
                    callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote(msg)})")
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                mainHandler.post {
                    closeGattInternal()
                    callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Lỗi tìm dịch vụ GATT ($status).")})")
                }
                return
            }
            val svc = gatt.getService(SVC_UUID)
            val rx = svc?.getCharacteristic(RX_UUID)
            val tx = svc?.getCharacteristic(TX_UUID)
            if (svc == null || rx == null || tx == null) {
                mainHandler.post {
                    closeGattInternal()
                    callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Không tìm thấy dịch vụ 0xFFFF của AOHI.")})")
                }
                return
            }

            txCharacteristic = tx
            gatt.setCharacteristicNotification(rx, true)
            val cccd = rx.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            } else {
                mainHandler.post {
                    callJs("window.__aohiNative && window.__aohiNative.onConnected(${JSONObject.quote(activeDeviceName)})")
                }
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.uuid == CCCD_UUID) {
                mainHandler.post {
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        callJs("window.__aohiNative && window.__aohiNative.onConnected(${JSONObject.quote(activeDeviceName)})")
                    } else {
                        closeGattInternal()
                        callJs("window.__aohiNative && window.__aohiNative.onDisconnected(${JSONObject.quote("Không bật được thông báo RX ($status).")})")
                    }
                }
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            mainHandler.post {
                mainHandler.removeCallbacks(txWatchdog)
                txInFlight = false
                drainTxQueue()
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleRxBytes(value)
        }

        @Deprecated("Deprecated in Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristic.value?.let { handleRxBytes(it) }
            }
        }
    }

    private fun handleRxBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val hex = bytesToHex(bytes)
        mainHandler.post {
            callJs("window.__aohiNative && window.__aohiNative.onRxHex('$hex')")
        }
    }

    // MARK: - Notifications & CSV Share
    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(
            NOTIF_CHANNEL_ID,
            "Cảnh báo AOHI Monitor",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Thông báo tự ngắt đầy pin, mục tiêu %, quá nhiệt và lỏng cáp."
        }
        nm.createNotificationChannel(ch)
    }

    private fun showLocalNotification(title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notif = NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() and 0x7FFFFFFF).toInt(), notif)
    }

    private fun shareCsvFile(filename: String, content: String) {
        try {
            val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dir = File(cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, safeName)
            outFile.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, safeName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Lưu / Chia sẻ CSV"))
        } catch (e: Exception) {
            callJs("window.__aohiNative && window.__aohiNative.onToast(${JSONObject.quote("Không chia sẻ được CSV: " + (e.message ?: ""))})")
        }
    }

    // MARK: - Helpers
    private fun callJs(script: String) {
        webView.evaluateJavascript(script, null)
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hexChars[v ushr 4])
            sb.append(hexChars[v and 0x0F])
        }
        return sb.toString()
    }

    private fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.trim()
        if (clean.length < 2 || clean.length % 2 != 0) return null
        return try {
            ByteArray(clean.length / 2) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (_: Exception) {
            null
        }
    }
}
