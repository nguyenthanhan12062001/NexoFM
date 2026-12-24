package com.nexo.filemanager.app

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
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.fileaccess.WifiTransferServer

class WifiTransferService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                server.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val rootDir = intent?.getStringExtra(EXTRA_ROOT_DIR) ?: "/storage/emulated/0"
                val httpPort = intent?.getIntExtra(EXTRA_HTTP_PORT, 8088) ?: 8088
                val ftpPort = intent?.getIntExtra(EXTRA_FTP_PORT, 2121) ?: 2121
                val pin = intent?.getStringExtra(EXTRA_PIN).orEmpty()

                server.start(
                    rootDirPath = rootDir,
                    portHttp = httpPort,
                    portFtp = ftpPort,
                    pinCode = pin,
                )

                val st = server.status.value
                if (!st.isRunning) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                ensureChannel()
                val stopIntent = Intent(this, WifiTransferService::class.java).apply { action = ACTION_STOP }
                val stopPending = PendingIntent.getService(
                    this,
                    201,
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val openIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val openPending = PendingIntent.getActivity(
                    this,
                    202,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val notifText = listOf(st.httpUrl, st.ftpUrl).filter { it.isNotBlank() }.joinToString(" · ")
                val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setContentTitle(getString(DesignR.string.wifi_notif_title))
                    .setContentText(notifText)
                    .setOngoing(true)
                    .setContentIntent(openPending)
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(DesignR.string.wifi_stop_server),
                        stopPending,
                    )
                    .build()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(NOTIF_ID, notification)
                }
                return START_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int) {
        server.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    override fun onDestroy() {
        server.stop()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(DesignR.string.wifi_notif_channel),
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
    }

    companion object {
        val server = WifiTransferServer()

        private const val CHANNEL_ID = "nexo_wifi_transfer"
        private const val NOTIF_ID = 4092
        const val ACTION_START = "com.nexo.filemanager.app.action.WIFI_TRANSFER_START"
        const val ACTION_STOP = "com.nexo.filemanager.app.action.WIFI_TRANSFER_STOP"
        const val EXTRA_ROOT_DIR = "extra_root_dir"
        const val EXTRA_HTTP_PORT = "extra_http_port"
        const val EXTRA_FTP_PORT = "extra_ftp_port"
        const val EXTRA_PIN = "extra_pin"

        fun startService(
            context: Context,
            rootDir: String,
            httpPort: Int = 8088,
            ftpPort: Int = 2121,
            pinCode: String = "",
        ) {
            val intent = Intent(context, WifiTransferService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ROOT_DIR, rootDir)
                putExtra(EXTRA_HTTP_PORT, httpPort)
                putExtra(EXTRA_FTP_PORT, ftpPort)
                putExtra(EXTRA_PIN, pinCode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            context.stopService(Intent(context, WifiTransferService::class.java))
            server.stop()
        }
    }
}
