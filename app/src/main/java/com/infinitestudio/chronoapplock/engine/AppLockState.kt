package com.infinitestudio.chronoapplock.engine

import com.infinitestudio.chronoapplock.data.PrefsManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks temporary unlock sessions and foreground app transitions in memory.
 */
object AppLockState {

    private val unlockedTimestamps = ConcurrentHashMap<String, Long>()
    @Volatile
    private var lastForegroundPackage: String? = null

    fun markUnlocked(packageName: String) {
        if (packageName.isBlank()) return
        unlockedTimestamps[packageName] = System.currentTimeMillis()
        lastForegroundPackage = packageName
    }

    fun isTemporarilyUnlocked(packageName: String, timing: PrefsManager.RelockTiming): Boolean {
        val unlockedAt = unlockedTimestamps[packageName] ?: return false
        return when (timing) {
            PrefsManager.RelockTiming.EVERY_TIME -> lastForegroundPackage == packageName
            PrefsManager.RelockTiming.ONE_MIN,
            PrefsManager.RelockTiming.FIVE_MIN -> {
                val elapsed = System.currentTimeMillis() - unlockedAt
                if (elapsed <= timing.durationMs) {
                    true
                } else {
                    unlockedTimestamps.remove(packageName)
                    false
                }
            }
            PrefsManager.RelockTiming.SCREEN_OFF -> true
        }
    }

    fun onForegroundPackageChanged(packageName: String, timing: PrefsManager.RelockTiming) {
        val prev = lastForegroundPackage
        if (prev != null && prev != packageName && timing == PrefsManager.RelockTiming.EVERY_TIME) {
            unlockedTimestamps.remove(prev)
        }
        lastForegroundPackage = packageName
    }

    fun onScreenOff() {
        unlockedTimestamps.clear()
        lastForegroundPackage = null
    }

    fun clearAll() {
        unlockedTimestamps.clear()
        lastForegroundPackage = null
    }
}
