package com.patrolmode

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service that keeps the OBD connection, alerts and fault scanning alive
 * when the phone is locked or another app (Maps, Waze) is in front.
 */
class DriveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Patrol Mode"
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, ID, build(this, text), type)
        return START_NOT_STICKY
    }

    companion object {
        private const val ID = 1
        private const val EXTRA_TEXT = "text"
        private var alertId = 100

        private fun openApp(ctx: Context) = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

        private fun build(ctx: Context, text: String): Notification =
            NotificationCompat.Builder(ctx, PatrolApp.CH_DRIVE)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle("Patrol Mode")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(openApp(ctx))
                .build()

        fun start(ctx: Context, text: String) = runCatching {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DriveService::class.java).putExtra(EXTRA_TEXT, text))
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, DriveService::class.java)) }

        /** Heads-up alert (overheating, new fault code) that shows even over Maps or Waze. */
        @android.annotation.SuppressLint("MissingPermission") // checked by areNotificationsEnabled
        fun alert(ctx: Context, title: String, text: String) {
            val nm = NotificationManagerCompat.from(ctx)
            if (!nm.areNotificationsEnabled()) return
            nm.notify(alertId++, NotificationCompat.Builder(ctx, PatrolApp.CH_ALERTS)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(openApp(ctx))
                .build())
        }
    }
}
