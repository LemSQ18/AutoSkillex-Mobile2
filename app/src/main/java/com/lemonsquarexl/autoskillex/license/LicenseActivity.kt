package com.lemonsquarexl.autoskillex.license

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.lemonsquarexl.autoskillex.R
import com.lemonsquarexl.autoskillex.accessibility.AutoSkillexAccessibilityService
import com.lemonsquarexl.autoskillex.databinding.ActivityLicenseBinding
import com.lemonsquarexl.autoskillex.service.RotationForegroundService
import com.lemonsquarexl.autoskillex.state.RotationRepository

class LicenseActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLicenseBinding
    private var isForced: Boolean = false
    private var launchOverlayOnUnlock: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LicenseManager.init(this)

        binding = ActivityLicenseBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isForced = intent.getBooleanExtra(EXTRA_FORCED, false)
        launchOverlayOnUnlock = intent.getBooleanExtra(EXTRA_LAUNCH_ON_UNLOCK, false)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isForced && !LicenseManager.isLicensed()) {
                    val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    startActivity(homeIntent)
                } else {
                    finish()
                }
            }
        })

        val deviceCode = LicenseManager.getDeviceCode()
        binding.tvDeviceCode.text = deviceCode

        binding.btnCopyCode.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.license_your_code), deviceCode))
            Toast.makeText(this, R.string.license_code_copied, Toast.LENGTH_SHORT).show()
        }

        binding.btnShareCode.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.license_share_subject))
                putExtra(Intent.EXTRA_TEXT, deviceCode)
            }
            startActivity(Intent.createChooser(shareIntent, getString(R.string.license_share)))
        }

        binding.btnCloseLicense.setOnClickListener {
            if (!isForced || LicenseManager.isLicensed()) {
                finish()
            }
        }

        binding.etLicenseKey.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptActivation()
                true
            } else {
                false
            }
        }

        binding.btnActivateLicense.setOnClickListener {
            attemptActivation()
        }

        renderState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isForced = intent.getBooleanExtra(EXTRA_FORCED, false)
        launchOverlayOnUnlock = intent.getBooleanExtra(EXTRA_LAUNCH_ON_UNLOCK, false)
        renderState()
    }

    override fun onResume() {
        super.onResume()
        renderState()
    }

    private fun attemptActivation() {
        val enteredKey = binding.etLicenseKey.text?.toString().orEmpty()
        if (LicenseManager.activate(enteredKey)) {
            binding.tvLicenseFeedback.setTextColor(ContextCompat.getColor(this, R.color.status_green))
            binding.tvLicenseFeedback.setText(R.string.license_verified)
            binding.tvLicenseFeedback.visibility = View.VISIBLE
            renderState()
            Toast.makeText(this, R.string.license_verified, Toast.LENGTH_SHORT).show()

            if (launchOverlayOnUnlock && canLaunchFloatingApp()) {
                RotationRepository.setAccessibilityConnected(isAccessibilityEnabled())
                RotationForegroundService.sendAction(this, RotationForegroundService.ACTION_SHOW_FLOATING_APP)
            }
            finish()
        } else {
            binding.tvLicenseFeedback.setTextColor(ContextCompat.getColor(this, R.color.status_red))
            binding.tvLicenseFeedback.setText(R.string.license_invalid_key)
            binding.tvLicenseFeedback.visibility = View.VISIBLE
            Toast.makeText(this, R.string.license_invalid_key, Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderState() {
        val state = LicenseManager.state()
        when (state) {
            is LicenseState.Licensed -> {
                binding.tvLicenseStatus.setText(R.string.license_status_licensed)
                binding.tvLicenseStatus.setTextColor(ContextCompat.getColor(this, R.color.status_green))
                binding.btnActivateLicense.setText(R.string.license_active)
                binding.btnActivateLicense.isEnabled = false
                binding.btnActivateLicense.alpha = 0.55f
                binding.etLicenseKey.isEnabled = false
                binding.etLicenseKey.alpha = 0.6f
                binding.tvForcedNotice.visibility = View.GONE
                binding.btnCloseLicense.visibility = View.VISIBLE
            }

            is LicenseState.Trial -> {
                binding.tvLicenseStatus.text = formatTrialRemaining(state.minutesLeft)
                binding.tvLicenseStatus.setTextColor(ContextCompat.getColor(this, R.color.status_amber))
                binding.btnActivateLicense.setText(R.string.license_activate)
                binding.btnActivateLicense.isEnabled = true
                binding.btnActivateLicense.alpha = 1.0f
                binding.etLicenseKey.isEnabled = true
                binding.etLicenseKey.alpha = 1.0f
                binding.tvForcedNotice.visibility = if (isForced) View.VISIBLE else View.GONE
                binding.btnCloseLicense.visibility = if (isForced) View.GONE else View.VISIBLE
            }

            is LicenseState.Expired -> {
                binding.tvLicenseStatus.text = formatTrialRemaining(0L)
                binding.tvLicenseStatus.setTextColor(ContextCompat.getColor(this, R.color.status_red))
                binding.btnActivateLicense.setText(R.string.license_activate)
                binding.btnActivateLicense.isEnabled = true
                binding.btnActivateLicense.alpha = 1.0f
                binding.etLicenseKey.isEnabled = true
                binding.etLicenseKey.alpha = 1.0f
                binding.tvForcedNotice.visibility = if (isForced) View.VISIBLE else View.GONE
                binding.btnCloseLicense.visibility = if (isForced) View.GONE else View.VISIBLE
            }
        }
    }

    private fun formatTrialRemaining(minutesLeft: Long): String {
        val safe = minutesLeft.coerceAtLeast(0L)
        val days = safe / (24L * 60L)
        val hours = (safe % (24L * 60L)) / 60L
        val mins = safe % 60L
        return getString(R.string.license_status_trial_format, days, hours, mins)
    }

    private fun canLaunchFloatingApp(): Boolean {
        return Settings.canDrawOverlays(this) && isAccessibilityEnabled()
    }

    private fun isAccessibilityEnabled(): Boolean {
        if (AutoSkillexAccessibilityService.instance != null) return true
        val expected = "$packageName/${AutoSkillexAccessibilityService::class.java.name}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    companion object {
        const val EXTRA_FORCED = "extra_forced"
        const val EXTRA_LAUNCH_ON_UNLOCK = "extra_launch_on_unlock"
    }
}
