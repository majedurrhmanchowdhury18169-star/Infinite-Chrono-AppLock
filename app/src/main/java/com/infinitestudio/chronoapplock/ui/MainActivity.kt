package com.infinitestudio.chronoapplock.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.infinitestudio.chronoapplock.R
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.databinding.ActivityMainBinding
import com.infinitestudio.chronoapplock.service.AppLockMonitorService
import com.infinitestudio.chronoapplock.util.AppSessionTracker
import com.infinitestudio.chronoapplock.util.ClockShiftHelper
import com.infinitestudio.chronoapplock.util.DisguiseManager
import com.infinitestudio.chronoapplock.util.LockModeManager
import com.infinitestudio.chronoapplock.util.PermissionHelper
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Main dashboard for Infinite Chrono: App Lock by INFINITE STUDIO.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager
    private val clockHandler = Handler(Looper.getMainLooper())
    private var suppressSwitchCallbacks = false
    private var hasShownLaunchOverlayPrompt = false
    private var pendingEnableProtection = false
    private var tvShiftClockSubtitle: TextView? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            prefs.breakInCameraEnabled = true
            Toast.makeText(this, "Intruder photo capture enabled", Toast.LENGTH_SHORT).show()
        } else {
            prefs.breakInCameraEnabled = false
            syncUiFromPrefs()
            Toast.makeText(this, "Camera permission required for intruder photos", Toast.LENGTH_SHORT).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        prefs.offerLockNewApps = granted
        syncUiFromPrefs()
        if (!granted) {
            Toast.makeText(this, "Notification permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClockAndPreview()
            clockHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSessionTracker.init(application)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        attachShiftClockRow()
        setupListeners()
        syncUiFromPrefs()

        if (!PermissionHelper.hasOverlayPermission(this)) {
            hasShownLaunchOverlayPrompt = true
            binding.root.post { showOverlayPermissionBottomSheet() }
        }
    }

    override fun onResume() {
        super.onResume()
        if (checkAndEnforceSelfLock()) {
            return
        }

        if (pendingEnableProtection && PermissionHelper.hasAllMonitorPermissions(this)) {
            pendingEnableProtection = false
            prefs.isProtected = true
        }
        syncUiFromPrefs()
        ensureMonitorServiceState()
        updateClockAndPreview()
        clockHandler.removeCallbacks(clockRunnable)
        clockHandler.post(clockRunnable)

        if (!hasShownLaunchOverlayPrompt && !PermissionHelper.hasOverlayPermission(this)) {
            hasShownLaunchOverlayPrompt = true
            showOverlayPermissionBottomSheet()
        }
    }

    override fun onPause() {
        super.onPause()
        clockHandler.removeCallbacks(clockRunnable)
    }

    private fun checkAndEnforceSelfLock(): Boolean {
        if (AppSessionTracker.isSessionLocked) {
            val lockIntent = Intent(this, LockScreenActivity::class.java).apply {
                putExtra(LockScreenActivity.EXTRA_IS_PREVIEW, false)
                putExtra("EXTRA_IS_SELF_LOCK", true)
            }
            startActivity(lockIntent)
            return true
        }
        return false
    }

    private fun attachShiftClockRow() {
        val parent = binding.rowLockMode.parent as? LinearLayout ?: return
        val insertIndex = (parent.indexOfChild(binding.rowEditSecret).takeIf { it >= 0 }
            ?: parent.indexOfChild(binding.rowLockMode)) + 1

        val d = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                binding.rowLockMode.paddingLeft.takeIf { it > 0 } ?: dp(16),
                dp(14),
                binding.rowLockMode.paddingRight.takeIf { it > 0 } ?: dp(16),
                dp(14)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { openShiftClockDialog() }
        }

        val titleView = TextView(this).apply {
            text = "Shift your clock"
            textSize = 15.5f
            setTextColor(binding.tvEditSecretTitle.currentTextColor)
            typeface = binding.tvEditSecretTitle.typeface
        }

        val subView = TextView(this).apply {
            text = ClockShiftHelper.getStatusLabel(this@MainActivity)
            textSize = 13f
            setTextColor(binding.tvEditSecretValue.currentTextColor)
            setPadding(0, dp(2), 0, 0)
        }
        tvShiftClockSubtitle = subView

        row.addView(titleView)
        row.addView(subView)
        parent.addView(
            row,
            insertIndex,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun openShiftClockDialog() {
        ClockShiftHelper.showShiftClockDialog(this) {
            tvShiftClockSubtitle?.text = ClockShiftHelper.getStatusLabel(this)
            updateClockAndPreview()
        }
    }

    private fun setupListeners() {
        binding.btnThemeToggle.setOnClickListener {
            val isCurrentlyNight =
                AppCompatDelegate.getDefaultNightMode() == AppCompatDelegate.MODE_NIGHT_YES
            val nextMode = if (isCurrentlyNight) {
                AppCompatDelegate.MODE_NIGHT_NO
            } else {
                AppCompatDelegate.MODE_NIGHT_YES
            }
            prefs.nightMode = nextMode
            AppCompatDelegate.setDefaultNightMode(nextMode)
        }

        binding.btnTestLock.setOnClickListener {
            val previewIntent = Intent(this, LockScreenActivity::class.java).apply {
                putExtra(LockScreenActivity.EXTRA_IS_PREVIEW, true)
            }
            startActivity(previewIntent)
        }

        binding.tvLiveClock.setOnClickListener {
            openShiftClockDialog()
        }

        binding.switchProtection.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                when {
                    !PermissionHelper.hasOverlayPermission(this) -> {
                        pendingEnableProtection = true
                        suppressSwitchCallbacks = true
                        binding.switchProtection.isChecked = false
                        suppressSwitchCallbacks = false
                        showOverlayPermissionBottomSheet()
                    }
                    !PermissionHelper.hasUsageStatsPermission(this) -> {
                        pendingEnableProtection = true
                        suppressSwitchCallbacks = true
                        binding.switchProtection.isChecked = false
                        suppressSwitchCallbacks = false
                        showUsageAccessDialog()
                    }
                    else -> {
                        prefs.isProtected = true
                        syncProtectionBadge()
                        ensureMonitorServiceState()
                    }
                }
            } else {
                pendingEnableProtection = false
                prefs.isProtected = false
                syncProtectionBadge()
                ensureMonitorServiceState()
            }
        }

        binding.btnFixUsageAccess.setOnClickListener {
            PermissionHelper.openUsageAccessSettings(this)
        }

        binding.cardKeepRunning.setOnClickListener {
            requestBatteryOptimizationExemption()
        }

        binding.cardAppsToLock.setOnClickListener {
            startActivity(Intent(this, AppListActivity::class.java))
        }

        binding.rowLockMode.setOnClickListener {
            startActivity(Intent(this, LockTypeActivity::class.java))
        }

        binding.rowEditSecret.setOnClickListener {
            startActivity(Intent(this, LockTypeActivity::class.java))
        }

        binding.switch24Hour.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            prefs.is24Hour = isChecked
            LockModeManager.set24Hour(this, isChecked)
            updateClockAndPreview()
        }

        binding.rowPinPosition.setOnClickListener {
            prefs.pinPosition = if (prefs.pinPosition == PrefsManager.PinPosition.AFTER) {
                PrefsManager.PinPosition.BEFORE
            } else {
                PrefsManager.PinPosition.AFTER
            }
            syncUiFromPrefs()
            updateClockAndPreview()
        }

        binding.switchReverse.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            prefs.isReversed = isChecked
            LockModeManager.setReverseEnabled(this, isChecked)
            updateClockAndPreview()
        }

        binding.switchBiometric.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                val bm = BiometricManager.from(this)
                val status = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                if (status == BiometricManager.BIOMETRIC_SUCCESS) {
                    prefs.biometricEnabled = true
                } else {
                    suppressSwitchCallbacks = true
                    binding.switchBiometric.isChecked = false
                    suppressSwitchCallbacks = false
                    Toast.makeText(
                        this,
                        "No fingerprint/biometric enrolled on this device",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                prefs.biometricEnabled = false
            }
        }

        binding.rowMasterPin.setOnClickListener { showMasterPinDialog() }
        binding.rowSecurityQuestion.setOnClickListener { showSecurityQuestionDialog() }
        binding.rowRelockTiming.setOnClickListener { showRelockTimingDialog() }

        binding.switchBreakInAlerts.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            prefs.breakInAlertsEnabled = isChecked
        }

        binding.switchBreakInCamera.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    prefs.breakInCameraEnabled = true
                } else {
                    suppressSwitchCallbacks = true
                    binding.switchBreakInCamera.isChecked = false
                    suppressSwitchCallbacks = false
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            } else {
                prefs.breakInCameraEnabled = false
            }
        }

        binding.rowIntruderLogs.setOnClickListener {
            startActivity(Intent(this, IntruderLogActivity::class.java))
        }

        binding.switchOfferNewApps.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    suppressSwitchCallbacks = true
                    binding.switchOfferNewApps.isChecked = false
                    suppressSwitchCallbacks = false
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    return@setOnCheckedChangeListener
                }
            }
            prefs.offerLockNewApps = isChecked
        }

        binding.rowWallpaperTheme.setOnClickListener { showWallpaperThemeDialog() }
        binding.rowTextColor.setOnClickListener { showTextColorDialog() }

        binding.switchVibration.setOnCheckedChangeListener { _, isChecked ->
            if (!suppressSwitchCallbacks) prefs.hapticVibrationEnabled = isChecked
        }

        binding.switchTouchSound.setOnCheckedChangeListener { _, isChecked ->
            if (!suppressSwitchCallbacks) prefs.touchSoundEnabled = isChecked
        }

        binding.switchFakeCrash.setOnCheckedChangeListener { _, isChecked ->
            if (!suppressSwitchCallbacks) prefs.fakeCrashEnabled = isChecked
        }

        binding.rowFakeIcon.setOnClickListener { showFakeIconDialog() }

        binding.switchHideIcon.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                suppressSwitchCallbacks = true
                binding.switchHideIcon.isChecked = false
                suppressSwitchCallbacks = false
                MaterialAlertDialogBuilder(this)
                    .setTitle("Hide App Icon?")
                    .setMessage(
                        "This will remove the launcher icon from your home screen and app drawer. " +
                            "You can still open App Settings from Android Settings -> Apps -> Infinite Chrono."
                    )
                    .setPositiveButton("Hide Icon") { _, _ ->
                        prefs.hideAppIcon = true
                        DisguiseManager.applyLauncherState(this, prefs)
                        syncUiFromPrefs()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                prefs.hideAppIcon = false
                DisguiseManager.applyLauncherState(this, prefs)
                syncUiFromPrefs()
            }
        }

        binding.btnShare.setOnClickListener { shareSupportLink() }
        binding.btnMoreApps.setOnClickListener { shareSupportLink() }
    }

    private fun syncUiFromPrefs() {
        suppressSwitchCallbacks = true

        val hasOverlay = PermissionHelper.hasOverlayPermission(this)
        val hasUsage = PermissionHelper.hasUsageStatsPermission(this)
        val allGranted = hasOverlay && hasUsage

        binding.layoutUsageWarningBanner.visibility = if (hasUsage) View.GONE else View.VISIBLE
        binding.switchProtection.isChecked = prefs.isProtected && allGranted
        syncProtectionBadge()

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoringBattery = pm.isIgnoringBatteryOptimizations(packageName)
        binding.tvKeepRunningSubtitle.text = if (ignoringBattery) {
            getString(R.string.keep_running_active)
        } else {
            getString(R.string.keep_running_subtitle)
        }

        binding.tvLockedCount.text = getString(R.string.apps_to_lock_subtitle, prefs.getLockedCount())

        val activeMode = LockModeManager.getLockMode(this)
        binding.tvLockModeValue.text = "${activeMode.title} — ${activeMode.subtitle}"
        when (activeMode) {
            LockModeManager.LockMode.DYNAMIC_TIME -> {
                binding.tvEditSecretTitle.text = "Dynamic Time Code"
                binding.tvEditSecretValue.text = "Uses live system time automatically"
            }
            LockModeManager.LockMode.PIN_ONLY -> {
                binding.tvEditSecretTitle.text = "Fixed Numeric PIN"
                binding.tvEditSecretValue.text = "Current: ${"•".repeat(LockModeManager.getBasePin(this).length)}"
            }
            LockModeManager.LockMode.ALPHANUMERIC_PASSWORD -> {
                val len = LockModeManager.getAlphaPassword(this).length
                binding.tvEditSecretTitle.text = "Password (A-Z + Number)"
                binding.tvEditSecretValue.text = if (len > 0) "Configured (${"•".repeat(len)})" else "Tap to set password"
            }
            else -> {
                binding.tvEditSecretTitle.text = "Custom Base PIN"
                binding.tvEditSecretValue.text = "Current: ${LockModeManager.getBasePin(this)}"
            }
        }

        tvShiftClockSubtitle?.text = ClockShiftHelper.getStatusLabel(this)

        LockModeManager.set24Hour(this, prefs.is24Hour)
        LockModeManager.setReverseEnabled(this, prefs.isReversed)
        binding.switch24Hour.isChecked = prefs.is24Hour
        binding.tvPinPositionValue.text = prefs.pinPosition.displayName
        binding.switchReverse.isChecked = prefs.isReversed

        binding.switchBiometric.isChecked = prefs.biometricEnabled
        binding.tvMasterPinStatus.text = if (prefs.masterPin.length in 4..6) {
            "Configured (${"•".repeat(prefs.masterPin.length)})"
        } else {
            "Not configured"
        }
        binding.tvSecurityQuestionStatus.text = if (prefs.securityAnswer.isNotBlank()) {
            prefs.securityQuestion
        } else {
            "Not configured"
        }

        binding.tvRelockValue.text = prefs.relockTiming.displayName
        binding.switchBreakInAlerts.isChecked = prefs.breakInAlertsEnabled

        val hasCameraDeclared = PermissionHelper.isCameraDeclaredInManifest(this)
        binding.rowBreakInCamera.visibility = if (hasCameraDeclared) View.VISIBLE else View.GONE
        binding.switchBreakInCamera.isChecked = hasCameraDeclared && prefs.breakInCameraEnabled

        val logCount = prefs.getIntruderLogs().size
        binding.tvIntruderCount.text = "$logCount recorded events"
        binding.switchOfferNewApps.isChecked = prefs.offerLockNewApps

        binding.tvWallpaperValue.text = prefs.lockTheme.displayName
        binding.tvTextColorValue.text = prefs.lockTextColor.displayName
        binding.switchVibration.isChecked = prefs.hapticVibrationEnabled
        binding.switchTouchSound.isChecked = prefs.touchSoundEnabled
        binding.switchFakeCrash.isChecked = prefs.fakeCrashEnabled
        binding.tvFakeIconValue.text = prefs.disguiseIcon.displayName
        binding.switchHideIcon.isChecked = prefs.hideAppIcon

        suppressSwitchCallbacks = false
    }

    private fun syncProtectionBadge() {
        val active = prefs.isProtected && PermissionHelper.hasAllMonitorPermissions(this)
        if (active) {
            binding.tvProtectionStatus.text = getString(R.string.status_protected)
            binding.tvProtectionStatus.setTextColor(
                ContextCompat.getColor(this, R.color.status_protected)
            )
        } else {
            binding.tvProtectionStatus.text = getString(R.string.status_paused)
            binding.tvProtectionStatus.setTextColor(
                ContextCompat.getColor(this, R.color.status_paused)
            )
        }
    }

    private fun ensureMonitorServiceState() {
        if (prefs.isProtected && PermissionHelper.hasAllMonitorPermissions(this)) {
            AppLockMonitorService.startService(this)
        } else {
            AppLockMonitorService.stopService(this)
        }
    }

    private fun showOverlayPermissionBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = LayoutInflater.from(this)
            .inflate(R.layout.bottom_sheet_overlay_permission, null)
        view.findViewById<MaterialButton>(R.id.btnOverlayNotNow).setOnClickListener {
            pendingEnableProtection = false
            dialog.dismiss()
        }
        view.findViewById<MaterialButton>(R.id.btnOverlayOpenSettings).setOnClickListener {
            dialog.dismiss()
            PermissionHelper.openOverlaySettings(this)
        }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showUsageAccessDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.usage_prompt_title)
            .setMessage(R.string.usage_prompt_message)
            .setPositiveButton("Open settings") { _, _ ->
                PermissionHelper.openUsageAccessSettings(this)
            }
            .setNegativeButton("Not now") { _, _ ->
                pendingEnableProtection = false
            }
            .show()
    }

    private fun updateClockAndPreview() {
        val cal = LockModeManager.getShiftedCalendar(this)
        val timePattern = if (prefs.is24Hour) "HH:mm" else "hh:mm"
        val timeText = SimpleDateFormat(timePattern, Locale.getDefault()).format(cal.time)
        val dateText = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(cal.time)

        binding.tvLiveClock.text = timeText
        binding.tvLiveDate.text = dateText

        val activeMode = LockModeManager.getLockMode(this)
        binding.tvActiveModeBadge.text = activeMode.title
        val (prefix, suffix) = LockModeManager.getPreviewCodeForMode(this, activeMode)
        binding.tvExpectedPreview.text = prefix + suffix
    }

    private fun requestBatteryOptimizationExemption() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Battery optimization is already disabled", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching {
            startActivity(intent)
        }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun showMasterPinDialog() {
        showNumericPinInputDialog(
            title = "Set Master Backup PIN (4–6 digits)",
            current = prefs.masterPin,
            minLen = 4,
            maxLen = 6
        ) { newPin ->
            prefs.masterPin = newPin
            syncUiFromPrefs()
            Toast.makeText(this, "Master Backup PIN saved", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showNumericPinInputDialog(
        title: String,
        current: String,
        minLen: Int,
        maxLen: Int,
        onSave: (String) -> Unit
    ) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(maxLen))
            setText(current)
            setSelection(current.length)
            hint = "Enter $minLen–$maxLen digits"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 8)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().trim()
                if (value.length in minLen..maxLen && value.all { it.isDigit() }) {
                    onSave(value)
                } else {
                    Toast.makeText(
                        this,
                        "Please enter $minLen to $maxLen digits",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSecurityQuestionDialog() {
        val etQuestion = EditText(this).apply {
            setText(prefs.securityQuestion)
            hint = "Security question"
        }
        val etAnswer = EditText(this).apply {
            setText(prefs.securityAnswer)
            hint = "Your answer"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 8)
            addView(etQuestion)
            addView(etAnswer)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Security Question Recovery")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val q = etQuestion.text.toString().trim()
                val a = etAnswer.text.toString().trim()
                if (q.isNotBlank() && a.isNotBlank()) {
                    prefs.securityQuestion = q
                    prefs.securityAnswer = a
                    syncUiFromPrefs()
                    Toast.makeText(this, "Security question saved", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Question and answer cannot be empty", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showRelockTimingDialog() {
        val timings = PrefsManager.RelockTiming.values()
        val labels = timings.map { it.displayName }.toTypedArray()
        val currentIdx = timings.indexOf(prefs.relockTiming).coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle("Ask for the code again")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                prefs.relockTiming = timings[which]
                syncUiFromPrefs()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showWallpaperThemeDialog() {
        val themes = PrefsManager.LockTheme.values()
        val labels = themes.map { it.displayName }.toTypedArray()
        val currentIdx = themes.indexOf(prefs.lockTheme).coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle("Lock Screen Wallpaper Theme")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                prefs.lockTheme = themes[which]
                syncUiFromPrefs()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTextColorDialog() {
        val colors = PrefsManager.LockTextColor.values()
        val labels = colors.map { it.displayName }.toTypedArray()
        val currentIdx = colors.indexOf(prefs.lockTextColor).coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle("Clock & Keypad Text Color")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                prefs.lockTextColor = colors[which]
                syncUiFromPrefs()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFakeIconDialog() {
        val icons = PrefsManager.DisguiseIcon.values()
        val labels = icons.map { it.displayName }.toTypedArray()
        val currentIdx = icons.indexOf(prefs.disguiseIcon).coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle("Choose Fake Launcher Icon")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                prefs.disguiseIcon = icons[which]
                prefs.hideAppIcon = false
                DisguiseManager.applyLauncherState(this, prefs)
                syncUiFromPrefs()
                Toast.makeText(
                    this,
                    "Launcher icon switched to ${icons[which].displayName}",
                    Toast.LENGTH_SHORT
                ).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun shareSupportLink() {
        val link = getString(R.string.share_link)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Protect your apps offline with Infinite Chrono: App Lock by INFINITE STUDIO! $link"
            )
        }
        startActivity(Intent.createChooser(shareIntent, "INFINITE STUDIO"))
    }
}
