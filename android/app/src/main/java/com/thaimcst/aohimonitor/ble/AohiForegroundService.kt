package com.thaimcst.aohimonitor.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.thaimcst.aohimonitor.MainActivity
import com.thaimcst.aohimonitor.R

class AohiForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "aohi_live_monitor"
        const val NOTIF_ID = 4201
        const val ACTION_UPDATE = "com.thaimcst.aohimonitor.LIVE_UPDATE"
        const val ACTION_STOP = "com.thaimcst.aohimonitor.LIVE_STOP"
        const val ACTION_ALL_OFF = "com.thaimcst.aohimonitor.CMD_ALL_OFF"
        const val ACTION_DISCONNECT = "com.thaimcst.aohimonitor.CMD_DISCONNECT"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_PCT = "extra_pct"

        @Volatile
        var onNotificationAction: ((String) -> Unit)? = null

        fun startOrUpdate(context: Context, title: String, body: String, pct: Int) {
            try {
                val intent = Intent(context, AohiForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_BODY, body)
                    putExtra(EXTRA_PCT, pct.coerceIn(0, 100))
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, AohiForegroundService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ALL_OFF -> {
                onNotificationAction?.invoke(ACTION_ALL_OFF)
                return START_STICKY
            }
            ACTION_DISCONNECT -> {
                onNotificationAction?.invoke(ACTION_DISCONNECT)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "AOHI Monitor · Đang theo dõi"
                val body = intent?.getStringExtra(EXTRA_BODY) ?: "Giữ kết nối Bluetooth chạy nền"
                val pct = intent?.getIntExtra(EXTRA_PCT, 0) ?: 0
                val notif = buildNotification(title, body, pct)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIF_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                        )
                    } else {
                        startForeground(NOTIF_ID, notif)
                    }
                } catch (_: Exception) {
                    stopSelf()
                }
                return START_STICKY
            }
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Thanh công suất trực tiếp (Chạy nền)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Hiển thị công suất sạc trực tiếp ngoài màn hình khóa và giữ BLE ổn định."
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(title: String, body: String, pct: Int): Notification {
        val flagImmutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(this, 10, openAppIntent, flagImmutable)

        val allOffIntent = Intent(this, AohiForegroundService::class.java).apply { action = ACTION_ALL_OFF }
        val allOffPi = PendingIntent.getService(this, 11, allOffIntent, flagImmutable)

        val discIntent = Intent(this, AohiForegroundService::class.java).apply { action = ACTION_DISCONNECT }
        val discPi = PendingIntent.getService(this, 12, discIntent, flagImmutable)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, pct, false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "Tắt hết cổng", allOffPi)
            .addAction(0, "Ngắt BLE", discPi)
            .build()
    }
}
