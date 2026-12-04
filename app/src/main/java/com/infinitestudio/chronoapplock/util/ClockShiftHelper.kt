package com.infinitestudio.chronoapplock.util

import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

object ClockShiftHelper {
    private const val PREF_NAME = "chrono_clock_shift_prefs"
    private const val KEY_OFFSET_MINUTES = "time_offset_minutes"

    fun getOffsetMinutes(context: Context): Int {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_OFFSET_MINUTES, 0)
    }

    fun setOffsetMinutes(context: Context, minutes: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_OFFSET_MINUTES, minutes.coerceIn(-59, 59))
            .apply()
    }

    fun getShiftedTimeDigits(context: Context, customOffset: Int = getOffsetMinutes(context)): String {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.MINUTE, customOffset)
        return SimpleDateFormat("HHmm", Locale.US).format(calendar.time)
    }

    fun getStatusLabel(context: Context): String {
        val offset = getOffsetMinutes(context)
        return when {
            offset < 0 -> "${abs(offset)} min behind"
            offset > 0 -> "$offset min ahead"
            else -> "Real time"
        }
    }

    fun showShiftClockDialog(context: Context, onOffsetUpdated: (Int) -> Unit) {
        val isDark = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val sheetBg = if (isDark) Color.parseColor("#161B22") else Color.parseColor("#FFFFFF")
        val cardBg = if (isDark) Color.parseColor("#21262D") else Color.parseColor("#F4F6F8")
        val selectedBorder = Color.parseColor("#B87333")
        val titleColor = if (isDark) Color.parseColor("#F0F6FC") else Color.parseColor("#111827")
        val subColor = if (isDark) Color.parseColor("#8B949E") else Color.parseColor("#6B7280")
        val accentColor = Color.parseColor("#B87333")
        val tealColor = Color.parseColor("#0D9488")

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val currentOffset = getOffsetMinutes(context)
        var selectedDirection = when {
            currentOffset < 0 -> -1
            currentOffset > 0 -> 1
            else -> 0
        }
        var selectedMinutes = if (currentOffset != 0) abs(currentOffset) else 2

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
            background = GradientDrawable().apply {
                setColor(sheetBg)
                cornerRadius = dp(26).toFloat()
            }
        }

        val badge = TextView(context).apply {
            text = "🕒"
            textSize = 20f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(if (isDark) Color.parseColor("#2D241C") else Color.parseColor("#F5EFE6"))
                cornerRadius = dp(14).toFloat()
            }
        }
        root.addView(badge, LinearLayout.LayoutParams(dp(48), dp(48)))

        val titleView = TextView(context).apply {
            text = "Shift your clock"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(titleColor)
            setPadding(0, dp(16), 0, dp(6))
        }
        root.addView(titleView)

        val descView = TextView(context).apply {
            text = "Make Dynamic Lock harder to guess: your code can run a few minutes behind or ahead of the real time."
            textSize = 14f
            setTextColor(subColor)
            setPadding(0, 0, 0, dp(18))
        }
        root.addView(descView)

        lateinit var behindCard: LinearLayout
        lateinit var aheadCard: LinearLayout
        lateinit var behindSub: TextView
        lateinit var aheadSub: TextView
        lateinit var behindPreview: TextView
        lateinit var aheadPreview: TextView
        lateinit var sliderLabel: TextView
        lateinit var seekBar: SeekBar

        fun updateCardsUI() {
            behindSub.text = "Pre-set, e.g. $selectedMinutes minutes earlier"
            aheadSub.text = "Post-set, e.g. $selectedMinutes minutes later"
            behindPreview.text = getShiftedTimeDigits(context, -selectedMinutes)
            aheadPreview.text = getShiftedTimeDigits(context, selectedMinutes)
            sliderLabel.text = "Offset minutes: $selectedMinutes min"

            behindCard.background = GradientDrawable().apply {
                setColor(cardBg)
                cornerRadius = dp(18).toFloat()
                if (selectedDirection == -1) setStroke(dp(2), selectedBorder)
            }
            aheadCard.background = GradientDrawable().apply {
                setColor(cardBg)
                cornerRadius = dp(18).toFloat()
                if (selectedDirection == 1) setStroke(dp(2), selectedBorder)
            }
        }

        fun buildOptionCard(
            heading: String,
            onSubReady: (TextView) -> Unit,
            onPreviewReady: (TextView) -> Unit,
            onClick: () -> Unit
        ): LinearLayout {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val leftCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            val hView = TextView(context).apply {
                text = heading
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(titleColor)
            }
            val sView = TextView(context).apply {
                textSize = 12.5f
                setTextColor(subColor)
                setPadding(0, dp(2), 0, 0)
            }
            onSubReady(sView)
            leftCol.addView(hView)
            leftCol.addView(sView)

            val pView = TextView(context).apply {
                textSize = 20f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(accentColor)
            }
            onPreviewReady(pView)

            row.addView(leftCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(pView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return row
        }

        behindCard = buildOptionCard(
            heading = "Minutes behind",
            onSubReady = { behindSub = it },
            onPreviewReady = { behindPreview = it }
        ) {
            selectedDirection = -1
            setOffsetMinutes(context, -selectedMinutes)
            updateCardsUI()
            onOffsetUpdated(-selectedMinutes)
        }
        root.addView(behindCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })

        aheadCard = buildOptionCard(
            heading = "Minutes ahead",
            onSubReady = { aheadSub = it },
            onPreviewReady = { aheadPreview = it }
        ) {
            selectedDirection = 1
            setOffsetMinutes(context, selectedMinutes)
            updateCardsUI()
            onOffsetUpdated(selectedMinutes)
        }
        root.addView(aheadCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })

        sliderLabel = TextView(context).apply {
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(subColor)
            setPadding(dp(4), 0, 0, dp(4))
        }
        root.addView(sliderLabel)

        seekBar = SeekBar(context).apply {
            max = 58
            progress = (selectedMinutes - 1).coerceIn(0, 58)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    selectedMinutes = progress + 1
                    if (selectedDirection != 0) {
                        val applied = selectedDirection * selectedMinutes
                        setOffsetMinutes(context, applied)
                        onOffsetUpdated(applied)
                    }
                    updateCardsUI()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(seekBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(16)
        })

        val keepRealBtn = TextView(context).apply {
            text = "Keep the real time"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(tealColor)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                selectedDirection = 0
                setOffsetMinutes(context, 0)
                updateCardsUI()
                onOffsetUpdated(0)
                dialog.dismiss()
            }
        }
        root.addView(keepRealBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        updateCardsUI()
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (context.resources.displayMetrics.widthPixels * 0.92).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setGravity(Gravity.CENTER)
        }
        dialog.show()
    }
}
