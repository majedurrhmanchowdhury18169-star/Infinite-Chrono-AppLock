package com.infinitestudio.chronoapplock

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.infinitestudio.chronoapplock.data.PrefsManager

/**
 * Application entry point for Infinite Chrono: App Lock.
 * Applies persisted theme settings and creates offline notification channels.
 */
class ChronoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val prefs = PrefsManager(this)
        AppCompatDelegate.setDefaultNightMode(prefs.nightMode)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val newAppChannel = NotificationChannel(
                CHANNEL_NEW_APPS,
                "New App Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies you to lock newly installed applications"
            }

            val breakInChannel = NotificationChannel(
                CHANNEL_BREAK_IN,
                "Break-in Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when repeated failed unlock attempts occur"
            }

            val monitorChannel = NotificationChannel(
                CHANNEL_MONITOR,
                "App Lock Protection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Infinite Chrono app protection active"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }

            manager.createNotificationChannel(newAppChannel)
            manager.createNotificationChannel(breakInChannel)
            manager.createNotificationChannel(monitorChannel)
        }
    }

    companion object {
        const val CHANNEL_NEW_APPS = "new_app_channel"
        const val CHANNEL_BREAK_IN = "break_in_channel"
        const val CHANNEL_MONITOR = "monitor_channel"
    }
}
