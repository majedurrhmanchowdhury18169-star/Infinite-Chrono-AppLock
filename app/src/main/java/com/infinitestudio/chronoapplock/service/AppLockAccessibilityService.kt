package com.infinitestudio.chronoapplock.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.engine.AppLockState
import com.infinitestudio.chronoapplock.receiver.PackageInstallReceiver
import com.infinitestudio.chronoapplock.ui.LockScreenActivity

/**
 * Core offline lock engine listening to TYPE_WINDOW_STATE_CHANGED and ACTION_SCREEN_OFF.
 */
class AppLockAccessibilityService : AccessibilityService() {

    private lateinit var prefs: PrefsManager
    private var screenOffReceiver: BroadcastReceiver? = null
    private var packageAddedReceiver: PackageInstallReceiver? = null

    private var lastPromptedPackage: String? = null
    private var lastPromptedTimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = PrefsManager(this)
        registerReceivers()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }
        val pkg = event.packageName?.toString() ?: return
        if (pkg.isBlank() || pkg == packageName) return
        if (isSystemOverlayOrIme(pkg)) return

        if (!::prefs.isInitialized) {
            prefs = PrefsManager(this)
        }

        val timing = prefs.relockTiming
        AppLockState.onForegroundPackageChanged(pkg, timing)

        if (!prefs.isProtected) return
        if (!prefs.isAppLocked(pkg)) return
        if (AppLockState.isTemporarilyUnlocked(pkg, timing)) return

        val now = System.currentTimeMillis()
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

    override fun onInterrupt() {
        // No ongoing speech/feedback streams to interrupt.
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceivers()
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
        fun isServiceEnabled(context: Context): Boolean {
            val expectedComponent = ComponentName(context, AppLockAccessibilityService::class.java)
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val enabledList = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            if (enabledList?.any {
                    it.resolveInfo?.serviceInfo?.let { si ->
                        si.packageName == expectedComponent.packageName &&
                            si.name == expectedComponent.className
                    } == true
                } == true
            ) {
                return true
            }

            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            return enabledServices.split(':')
                .mapNotNull { ComponentName.unflattenFromString(it) }
                .any { it == expectedComponent }
        }
    }
}
