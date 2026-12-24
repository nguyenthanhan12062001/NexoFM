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

class TaskForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_ALL -> {
                onCancelAllRequested?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1)?.coerceAtLeast(1) ?: 1
                val title = intent?.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
                val progressPercent = intent?.getIntExtra(EXTRA_PROGRESS_PERCENT, -1) ?: -1

                ensureChannel()
                val cancelIntent = Intent(this, TaskForegroundService::class.java).apply {
                    action = ACTION_CANCEL_ALL
                }
                val cancelPending = PendingIntent.getService(
                    this,
                    301,
                    cancelIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val openIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val openPending = PendingIntent.getActivity(
                    this,
                    302,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val summaryText = getString(
                    DesignR.string.notif_tasks_summary,
                    activeCount,
                    title.ifBlank { getString(DesignR.string.notif_channel_tasks_name) },
                )
                val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle(getString(DesignR.string.notif_channel_tasks_name))
                    .setContentText(summaryText)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openPending)
                    .setProgress(100, progressPercent.coerceIn(0, 100), progressPercent < 0)
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(DesignR.string.action_cancel),
                        cancelPending,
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
                return START_NOT_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int) {
        onCancelAllRequested?.invoke()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(DesignR.string.notif_channel_tasks_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(DesignR.string.notif_channel_tasks_desc)
                }
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "nexo_tasks"
        private const val NOTIF_ID = 4093
        const val ACTION_UPDATE = "com.nexo.filemanager.app.action.TASK_FG_UPDATE"
        const val ACTION_STOP = "com.nexo.filemanager.app.action.TASK_FG_STOP"
        const val ACTION_CANCEL_ALL = "com.nexo.filemanager.app.action.TASK_FG_CANCEL_ALL"
        const val EXTRA_ACTIVE_COUNT = "extra_active_count"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_PROGRESS_PERCENT = "extra_progress_percent"

        @Volatile
        var onCancelAllRequested: (() -> Unit)? = null

        fun updateProgress(
            context: Context,
            activeCount: Int,
            title: String,
            progressFraction: Float,
        ) {
            val pct = if (progressFraction in 0.001f..1f) (progressFraction * 100f).toInt() else -1
            val intent = Intent(context, TaskForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                putExtra(EXTRA_TASK_TITLE, title)
                putExtra(EXTRA_PROGRESS_PERCENT, pct)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, TaskForegroundService::class.java))
            }
        }
    }
}
