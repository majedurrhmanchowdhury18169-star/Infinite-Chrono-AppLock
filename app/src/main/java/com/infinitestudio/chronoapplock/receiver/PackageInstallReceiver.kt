package com.infinitestudio.chronoapplock.receiver

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.infinitestudio.chronoapplock.ChronoApp
import com.infinitestudio.chronoapplock.R
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.ui.AppListActivity

/**
 * Listens to ACTION_PACKAGE_ADDED and notifies the user to lock newly installed apps.
 */
class PackageInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return

        val installedPkg = intent.data?.schemeSpecificPart ?: return
        if (installedPkg.isBlank() || installedPkg == context.packageName) return

        val prefs = PrefsManager(context)
        if (!prefs.offerLockNewApps || prefs.isAppLocked(installedPkg)) return

        // Deduplicate if both manifest and dynamic receivers trigger for the same install.
        val now = System.currentTimeMillis()
        if (installedPkg == lastNotifiedPkg && now - lastNotifiedTimeMs < 3000L) return
        lastNotifiedPkg = installedPkg
        lastNotifiedTimeMs = now

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val appLabel = runCatching {
            val info = context.packageManager.getApplicationInfo(installedPkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(installedPkg)

        val notificationId = installedPkg.hashCode()

        val openAppsIntent = Intent(context, AppListActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AppListActivity.EXTRA_SEARCH_QUERY, installedPkg)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val lockActionIntent = Intent(context, LockNewAppReceiver::class.java).apply {
            putExtra(LockNewAppReceiver.EXTRA_PACKAGE_NAME, installedPkg)
            putExtra(LockNewAppReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val lockActionPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 1,
            lockActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ChronoApp.CHANNEL_NEW_APPS)
            .setSmallIcon(R.drawable.ic_shield_check)
            .setContentTitle("New app installed: $appLabel")
            .setContentText("Protect $appLabel with Infinite Chrono: App Lock?")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPendingIntent)
            .addAction(R.drawable.ic_lock_preview, "Lock App", lockActionPendingIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(notificationId, notification)
    }

    companion object {
        @Volatile
        private var lastNotifiedPkg: String? = null
        @Volatile
        private var lastNotifiedTimeMs: Long = 0L
    }
}
