package com.infinitestudio.chronoapplock.util

import android.app.Activity
import android.app.Application
import android.os.Bundle

object AppSessionTracker : Application.ActivityLifecycleCallbacks {
    private var isRegistered = false
    private var startedActivities = 0

    @Volatile
    var isSessionLocked: Boolean = true
        private set

    fun init(application: Application) {
        if (!isRegistered) {
            isRegistered = true
            isSessionLocked = true
            application.registerActivityLifecycleCallbacks(this)
        }
    }

    fun unlockSession() {
        isSessionLocked = false
    }

    fun lockSession() {
        isSessionLocked = true
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !activity.isChangingConfigurations) {
            isSessionLocked = true
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
