package com.nexo.filemanager.app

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
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.fileaccess.WebServerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WebServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var startJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefsRepo = NexoPreferencesRepository(applicationContext)
        when (intent?.action) {
            ACTION_STOP -> {
                startJob?.cancel()
                prefsRepo.setWebServerRunningSync(false)
                serviceScope.launch {
                    engine(applicationContext).stop()
                    prefsRepo.setWebServerWasRunning(false)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            else -> {
                val rawProfile = intent?.getStringExtra(EXTRA_PROFILE_JSON)
                val profile: WebsiteProfile? = if (!rawProfile.isNullOrBlank()) {
                    runCatching { jsonCodec.decodeFromString<WebsiteProfile>(rawProfile) }.getOrNull()
                } else {
                    prefsRepo.readRestartableWebProfileSync()
                }

                if (profile == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                ensureChannel()
                promoteForeground(
                    buildNotification(
                        profileName = profile.name,
                        detailText = getString(DesignR.string.webserver_notif_starting, profile.port),
                    )
                )

                startJob?.cancel()
                startJob = serviceScope.launch {
                    val webEngine = engine(applicationContext)
                    val res = webEngine.start(profile)
                    res.onSuccess { status ->
                        prefsRepo.setWebServerRunningSync(true, profile)
                        prefsRepo.setWebServerWasRunning(true)
                        val modeLabel = status.mode.name
                        promoteForeground(
                            buildNotification(
                                profileName = status.activeProfileName,
                                detailText = "${status.accessUrl} · $modeLabel",
                            )
                        )
                    }.onFailure {
                        prefsRepo.setWebServerRunningSync(false)
                        prefsRepo.setWebServerWasRunning(false)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
                return START_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int) {
        startJob?.cancel()
        NexoPreferencesRepository(applicationContext).setWebServerRunningSync(false)
        val eng = engineInstance
        if (eng != null) {
            CoroutineScope(Dispatchers.IO).launch {
                eng.stop()
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    override fun onDestroy() {
        startJob?.cancel()
        val eng = engineInstance
        if (eng != null) {
            CoroutineScope(Dispatchers.IO).launch {
                eng.stop()
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(profileName: String, detailText: String): Notification {
        val stopIntent = Intent(this, WebServerService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this,
            401,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this,
            402,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(getString(DesignR.string.webserver_notif_title, profileName))
            .setContentText(detailText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(DesignR.string.webserver_stop_action),
                stopPending,
            )
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(DesignR.string.webserver_notif_channel),
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "nexo_web_server"
        const val NOTIF_ID = 4094
        const val ACTION_START = "com.nexo.filemanager.app.action.WEB_SERVER_START"
        const val ACTION_STOP = "com.nexo.filemanager.app.action.WEB_SERVER_STOP"
        const val EXTRA_PROFILE_JSON = "extra_profile_json"

        private val jsonCodec = Json { ignoreUnknownKeys = true }

        @Volatile
        private var engineInstance: WebServerEngine? = null

        fun engine(context: Context): WebServerEngine {
            return engineInstance ?: synchronized(this) {
                engineInstance ?: WebServerEngine(context.applicationContext).also {
                    engineInstance = it
                }
            }
        }

        fun startService(context: Context, profile: WebsiteProfile) {
            val encoded = jsonCodec.encodeToString(profile)
            val intent = Intent(context, WebServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_JSON, encoded)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val stopIntent = Intent(context, WebServerService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(stopIntent) }
        }
    }
}
