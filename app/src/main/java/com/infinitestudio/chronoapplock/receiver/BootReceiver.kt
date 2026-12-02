package com.infinitestudio.chronoapplock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.service.AppLockMonitorService
import com.infinitestudio.chronoapplock.util.PermissionHelper

/**
 * Restarts AppLockMonitorService after device reboot when protection and permissions are active.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = PrefsManager(context)
        if (prefs.isProtected && PermissionHelper.hasAllMonitorPermissions(context)) {
            AppLockMonitorService.startService(context)
        }
    }
}
