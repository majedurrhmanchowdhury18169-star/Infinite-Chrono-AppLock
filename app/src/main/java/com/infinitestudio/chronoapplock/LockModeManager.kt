package com.infinitestudio.chronoapplock.util

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object LockModeManager {
    private const val PREF_NAME = "chrono_lock_mode_prefs"
    private const val KEY_MODE = "selected_lock_mode"
    private const val KEY_BASE_PIN = "base_numeric_pin"
    private const val KEY_ALPHA_PASSWORD = "alphanumeric_password"
    private const val KEY_24_HOUR = "use_24_hour_clock"
    private const val KEY_REVERSE = "use_reverse_modifier"

    enum class LockMode(val title: String, val subtitle: String, val isTimeBased: Boolean) {
        DYNAMIC_TIME(
            "Dynamic Lock",
            "Your code is the current time. Nothing to remember.",
            true
        ),
        PIN_PLUS_TIME(
            "Time-Enhanced PIN",
            "Your PIN followed by the current time.",
            true
        ),
        PIN_PLUS_HOUR(
            "PIN + Hour",
            "Your PIN followed by the hour.",
            true
        ),
        PIN_PLUS_MINUTE(
            "PIN + Minute",
            "Your PIN followed by the minute.",
            true
        ),
        PIN_PLUS_DAY(
            "PIN + Day",
            "Your PIN followed by today's date.",
            true
        ),
        PIN_ONLY(
            "PIN-Only",
            "A classic numeric PIN that never changes.",
            false
        ),
        ALPHANUMERIC_PASSWORD(
            "Password (A-Z + Number)",
            "Strong password combining letters (A-Z) and numbers (0-9).",
            false
        )
    }

    fun getLockMode(context: Context): LockMode {
        val saved = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, LockMode.DYNAMIC_TIME.name)
        return try {
            LockMode.valueOf(saved ?: LockMode.DYNAMIC_TIME.name)
        } catch (_: Exception) {
            LockMode.DYNAMIC_TIME
        }
    }

    fun setLockMode(context: Context, mode: LockMode) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .apply()
    }

    fun hasBasePin(context: Context): Boolean {
        return !context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BASE_PIN, "")
            .isNullOrEmpty()
    }

    fun getBasePin(context: Context): String {
        val pin = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BASE_PIN, "")
        return if (pin.isNullOrEmpty()) "12" else pin
    }

    fun setBasePin(context: Context, pin: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BASE_PIN, pin.trim())
            .apply()
    }

    fun hasAlphaPassword(context: Context): Boolean {
        return !context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ALPHA_PASSWORD, "")
            .isNullOrEmpty()
    }

    fun getAlphaPassword(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ALPHA_PASSWORD, "") ?: ""
    }

    fun setAlphaPassword(context: Context, password: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ALPHA_PASSWORD, password)
            .apply()
    }

    fun is24Hour(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_24_HOUR, true)
    }

    fun set24Hour(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_24_HOUR, enabled)
            .apply()
    }

    fun isReverseEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REVERSE, false)
    }

    fun setReverseEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REVERSE, enabled)
            .apply()
    }

    fun isAlphanumericMode(context: Context): Boolean {
        return getLockMode(context) == LockMode.ALPHANUMERIC_PASSWORD
    }

    fun getShiftedCalendar(context: Context): Calendar {
        val cal = Calendar.getInstance()
        val offset = try {
            ClockShiftHelper.getOffsetMinutes(context)
        } catch (_: Exception) {
            0
        }
        cal.add(Calendar.MINUTE, offset)
        return cal
    }

    fun getTimeParts(context: Context): Triple<String, String, String> {
        val cal = getShiftedCalendar(context)
        val hourPattern = if (is24Hour(context)) "HH" else "hh"
        val hourStr = SimpleDateFormat(hourPattern, Locale.US).format(cal.time)
        val minStr = SimpleDateFormat("mm", Locale.US).format(cal.time)
        val dayStr = SimpleDateFormat("dd", Locale.US).format(cal.time)
        return Triple(hourStr, minStr, dayStr)
    }

    fun getPreviewCodeForMode(context: Context, mode: LockMode): Pair<String, String> {
        val pin = getBasePin(context)
        val (hour, minute, day) = getTimeParts(context)
        val reverse = isReverseEnabled(context)

        fun applyRev(text: String): String = if (reverse) text.reversed() else text

        return when (mode) {
            LockMode.DYNAMIC_TIME -> "" to applyRev("$hour$minute")
            LockMode.PIN_PLUS_TIME -> {
                if (reverse) "" to "$pin$hour$minute".reversed()
                else pin to "$hour$minute"
            }
            LockMode.PIN_PLUS_HOUR -> {
                if (reverse) "" to "$pin$hour".reversed()
                else pin to hour
            }
            LockMode.PIN_PLUS_MINUTE -> {
                if (reverse) "" to "$pin$minute".reversed()
                else pin to minute
            }
            LockMode.PIN_PLUS_DAY -> {
                if (reverse) "" to "$pin$day".reversed()
                else pin to day
            }
            LockMode.PIN_ONLY -> {
                val p = if (hasBasePin(context)) pin else "1234"
                "" to applyRev(p)
            }
            LockMode.ALPHANUMERIC_PASSWORD -> {
                val pass = getAlphaPassword(context)
                "" to if (pass.isNotEmpty()) "•".repeat(pass.length) else "Chrono24"
            }
        }
    }

    fun getExpectedCode(context: Context): String {
        val mode = getLockMode(context)
        if (mode == LockMode.ALPHANUMERIC_PASSWORD) {
            return getAlphaPassword(context)
        }
        val (prefix, suffix) = getPreviewCodeForMode(context, mode)
        return prefix + suffix
    }

    fun verifyInput(context: Context, input: String): Boolean {
        val expected = getExpectedCode(context)
        if (expected.isEmpty()) return false
        return input == expected
    }
}
