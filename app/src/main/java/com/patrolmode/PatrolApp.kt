package com.patrolmode

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * Owns the car connection for the whole app process, so it keeps running
 * (with the drive service) when the screen is off or another app is open.
 */
class PatrolApp : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_DRIVE, "Car connection", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, "Car alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
        })
    }

    companion object {
        const val CH_DRIVE = "drive"
        const val CH_ALERTS = "alerts"
    }
}
