package com.lemonsquarexl.autoskillex.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import com.lemonsquarexl.autoskillex.accessibility.AutoSkillexAccessibilityService
import com.lemonsquarexl.autoskillex.license.LicenseActivity
import com.lemonsquarexl.autoskillex.license.LicenseManager
import com.lemonsquarexl.autoskillex.service.RotationForegroundService
import com.lemonsquarexl.autoskillex.state.RotationRepository

/**
 * Translucent launcher entry point:
 * - If Overlay or Accessibility permissions are missing, opens OnboardingActivity.
 * - If unlicensed and trial has expired, opens LicenseActivity in forced mode.
 * - Otherwise immediately launches the floating AutoSkillex overlay window and finishes,
 *   leaving the user directly on their game/home screen.
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LicenseManager.init(this)

        if (!hasRequiredPermissions()) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        if (!LicenseManager.isLicensed() && LicenseManager.trialMinutesLeft() <= 0L) {
            val licenseIntent = Intent(this, LicenseActivity::class.java).apply {
                putExtra(LicenseActivity.EXTRA_FORCED, true)
                putExtra(LicenseActivity.EXTRA_LAUNCH_ON_UNLOCK, true)
            }
            startActivity(licenseIntent)
            finish()
            return
        }

        RotationRepository.setAccessibilityConnected(isAccessibilityEnabled())
        RotationForegroundService.sendAction(this, RotationForegroundService.ACTION_SHOW_FLOATING_APP)
        finish()
    }

    private fun hasRequiredPermissions(): Boolean {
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
}
