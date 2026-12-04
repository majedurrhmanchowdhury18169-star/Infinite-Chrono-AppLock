package com.infinitestudio.chronoapplock.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.infinitestudio.chronoapplock.util.LockModeManager
import com.infinitestudio.chronoapplock.util.LockModeManager.LockMode
import java.text.SimpleDateFormat
import java.util.Locale

class LockTypeActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var heroTimeView: TextView
    private lateinit var heroDateView: TextView
    private lateinit var heroHintView: TextView

    private val cardContainers = mutableMapOf<LockMode, LinearLayout>()
    private val checkIndicators = mutableMapOf<LockMode, TextView>()
    private val previewPrefixViews = mutableMapOf<LockMode, TextView>()
    private val previewSuffixViews = mutableMapOf<LockMode, TextView>()

    private var isDark = false
    private var cardBgColor = Color.WHITE
    private var innerPillColor = Color.parseColor("#F3F5F7")
    private var selectedBorderColor = Color.parseColor("#0D9488")
    private var defaultBorderColor = Color.parseColor("#E5E7EB")

    private val ticker = object : Runnable {
        override fun run() {
            refreshLivePreviews()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)

        isDark = (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val pageBg = if (isDark) Color.parseColor("#0D1117") else Color.parseColor("#F6F8F9")
        cardBgColor = if (isDark) Color.parseColor("#161B22") else Color.parseColor("#FFFFFF")
        innerPillColor = if (isDark) Color.parseColor("#21262D") else Color.parseColor("#F2F4F6")
        selectedBorderColor = Color.parseColor("#169C78")
        defaultBorderColor = if (isDark) Color.parseColor("#30363D") else Color.parseColor("#E6E9EC")

        val primaryText = if (isDark) Color.parseColor("#F0F6FC") else Color.parseColor("#111827")
        val secondaryText = if (isDark) Color.parseColor("#8B949E") else Color.parseColor("#6B7280")
        val amberAccent = Color.parseColor("#D97706")

        val d = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(pageBg)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(28))
        }

        // Top Back Button
        val backBtn = TextView(this).apply {
            text = "←"
            textSize = 24f
            setTextColor(primaryText)
            setPadding(dp(4), dp(4), dp(16), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { finish() }
        }
        root.addView(backBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Header Title & Subtitle
        val titleTv = TextView(this).apply {
            text = "Change lock"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
        }
        root.addView(titleTv)

        val subTv = TextView(this).apply {
            text = "Time-based codes change by themselves, so a glance over your shoulder is useless a minute later."
            textSize = 14f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, dp(16))
        }
        root.addView(subTv)

        // Hero Live Clock Card (matching video reference)
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F2A30"))
                cornerRadius = dp(22).toFloat()
            }
        }

        val liveBadge = TextView(this).apply {
            text = "●  LIVE  ·  YOUR CLOCK IS YOUR KEY"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#34D399"))
            letterSpacing = 0.08f
        }
        heroCard.addView(liveBadge)

        heroTimeView = TextView(this).apply {
            textSize = 48f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, 0)
        }
        heroCard.addView(heroTimeView)

        heroDateView = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.parseColor("#D1FAE5"))
            setPadding(0, dp(2), 0, dp(10))
        }
        heroCard.addView(heroDateView)

        heroHintView = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#9CA3AF"))
        }
        heroCard.addView(heroHintView)

        root.addView(heroCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(20)
        })

        fun addSectionHeader(label: String) {
            val sec = TextView(this).apply {
                text = label
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(secondaryText)
                letterSpacing = 0.08f
                setPadding(dp(4), dp(4), 0, dp(10))
            }
            root.addView(sec)
        }

        fun addModeCard(mode: LockMode, badgeText: String? = null) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                isClickable = true
                isFocusable = true
                setOnClickListener { handleModeClick(mode) }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val iconBox = TextView(this).apply {
                text = when (mode) {
                    LockMode.PIN_ONLY -> "🔢"
                    LockMode.ALPHANUMERIC_PASSWORD -> "🔑"
                    else -> "🕒"
                }
                textSize = 18f
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(if (isDark) Color.parseColor("#2B231D") else Color.parseColor("#F5EFE6"))
                    cornerRadius = dp(12).toFloat()
                }
            }
            topRow.addView(iconBox, LinearLayout.LayoutParams(dp(42), dp(42)))

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
            }

            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val nameTv = TextView(this).apply {
                text = mode.title
                textSize = 16.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(primaryText)
            }
            titleRow.addView(nameTv)

            if (badgeText != null) {
                val badge = TextView(this).apply {
                    text = badgeText
                    textSize = 10f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(amberAccent)
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                    background = GradientDrawable().apply {
                        setColor(if (isDark) Color.parseColor("#332618") else Color.parseColor("#FEF3C7"))
                        cornerRadius = dp(8).toFloat()
                    }
                }
                titleRow.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = dp(8)
                })
            }

            textCol.addView(titleRow)

            val descTv = TextView(this).apply {
                text = mode.subtitle
                textSize = 13f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            }
            textCol.addView(descTv)

            topRow.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val checkCircle = TextView(this).apply {
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            checkIndicators[mode] = checkCircle
            topRow.addView(checkCircle, LinearLayout.LayoutParams(dp(26), dp(26)))

            card.addView(topRow)

            // Inner Example Pill Box ("Code right now   12 1542")
            val exampleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = GradientDrawable().apply {
                    setColor(innerPillColor)
                    cornerRadius = dp(12).toFloat()
                }
            }

            val leftLabel = TextView(this).apply {
                text = if (mode == LockMode.ALPHANUMERIC_PASSWORD) "Format example" else "Code right now"
                textSize = 13f
                setTextColor(secondaryText)
            }
            exampleRow.addView(leftLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val prefixTv = TextView(this).apply {
                textSize = 18f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(primaryText)
            }
            previewPrefixViews[mode] = prefixTv
            exampleRow.addView(prefixTv)

            val suffixTv = TextView(this).apply {
                textSize = 18f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(amberAccent)
            }
            previewSuffixViews[mode] = suffixTv
            exampleRow.addView(suffixTv)

            card.addView(exampleRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })

            cardContainers[mode] = card
            root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            })
        }

        // TIME-BASED Section
        addSectionHeader("TIME-BASED")
        addModeCard(LockMode.DYNAMIC_TIME, "SIGNATURE")
        addModeCard(LockMode.PIN_PLUS_TIME)
        addModeCard(LockMode.PIN_PLUS_HOUR)
        addModeCard(LockMode.PIN_PLUS_MINUTE)
        addModeCard(LockMode.PIN_PLUS_DAY)

        // CLASSIC Section (PIN-Only + A-Z & Number Password)
        addSectionHeader("CLASSIC")
        addModeCard(LockMode.PIN_ONLY)
        addModeCard(LockMode.ALPHANUMERIC_PASSWORD, "A-Z + 0-9")

        scrollView.addView(root)
        setContentView(scrollView)
        refreshLivePreviews()
    }

    private fun handleModeClick(mode: LockMode) {
        val current = LockModeManager.getLockMode(this)
        when (mode) {
            LockMode.DYNAMIC_TIME -> {
                LockModeManager.setLockMode(this, mode)
                refreshLivePreviews()
                Toast.makeText(this, "Dynamic Lock active", Toast.LENGTH_SHORT).show()
            }
            LockMode.PIN_PLUS_TIME,
            LockMode.PIN_PLUS_HOUR,
            LockMode.PIN_PLUS_MINUTE,
            LockMode.PIN_PLUS_DAY -> {
                if (!LockModeManager.hasBasePin(this) || current == mode) {
                    showNumericPinDialog(mode, minLen = 2, maxLen = 6)
                } else {
                    LockModeManager.setLockMode(this, mode)
                    refreshLivePreviews()
                    Toast.makeText(this, "${mode.title} active", Toast.LENGTH_SHORT).show()
                }
            }
            LockMode.PIN_ONLY -> {
                showNumericPinDialog(mode, minLen = 4, maxLen = 8)
            }
            LockMode.ALPHANUMERIC_PASSWORD -> {
                showAlphanumericPasswordDialog()
            }
        }
    }

    private fun showNumericPinDialog(targetMode: LockMode, minLen: Int, maxLen: Int) {
        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        val input = EditText(this).apply {
            hint = "Enter $minLen–$maxLen digit PIN (e.g. 12)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(maxLen))
            if (LockModeManager.hasBasePin(this@LockTypeActivity)) {
                setText(LockModeManager.getBasePin(this@LockTypeActivity))
            }
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Set Numeric PIN")
            .setMessage("This PIN will be used for ${targetMode.title}.")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length < minLen || !pin.all { it.isDigit() }) {
                    Toast.makeText(this, "Please enter $minLen to $maxLen digits", Toast.LENGTH_SHORT).show()
                } else {
                    LockModeManager.setBasePin(this, pin)
                    LockModeManager.setLockMode(this, targetMode)
                    refreshLivePreviews()
                    Toast.makeText(this, "${targetMode.title} saved", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAlphanumericPasswordDialog() {
        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        val passInput = EditText(this).apply {
            hint = "Password (letters A-Z + numbers)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(passInput)

        val confirmInput = EditText(this).apply {
            hint = "Confirm password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(confirmInput)

        val toggleVis = TextView(this).apply {
            text = "Show password"
            textSize = 13f
            setTextColor(Color.parseColor("#0D9488"))
            setPadding(0, (10 * d).toInt(), 0, 0)
            var shown = false
            setOnClickListener {
                shown = !shown
                val type = if (shown) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                passInput.inputType = type
                confirmInput.inputType = type
                passInput.setSelection(passInput.text.length)
                confirmInput.setSelection(confirmInput.text.length)
                text = if (shown) "Hide password" else "Show password"
            }
        }
        container.addView(toggleVis)

        AlertDialog.Builder(this)
            .setTitle("Set Password (A-Z + Number)")
            .setMessage("Must be at least 4 characters and include both letters (A-Z) and numbers (0-9).")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val p1 = passInput.text.toString()
                val p2 = confirmInput.text.toString()
                val hasLetter = p1.any { it.isLetter() }
                val hasDigit = p1.any { it.isDigit() }

                when {
                    p1.length < 4 -> Toast.makeText(this, "Minimum 4 characters required", Toast.LENGTH_SHORT).show()
                    !hasLetter || !hasDigit -> Toast.makeText(this, "Include both A-Z letters and 0-9 numbers", Toast.LENGTH_LONG).show()
                    p1 != p2 -> Toast.makeText(this, "Passwords do not match", Toast.LENGTH_SHORT).show()
                    else -> {
                        LockModeManager.setAlphaPassword(this, p1)
                        LockModeManager.setLockMode(this, LockMode.ALPHANUMERIC_PASSWORD)
                        refreshLivePreviews()
                        Toast.makeText(this, "Password lock enabled", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshLivePreviews() {
        val cal = LockModeManager.getShiftedCalendar(this)
        val clockPattern = if (LockModeManager.is24Hour(this)) "HH:mm" else "hh:mm"
        heroTimeView.text = SimpleDateFormat(clockPattern, Locale.US).format(cal.time)
        heroDateView.text = SimpleDateFormat("EEEE, d MMMM", Locale.US).format(cal.time)

        val currentPin = LockModeManager.getBasePin(this)
        heroHintView.text = "Example codes below use PIN $currentPin and update live."

        val activeMode = LockModeManager.getLockMode(this)
        val d = resources.displayMetrics.density

        for (mode in LockMode.values()) {
            val isSelected = mode == activeMode
            val (prefix, suffix) = LockModeManager.getPreviewCodeForMode(this, mode)
            previewPrefixViews[mode]?.text = prefix
            previewSuffixViews[mode]?.text = suffix

            cardContainers[mode]?.background = GradientDrawable().apply {
                setColor(cardBgColor)
                cornerRadius = 18f * d
                if (isSelected) {
                    setStroke((2 * d).toInt(), selectedBorderColor)
                } else {
                    setStroke((1 * d).toInt(), defaultBorderColor)
                }
            }

            checkIndicators[mode]?.apply {
                if (isSelected) {
                    text = "✓"
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(selectedBorderColor)
                    }
                } else {
                    text = ""
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke((1.5f * d).toInt(), defaultBorderColor)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }
}
