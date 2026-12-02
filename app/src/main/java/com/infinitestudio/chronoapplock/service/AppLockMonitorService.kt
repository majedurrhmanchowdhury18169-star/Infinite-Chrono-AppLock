package com.infinitestudio.chronoapplock.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.infinitestudio.chronoapplock.ChronoApp
import com.infinitestudio.chronoapplock.R
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.engine.AppLockState
import com.infinitestudio.chronoapplock.receiver.PackageInstallReceiver
import com.infinitestudio.chronoapplock.ui.LockScreenActivity
import com.infinitestudio.chronoapplock.ui.MainActivity
import com.infinitestudio.chronoapplock.util.PermissionHelper

/**
 * Foreground service polling UsageStatsManager every 300ms to detect protected app launches
 * completely offline using Usage Access and Display Over Other Apps permissions.
 */
class AppLockMonitorService : Service() {

    private lateinit var prefs: PrefsManager
    private lateinit var usageStatsManager: UsageStatsManager

    private var monitorThread: HandlerThread? = null
    private var monitorHandler: Handler? = null

    private var screenOffReceiver: BroadcastReceiver? = null
    private var packageAddedReceiver: PackageInstallReceiver? = null

    private var lastProcessedEventTimeMs: Long = 0L
    private var lastPromptedPackage: String? = null
    private var lastPromptedTimeMs: Long = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            pollForegroundApp()
            monitorHandler?.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        startForegroundMonitor()
        registerReceivers()

        monitorThread = HandlerThread("AppLockMonitorThread").apply { start() }
        monitorHandler = Handler(monitorThread!!.looper)
        lastProcessedEventTimeMs = System.currentTimeMillis() - 500L
        monitorHandler?.post(pollRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!prefs.isProtected || !PermissionHelper.hasAllMonitorPermissions(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        monitorHandler?.removeCallbacks(pollRunnable)
        monitorThread?.quitSafely()
        monitorHandler = null
        monitorThread = null
        unregisterReceivers()
    }

    private fun startForegroundMonitor() {
        val openDashboardIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            1001,
            openDashboardIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, ChronoApp.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_shield_check)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.monitor_notification_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun pollForegroundApp() {
        if (!prefs.isProtected || !PermissionHelper.hasAllMonitorPermissions(this)) {
            stopSelf()
            return
        }

        val now = System.currentTimeMillis()
        val usageEvents = runCatching {
            usageStatsManager.queryEvents(now - QUERY_WINDOW_MS, now)
        }.getOrNull() ?: return

        val event = UsageEvents.Event()
        var newestPkg: String? = null
        var newestTime = lastProcessedEventTimeMs

        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val isForegroundEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }

            if (isForegroundEvent && event.timeStamp > newestTime) {
                newestTime = event.timeStamp
                newestPkg = event.packageName
            }
        }

        if (newestTime > lastProcessedEventTimeMs) {
            lastProcessedEventTimeMs = newestTime
        }

        val pkg = newestPkg ?: return
        if (pkg.isBlank() || pkg == packageName || isSystemOverlayOrIme(pkg)) return

        AppLockState.onForegroundPackageChanged(pkg, prefs.relockTiming)

        if (!prefs.isAppLocked(pkg)) return
        if (prefs.isTemporarilyUnlocked(pkg)) return

        if (pkg == lastPromptedPackage && now - lastPromptedTimeMs < 500L) {
            return
        }
        lastPromptedPackage = pkg
        lastPromptedTimeMs = now

        val lockIntent = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(LockScreenActivity.EXTRA_TARGET_PACKAGE, pkg)
        }
        startActivity(lockIntent)
    }

    private fun isSystemOverlayOrIme(pkg: String): Boolean {
        if (pkg == "com.android.systemui") return true
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val imePkg = defaultIme?.substringBefore('/')
        return !imePkg.isNullOrBlank() && pkg == imePkg
    }

    private fun registerReceivers() {
        if (screenOffReceiver == null) {
            screenOffReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                        AppLockState.onScreenOff()
                    }
                }
            }
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_EXPORTED
            )
        }

        if (packageAddedReceiver == null) {
            packageAddedReceiver = PackageInstallReceiver()
            val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                this,
                packageAddedReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
    }

    private fun unregisterReceivers() {
        runCatching { screenOffReceiver?.let { unregisterReceiver(it) } }
        screenOffReceiver = null
        runCatching { packageAddedReceiver?.let { unregisterReceiver(it) } }
        packageAddedReceiver = null
    }

    companion object {
        private const val NOTIFICATION_ID = 2048
        private const val POLL_INTERVAL_MS = 300L
        private const val QUERY_WINDOW_MS = 2000L

        fun startService(context: Context) {
            val intent = Intent(context, AppLockMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopService(context: Context) {
            context.stopService(Intent(context, AppLockMonitorService::class.java))
        }
    }
}
