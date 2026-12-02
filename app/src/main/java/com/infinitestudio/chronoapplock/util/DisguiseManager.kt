package com.infinitestudio.chronoapplock.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.infinitestudio.chronoapplock.data.PrefsManager

/**
 * Switches launcher activity-aliases for Fake Icon disguise or hides the launcher icon entirely.
 */
object DisguiseManager {

    private const val ALIAS_DEFAULT = "com.infinitestudio.chronoapplock.LauncherDefault"
    private const val ALIAS_CALCULATOR = "com.infinitestudio.chronoapplock.LauncherCalculator"
    private const val ALIAS_CLOCK = "com.infinitestudio.chronoapplock.LauncherClock"

    fun applyLauncherState(context: Context, prefs: PrefsManager) {
        val pm = context.packageManager
        val pkg = context.packageName

        val aliases = mapOf(
            PrefsManager.DisguiseIcon.DEFAULT to ComponentName(pkg, ALIAS_DEFAULT),
            PrefsManager.DisguiseIcon.CALCULATOR to ComponentName(pkg, ALIAS_CALCULATOR),
            PrefsManager.DisguiseIcon.CLOCK to ComponentName(pkg, ALIAS_CLOCK)
        )

        if (prefs.hideAppIcon) {
            aliases.values.forEach { component ->
                setComponentState(pm, component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            }
            return
        }

        val target = prefs.disguiseIcon
        aliases.forEach { (iconType, component) ->
            val state = if (iconType == target) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            setComponentState(pm, component, state)
        }
    }

    private fun setComponentState(pm: PackageManager, component: ComponentName, state: Int) {
        runCatching {
            pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }
}
