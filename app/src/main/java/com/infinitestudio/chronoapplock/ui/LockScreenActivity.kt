package com.infinitestudio.chronoapplock.ui

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.animation.TranslateAnimation
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.infinitestudio.chronoapplock.ChronoApp
import com.infinitestudio.chronoapplock.R
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.databinding.ActivityLockScreenBinding
import com.infinitestudio.chronoapplock.engine.AppLockState
import com.infinitestudio.chronoapplock.util.HapticsAndSoundHelper
import com.infinitestudio.chronoapplock.util.IntruderCameraHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Lock overlay supporting all 7 Time Password modes, BiometricPrompt, 3-way recovery,
 * break-in alerts/selfies, haptics, and Fake Crash Screen disguise.
 */
class LockScreenActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLockScreenBinding
    private lateinit var prefs: PrefsManager
    private lateinit var haptics: HapticsAndSoundHelper

    private var targetPackage: String = ""
    private var targetAppName: String = "Infinite Chrono: App Lock"
    private var isPreview: Boolean = false

    private val enteredPin = StringBuilder()
    private var consecutiveFailures = 0

    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateLockClock()
            clockHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLockScreenBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        haptics = HapticsAndSoundHelper(this, prefs)

        readLaunchExtras(intent)
        applyVisualTheme()
        setupFakeCrashOverlay()
        setupKeypadAndPattern()
        setupBiometricButton()
        setupRecoveryButton()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isPreview) {
                    finish()
                } else {
                    goHome()
                }
            }
        })

        if (prefs.biometricEnabled && !prefs.fakeCrashEnabled) {
            binding.root.post { showBiometricPrompt() }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            setIntent(intent)
            enteredPin.clear()
            consecutiveFailures = 0
            readLaunchExtras(intent)
            applyVisualTheme()
            setupFakeCrashOverlay()
            refreshPinDots()
        }
    }

    override fun onResume() {
        super.onResume()
        updateLockClock()
        clockHandler.removeCallbacks(clockRunnable)
        clockHandler.post(clockRunnable)
    }

    override fun onPause() {
        super.onPause()
        clockHandler.removeCallbacks(clockRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        haptics.release()
    }

    private fun readLaunchExtras(launchIntent: Intent) {
        isPreview = launchIntent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        targetPackage = launchIntent.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()

        if (isPreview || targetPackage.isBlank()) {
            targetAppName = "Lock Screen Preview"
            binding.ivTargetAppIcon.setImageResource(R.drawable.ic_infinity_mark)
            binding.tvTargetAppName.text = targetAppName
        } else {
            runCatching {
                val info = packageManager.getApplicationInfo(targetPackage, 0)
                targetAppName = packageManager.getApplicationLabel(info).toString()
                binding.ivTargetAppIcon.setImageDrawable(packageManager.getApplicationIcon(info))
            }.onFailure {
                targetAppName = targetPackage
                binding.ivTargetAppIcon.setImageResource(R.drawable.ic_infinity_mark)
            }
            binding.tvTargetAppName.text = targetAppName
        }
    }

    private fun applyVisualTheme() {
        val theme = prefs.lockTheme
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(theme.startColor, theme.endColor)
        )
        binding.lockRoot.background = gradient

        val textColor = prefs.lockTextColor.colorInt
        binding.tvTargetAppName.setTextColor(textColor)
        binding.tvLockClock.setTextColor(textColor)
        binding.patternLockView.setAccentColor(textColor)

        val keys = listOf(
            binding.key0, binding.key1, binding.key2, binding.key3, binding.key4,
            binding.key5, binding.key6, binding.key7, binding.key8, binding.key9
        )
        keys.forEach { it.setTextColor(textColor) }
    }

    private fun setupFakeCrashOverlay() {
        if (prefs.fakeCrashEnabled) {
            binding.layoutFakeCrashOverlay.visibility = View.VISIBLE
            binding.tvFakeCrashMessage.text =
                "Unfortunately, $targetAppName has stopped unexpectedly."
            binding.btnFakeCrashClose.setOnClickListener {
                if (isPreview) finish() else goHome()
            }
            binding.btnFakeCrashAppInfo.setOnClickListener {
                if (isPreview) finish() else goHome()
            }
            binding.tvFakeCrashTitle.setOnLongClickListener {
                haptics.onKeyPress()
                binding.layoutFakeCrashOverlay.visibility = View.GONE
                if (prefs.biometricEnabled) {
                    showBiometricPrompt()
                }
                true
            }
        } else {
            binding.layoutFakeCrashOverlay.visibility = View.GONE
        }
    }

    private fun setupKeypadAndPattern() {
        val isPattern = prefs.lockMode == PrefsManager.LockMode.PATTERN
        if (isPattern) {
            binding.layoutPinDots.visibility = View.GONE
            binding.layoutKeypad.visibility = View.GONE
            binding.patternLockView.visibility = View.VISIBLE
            binding.tvLockPrompt.text = "Draw pattern to unlock"

            binding.patternLockView.onPatternListener = object : PatternLockView.OnPatternListener {
                override fun onPatternStart() {
                    haptics.onKeyPress()
                }

                override fun onPatternComplete(pattern: String) {
                    if (prefs.verifyCode(pattern)) {
                        unlockSuccess()
                    } else {
                        binding.patternLockView.setErrorState()
                        onFailedAttempt()
                    }
                }
            }
        } else {
            binding.layoutPinDots.visibility = View.VISIBLE
            binding.layoutKeypad.visibility = View.VISIBLE
            binding.patternLockView.visibility = View.GONE
            binding.tvLockPrompt.text = "Enter ${prefs.lockMode.displayName}"

            val digitButtons = listOf(
                binding.key0 to "0",
                binding.key1 to "1",
                binding.key2 to "2",
                binding.key3 to "3",
                binding.key4 to "4",
                binding.key5 to "5",
                binding.key6 to "6",
                binding.key7 to "7",
                binding.key8 to "8",
                binding.key9 to "9"
            )
            digitButtons.forEach { (view, digit) ->
                view.setOnClickListener { onDigitPressed(digit) }
            }

            binding.btnBackspace.setOnClickListener {
                if (enteredPin.isNotEmpty()) {
                    haptics.onKeyPress()
                    enteredPin.deleteCharAt(enteredPin.length - 1)
                    refreshPinDots()
                }
            }

            refreshPinDots()
        }
    }

    private fun onDigitPressed(digit: String) {
        val expectedLength = prefs.computeExpectedCode().length.coerceAtLeast(1)
        if (enteredPin.length >= expectedLength) return

        haptics.onKeyPress()
        enteredPin.append(digit)
        refreshPinDots()

        if (enteredPin.length == expectedLength) {
            val code = enteredPin.toString()
            if (prefs.verifyCode(code)) {
                unlockSuccess()
            } else {
                onFailedAttempt()
            }
        }
    }

    private fun refreshPinDots() {
        val expectedLength = prefs.computeExpectedCode().length.coerceAtLeast(1)
        binding.layoutPinDots.removeAllViews()
        val dotSize = (14 * resources.displayMetrics.density).toInt()
        val margin = (6 * resources.displayMetrics.density).toInt()

        for (i in 0 until expectedLength) {
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    marginStart = margin
                    marginEnd = margin
                }
                setBackgroundResource(
                    if (i < enteredPin.length) {
                        R.drawable.bg_lock_dot_filled
                    } else {
                        R.drawable.bg_lock_dot_empty
                    }
                )
            }
            binding.layoutPinDots.addView(dot)
        }
    }

    private fun onFailedAttempt() {
        haptics.onError()
        consecutiveFailures++
        enteredPin.clear()
        refreshPinDots()

        val shake = TranslateAnimation(-18f, 18f, 0f, 0f).apply {
            duration = 60L
            repeatCount = 4
            repeatMode = TranslateAnimation.REVERSE
        }
        if (prefs.lockMode == PrefsManager.LockMode.PATTERN) {
            binding.patternLockView.startAnimation(shake)
        } else {
            binding.layoutPinDots.startAnimation(shake)
        }

        binding.tvLockPrompt.text = "Incorrect code ($consecutiveFailures)"

        if (consecutiveFailures >= 3 && prefs.breakInAlertsEnabled) {
            consecutiveFailures = 0
            recordBreakInAttempt()
        }
    }

    private fun recordBreakInAttempt() {
        val timestamp = System.currentTimeMillis()
        val pkg = if (targetPackage.isBlank()) packageName else targetPackage
        val name = targetAppName

        if (prefs.breakInCameraEnabled) {
            IntruderCameraHelper.captureFrontPhoto(applicationContext) { photoPath ->
                saveAndNotifyBreakIn(timestamp, pkg, name, photoPath)
            }
        } else {
            saveAndNotifyBreakIn(timestamp, pkg, name, null)
        }
    }

    private fun saveAndNotifyBreakIn(
        timestamp: Long,
        pkg: String,
        appName: String,
        photoPath: String?
    ) {
        prefs.addIntruderLog(
            PrefsManager.IntruderEntry(
                timestamp = timestamp,
                targetPackage = pkg,
                appName = appName,
                photoPath = photoPath
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val logIntent = Intent(this, IntruderLogActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            timestamp.toInt(),
            logIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, ChronoApp.CHANNEL_BREAK_IN)
            .setSmallIcon(R.drawable.ic_intruder)
            .setContentTitle("Break-in alert: $appName")
            .setContentText("3 consecutive failed unlock attempts detected")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(timestamp.toInt(), notification)
    }

    private fun setupBiometricButton() {
        val bm = BiometricManager.from(this)
        val available = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS

        if (prefs.biometricEnabled && available) {
            binding.btnBiometric.visibility = View.VISIBLE
            binding.btnBiometric.setOnClickListener { showBiometricPrompt() }
        } else {
            binding.btnBiometric.visibility = View.INVISIBLE
        }
    }

    private fun showBiometricPrompt() {
        val bm = BiometricManager.from(this)
        val available = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
        if (!available) return

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock $targetAppName")
            .setSubtitle("Verify your fingerprint or biometric credential")
            .setNegativeButtonText("Use Code")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    unlockSuccess()
                }
            }
        )
        prompt.authenticate(promptInfo)
    }

    private fun setupRecoveryButton() {
        binding.btnForgotCode.setOnClickListener {
            showRecoveryDialog()
        }
    }

    private fun showRecoveryDialog() {
        val options = arrayOf("Unlock with Master PIN", "Answer Security Question")
        MaterialAlertDialogBuilder(this)
            .setTitle("Recover Access")
            .setItems(options) { _, which ->
                if (which == 0) {
                    showMasterPinUnlockDialog()
                } else {
                    showSecurityQuestionUnlockDialog()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMasterPinUnlockDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(6))
            hint = "Enter 4–6 digit Master PIN"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 8)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Master Backup PIN")
            .setView(container)
            .setPositiveButton("Unlock") { _, _ ->
                val pin = input.text.toString().trim()
                if (prefs.verifyMasterPin(pin)) {
                    unlockSuccess()
                } else {
                    onFailedAttempt()
                    Toast.makeText(this, "Invalid Master PIN", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSecurityQuestionUnlockDialog() {
        if (prefs.securityAnswer.isBlank()) {
            Toast.makeText(
                this,
                "Security question is not configured yet",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val tvQuestion = TextView(this).apply {
            text = prefs.securityQuestion
            textSize = 15f
            setPadding(0, 0, 0, 16)
        }
        val etAnswer = EditText(this).apply {
            hint = "Your answer"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 8)
            addView(tvQuestion)
            addView(etAnswer)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Security Question")
            .setView(container)
            .setPositiveButton("Unlock") { _, _ ->
                val answer = etAnswer.text.toString()
                if (prefs.verifySecurityAnswer(answer)) {
                    unlockSuccess()
                } else {
                    onFailedAttempt()
                    Toast.makeText(this, "Incorrect security answer", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateLockClock() {
        val cal = Calendar.getInstance()
        val timePattern = if (prefs.is24Hour) "HH:mm" else "hh:mm"
        binding.tvLockClock.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(cal.time)
        binding.tvLockDate.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(cal.time)
    }

    private fun unlockSuccess() {
        if (!isPreview && targetPackage.isNotBlank()) {
            AppLockState.markUnlocked(targetPackage)
        } else if (isPreview) {
            Toast.makeText(this, "Preview unlocked!", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
        const val EXTRA_IS_PREVIEW = "extra_is_preview"
    }
}
