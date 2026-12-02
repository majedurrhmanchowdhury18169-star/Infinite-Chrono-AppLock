package com.infinitestudio.chronoapplock.data

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import com.infinitestudio.chronoapplock.engine.AppLockState
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * Persists all application preferences and implements the 7-mode Time Password Engine.
 */
class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    enum class LockMode(val displayName: String, val description: String) {
        TIME_ONLY("Dynamic Lock", "Current time (HHmm / hhmm)"),
        PIN_TIME("Time-Enhanced PIN", "Custom PIN + current time"),
        PIN_HOUR("PIN + Hour", "Custom PIN + current hour"),
        PIN_MINUTE("PIN + Minute", "Custom PIN + current minute"),
        PIN_DAY("PIN + Day", "Custom PIN + day of month"),
        PIN_ONLY("Classic PIN", "Fixed numeric PIN"),
        PATTERN("Pattern Lock", "Classic 3x3 dot pattern")
    }

    enum class PinPosition(val displayName: String) {
        BEFORE("Before Time"),
        AFTER("After Time")
    }

    enum class RelockTiming(val key: String, val displayName: String, val durationMs: Long) {
        EVERY_TIME("EVERY_TIME", "Every time", 0L),
        ONE_MIN("1_MIN", "1 minute", 60_000L),
        FIVE_MIN("5_MIN", "5 minutes", 300_000L),
        SCREEN_OFF("SCREEN_OFF", "After screen off", Long.MAX_VALUE);

        companion object {
            fun fromKey(key: String?): RelockTiming =
                values().firstOrNull { it.key == key } ?: EVERY_TIME
        }
    }

    enum class DisguiseIcon(val displayName: String) {
        DEFAULT("Default (Infinite Chrono)"),
        CALCULATOR("Calculator"),
        CLOCK("Clock")
    }

    enum class LockTheme(val displayName: String, val startColor: Int, val endColor: Int) {
        MIDNIGHT_OBSIDIAN("Midnight Obsidian", 0xFF090D16.toInt(), 0xFF132238.toInt()),
        EMERALD_AURORA("Emerald Aurora", 0xFF061B17.toInt(), 0xFF0B3B2E.toInt()),
        DEEP_INDIGO("Deep Indigo", 0xFF0E0B24.toInt(), 0xFF23194D.toInt()),
        WARM_SLATE("Warm Amber Slate", 0xFF1A1614.toInt(), 0xFF33261D.toInt()),
        AMOLED_BLACK("Pure AMOLED Black", 0xFF000000.toInt(), 0xFF050505.toInt())
    }

    enum class LockTextColor(val displayName: String, val colorInt: Int) {
        WHITE("Crisp White", 0xFFFFFFFF.toInt()),
        EMERALD("Emerald Accent", 0xFF00D09C.toInt()),
        CYAN_ICE("Cyan Ice", 0xFF38BDF8.toInt()),
        GOLD("Soft Gold", 0xFFFBBF24.toInt()),
        CORAL("Warm Coral", 0xFFFB7185.toInt())
    }

    data class IntruderEntry(
        val timestamp: Long,
        val targetPackage: String,
        val appName: String,
        val photoPath: String?
    )

    var isProtected: Boolean
        get() = prefs.getBoolean(KEY_IS_PROTECTED, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_PROTECTED, value).apply()

    var nightMode: Int
        get() = prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_YES)
        set(value) = prefs.edit().putInt(KEY_NIGHT_MODE, value).apply()

    var lockMode: LockMode
        get() {
            val name = prefs.getString(KEY_LOCK_MODE, LockMode.PIN_TIME.name)
            return runCatching { LockMode.valueOf(name ?: LockMode.PIN_TIME.name) }
                .getOrDefault(LockMode.PIN_TIME)
        }
        set(value) = prefs.edit().putString(KEY_LOCK_MODE, value.name).apply()

    var is24Hour: Boolean
        get() = prefs.getBoolean(KEY_IS_24_HOUR, true)
        set(value) = prefs.edit().putBoolean(KEY_IS_24_HOUR, value).apply()

    var customPin: String
        get() = prefs.getString(KEY_CUSTOM_PIN, "11") ?: "11"
        set(value) = prefs.edit().putString(KEY_CUSTOM_PIN, value).apply()

    var fixedPin: String
        get() = prefs.getString(KEY_FIXED_PIN, "1234") ?: "1234"
        set(value) = prefs.edit().putString(KEY_FIXED_PIN, value).apply()

    var patternCode: String
        get() = prefs.getString(KEY_PATTERN_CODE, "0-1-2-5-8") ?: "0-1-2-5-8"
        set(value) = prefs.edit().putString(KEY_PATTERN_CODE, value).apply()

    var pinPosition: PinPosition
        get() {
            val name = prefs.getString(KEY_PIN_POSITION, PinPosition.AFTER.name)
            return runCatching { PinPosition.valueOf(name ?: PinPosition.AFTER.name) }
                .getOrDefault(PinPosition.AFTER)
        }
        set(value) = prefs.edit().putString(KEY_PIN_POSITION, value.name).apply()

    var isReversed: Boolean
        get() = prefs.getBoolean(KEY_IS_REVERSED, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_REVERSED, value).apply()

    var biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply()

    var masterPin: String
        get() = prefs.getString(KEY_MASTER_PIN, "0000") ?: "0000"
        set(value) = prefs.edit().putString(KEY_MASTER_PIN, value).apply()

    var securityQuestion: String
        get() = prefs.getString(KEY_SECURITY_QUESTION, "What is your favorite color?")
            ?: "What is your favorite color?"
        set(value) = prefs.edit().putString(KEY_SECURITY_QUESTION, value).apply()

    var securityAnswer: String
        get() = prefs.getString(KEY_SECURITY_ANSWER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SECURITY_ANSWER, value.trim()).apply()

    var relockTiming: RelockTiming
        get() = RelockTiming.fromKey(prefs.getString(KEY_RELOCK_TIMING, RelockTiming.EVERY_TIME.key))
        set(value) = prefs.edit().putString(KEY_RELOCK_TIMING, value.key).apply()

    var breakInAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_BREAK_IN_ALERTS, true)
        set(value) = prefs.edit().putBoolean(KEY_BREAK_IN_ALERTS, value).apply()

    var breakInCameraEnabled: Boolean
        get() = prefs.getBoolean(KEY_BREAK_IN_CAMERA, false)
        set(value) = prefs.edit().putBoolean(KEY_BREAK_IN_CAMERA, value).apply()

    var offerLockNewApps: Boolean
        get() = prefs.getBoolean(KEY_OFFER_LOCK_NEW_APPS, true)
        set(value) = prefs.edit().putBoolean(KEY_OFFER_LOCK_NEW_APPS, value).apply()

    var lockTheme: LockTheme
        get() {
            val name = prefs.getString(KEY_LOCK_THEME, LockTheme.MIDNIGHT_OBSIDIAN.name)
            return runCatching { LockTheme.valueOf(name ?: LockTheme.MIDNIGHT_OBSIDIAN.name) }
                .getOrDefault(LockTheme.MIDNIGHT_OBSIDIAN)
        }
        set(value) = prefs.edit().putString(KEY_LOCK_THEME, value.name).apply()

    var lockTextColor: LockTextColor
        get() {
            val name = prefs.getString(KEY_LOCK_TEXT_COLOR, LockTextColor.WHITE.name)
            return runCatching { LockTextColor.valueOf(name ?: LockTextColor.WHITE.name) }
                .getOrDefault(LockTextColor.WHITE)
        }
        set(value) = prefs.edit().putString(KEY_LOCK_TEXT_COLOR, value.name).apply()

    var hapticVibrationEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_VIBRATION, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC_VIBRATION, value).apply()

    var touchSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_TOUCH_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_TOUCH_SOUND, value).apply()

    var fakeCrashEnabled: Boolean
        get() = prefs.getBoolean(KEY_FAKE_CRASH, false)
        set(value) = prefs.edit().putBoolean(KEY_FAKE_CRASH, value).apply()

    var hideAppIcon: Boolean
        get() = prefs.getBoolean(KEY_HIDE_APP_ICON, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_APP_ICON, value).apply()

    var disguiseIcon: DisguiseIcon
        get() {
            val name = prefs.getString(KEY_DISGUISE_ICON, DisguiseIcon.DEFAULT.name)
            return runCatching { DisguiseIcon.valueOf(name ?: DisguiseIcon.DEFAULT.name) }
                .getOrDefault(DisguiseIcon.DEFAULT)
        }
        set(value) = prefs.edit().putString(KEY_DISGUISE_ICON, value.name).apply()

    fun getLockedPackages(): Set<String> =
        prefs.getStringSet(KEY_LOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet()

    fun isAppLocked(packageName: String): Boolean = getLockedPackages().contains(packageName)

    fun setAppLocked(packageName: String, locked: Boolean) {
        val current = getLockedPackages().toMutableSet()
        if (locked) current.add(packageName) else current.remove(packageName)
        prefs.edit().putStringSet(KEY_LOCKED_PACKAGES, current).apply()
    }

    fun getLockedCount(): Int = getLockedPackages().size

    fun isTemporarilyUnlocked(packageName: String): Boolean =
        AppLockState.isTemporarilyUnlocked(packageName, relockTiming)

    /**
     * Computes the expected unlock code for the active LockMode at the given Calendar time.
     */
    fun computeExpectedCode(calendar: Calendar = Calendar.getInstance()): String {
        val hourInt = if (is24Hour) {
            calendar.get(Calendar.HOUR_OF_DAY)
        } else {
            val h = calendar.get(Calendar.HOUR)
            if (h == 0) 12 else h
        }
        val hour = String.format(Locale.US, "%02d", hourInt)
        val minute = String.format(Locale.US, "%02d", calendar.get(Calendar.MINUTE))
        val day = String.format(Locale.US, "%02d", calendar.get(Calendar.DAY_OF_MONTH))
        val pinBefore = pinPosition == PinPosition.BEFORE

        if (lockMode == LockMode.PATTERN) {
            return patternCode
        }

        val base = when (lockMode) {
            LockMode.TIME_ONLY -> "$hour$minute"
            LockMode.PIN_TIME -> if (pinBefore) "$customPin$hour$minute" else "$hour$minute$customPin"
            LockMode.PIN_HOUR -> if (pinBefore) "$customPin$hour" else "$hour$customPin"
            LockMode.PIN_MINUTE -> if (pinBefore) "$customPin$minute" else "$minute$customPin"
            LockMode.PIN_DAY -> if (pinBefore) "$customPin$day" else "$day$customPin"
            LockMode.PIN_ONLY -> fixedPin
            LockMode.PATTERN -> patternCode
        }

        return if (isReversed) base.reversed() else base
    }

    fun getExpectedPreview(calendar: Calendar = Calendar.getInstance()): String {
        return if (lockMode == LockMode.PATTERN) {
            "(3x3 Pattern)"
        } else {
            "(${computeExpectedCode(calendar)})"
        }
    }

    fun verifyCode(input: String, calendar: Calendar = Calendar.getInstance()): Boolean {
        return input == computeExpectedCode(calendar)
    }

    fun verifyMasterPin(input: String): Boolean {
        val pin = masterPin
        return pin.length in 4..6 && input == pin
    }

    fun verifySecurityAnswer(input: String): Boolean {
        val expected = securityAnswer
        return expected.isNotBlank() && input.trim().equals(expected, ignoreCase = true)
    }

    fun getIntruderLogs(): List<IntruderEntry> {
        val raw = prefs.getString(KEY_INTRUDER_LOGS, "[]") ?: "[]"
        val result = mutableListOf<IntruderEntry>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    IntruderEntry(
                        timestamp = obj.optLong("timestamp", 0L),
                        targetPackage = obj.optString("targetPackage", ""),
                        appName = obj.optString("appName", ""),
                        photoPath = obj.optString("photoPath", "").ifBlank { null }
                    )
                )
            }
        }
        return result.sortedByDescending { it.timestamp }
    }

    fun addIntruderLog(entry: IntruderEntry) {
        val current = getIntruderLogs().toMutableList()
        current.add(0, entry)
        val trimmed = current.take(100)
        val arr = JSONArray()
        for (item in trimmed) {
            val obj = JSONObject().apply {
                put("timestamp", item.timestamp)
                put("targetPackage", item.targetPackage)
                put("appName", item.appName)
                put("photoPath", item.photoPath ?: "")
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_INTRUDER_LOGS, arr.toString()).apply()
    }

    fun clearIntruderLogs() {
        prefs.edit().putString(KEY_INTRUDER_LOGS, "[]").apply()
    }

    companion object {
        private const val PREFS_NAME = "infinite_chrono_prefs"
        private const val KEY_IS_PROTECTED = "is_protected"
        private const val KEY_NIGHT_MODE = "night_mode"
        private const val KEY_LOCK_MODE = "lock_mode"
        private const val KEY_IS_24_HOUR = "is_24_hour"
        private const val KEY_CUSTOM_PIN = "custom_pin"
        private const val KEY_FIXED_PIN = "fixed_pin"
        private const val KEY_PATTERN_CODE = "pattern_code"
        private const val KEY_PIN_POSITION = "pin_position"
        private const val KEY_IS_REVERSED = "is_reversed"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_MASTER_PIN = "master_pin"
        private const val KEY_SECURITY_QUESTION = "security_question"
        private const val KEY_SECURITY_ANSWER = "security_answer"
        private const val KEY_RELOCK_TIMING = "relock_timing"
        private const val KEY_BREAK_IN_ALERTS = "break_in_alerts"
        private const val KEY_BREAK_IN_CAMERA = "break_in_camera"
        private const val KEY_OFFER_LOCK_NEW_APPS = "offer_lock_new_apps"
        private const val KEY_LOCK_THEME = "lock_theme"
        private const val KEY_LOCK_TEXT_COLOR = "lock_text_color"
        private const val KEY_HAPTIC_VIBRATION = "haptic_vibration"
        private const val KEY_TOUCH_SOUND = "touch_sound"
        private const val KEY_FAKE_CRASH = "fake_crash"
        private const val KEY_HIDE_APP_ICON = "hide_app_icon"
        private const val KEY_DISGUISE_ICON = "disguise_icon"
        private const val KEY_LOCKED_PACKAGES = "locked_packages"
        private const val KEY_INTRUDER_LOGS = "intruder_logs"
    }
}
