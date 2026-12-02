package com.infinitestudio.chronoapplock.receiver

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.infinitestudio.chronoapplock.data.PrefsManager

/**
 * Handles the offline "Lock App" action from the newly installed app notification.
 */
class LockNewAppReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)

        PrefsManager(context).setAppLocked(pkg, true)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (notificationId != 0) {
            nm?.cancel(notificationId)
        }
        Toast.makeText(context, "App locked with Infinite Chrono", Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
