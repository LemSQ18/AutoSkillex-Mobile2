package com.lemonsquarexl.autoskillex.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.lemonsquarexl.autoskillex.R
import com.lemonsquarexl.autoskillex.accessibility.AutoSkillexAccessibilityService

class OnboardingActivity : AppCompatActivity() {

    private lateinit var tvOverlayStatus: TextView
    private lateinit var btnGrantOverlay: Button
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var btnGrantAccessibility: Button
    private lateinit var tvNotificationStatus: TextView
    private lateinit var btnGrantNotification: Button
    private lateinit var btnContinue: Button

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionStates()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)

        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        btnGrantOverlay = findViewById(R.id.btnGrantOverlay)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        btnGrantAccessibility = findViewById(R.id.btnGrantAccessibility)
        tvNotificationStatus = findViewById(R.id.tvNotificationStatus)
        btnGrantNotification = findViewById(R.id.btnGrantNotification)
        btnContinue = findViewById(R.id.btnContinueToApp)

        btnGrantOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        btnGrantAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnGrantNotification.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        btnContinue.setOnClickListener {
            com.lemonsquarexl.autoskillex.state.RotationRepository.setAccessibilityConnected(isAccessibilityEnabled())
            com.lemonsquarexl.autoskillex.service.RotationForegroundService.sendAction(
                this,
                com.lemonsquarexl.autoskillex.service.RotationForegroundService.ACTION_SHOW_FLOATING_APP
            )
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
    }

    private fun refreshPermissionStates() {
        val overlayGranted = Settings.canDrawOverlays(this)
        val accessibilityGranted = isAccessibilityEnabled()
        val notificationsGranted = isNotificationsGranted()

        tvOverlayStatus.text = if (overlayGranted) getString(R.string.status_granted) else getString(R.string.status_required)
        tvOverlayStatus.setTextColor(
            ContextCompat.getColor(this, if (overlayGranted) R.color.status_green else R.color.status_red)
        )
        btnGrantOverlay.isEnabled = !overlayGranted

        tvAccessibilityStatus.text = if (accessibilityGranted) getString(R.string.status_granted) else getString(R.string.status_required)
        tvAccessibilityStatus.setTextColor(
            ContextCompat.getColor(this, if (accessibilityGranted) R.color.status_green else R.color.status_red)
        )
        btnGrantAccessibility.isEnabled = !accessibilityGranted

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            tvNotificationStatus.text = if (notificationsGranted) getString(R.string.status_granted) else getString(R.string.status_recommended)
            tvNotificationStatus.setTextColor(
                ContextCompat.getColor(this, if (notificationsGranted) R.color.status_green else R.color.status_amber)
            )
            btnGrantNotification.isEnabled = !notificationsGranted
        } else {
            tvNotificationStatus.text = getString(R.string.status_granted)
            tvNotificationStatus.setTextColor(ContextCompat.getColor(this, R.color.status_green))
            btnGrantNotification.isEnabled = false
        }

        btnContinue.isEnabled = overlayGranted && accessibilityGranted
        btnContinue.alpha = if (btnContinue.isEnabled) 1f else 0.5f
    }

    private fun isNotificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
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
