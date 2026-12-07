package com.lemonsquarexl.autoskillex.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lemonsquarexl.autoskillex.R
import com.lemonsquarexl.autoskillex.accessibility.AutoSkillexAccessibilityService
import com.lemonsquarexl.autoskillex.license.LicenseActivity
import com.lemonsquarexl.autoskillex.license.LicenseManager
import com.lemonsquarexl.autoskillex.model.SkillSlotConstants
import com.lemonsquarexl.autoskillex.overlay.ControlBubbleOverlay
import com.lemonsquarexl.autoskillex.overlay.TargetOverlayManager
import com.lemonsquarexl.autoskillex.state.RotationRepository
import com.lemonsquarexl.autoskillex.ui.OnboardingActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class RotationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var targetOverlayManager: TargetOverlayManager
    private lateinit var floatingAppOverlay: ControlBubbleOverlay

    private var rotationJob: Job? = null
    private var stateObserverJob: Job? = null

    /** 1-based rotation index matching the original AHK script; reset only on fresh Start. */
    private var rotationIndex: Int = 1

    /** Tracks last uptime when trialMinutesLeft() was checked during an active rotation. */
    private var lastTrialCheckUptime: Long = 0L

    override fun onCreate() {
        super.onCreate()
        RotationRepository.init(this)
        LicenseManager.init(this)
        createNotificationChannel()

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        targetOverlayManager = TargetOverlayManager(this, windowManager)
        floatingAppOverlay = ControlBubbleOverlay(
            context = this,
            windowManager = windowManager,
            onStartStopClick = { toggleRotation() },
            onAddTargetClick = { addNextTarget() },
            onAddAllTargetsClick = { addAllTargets() },
            onClearTargetsClick = { clearAllTargets() },
            onToggleAutoLootTargetClick = { toggleAutoLootTarget() },
            onCloseAppClick = {
                stopRotation()
                stopSelf()
            }
        )

        startForegroundWithNotification()
        observeStateForOverlays()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_ROTATION -> startRotation()
            ACTION_STOP_ROTATION -> stopRotation()
            ACTION_TOGGLE_ROTATION -> toggleRotation()
            ACTION_ADD_TARGET -> addNextTarget()
            ACTION_SHOW_FLOATING_APP -> showFloatingApp(expand = true)
            ACTION_SYNC_OVERLAYS -> showFloatingApp(expand = false)
            ACTION_SHUTDOWN -> {
                stopRotation()
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        targetOverlayManager.onConfigurationChanged()
        val state = RotationRepository.state.value
        if (canDrawOverlays()) {
            targetOverlayManager.sync(state)
        }
        floatingAppOverlay.onConfigurationChanged(state)
    }

    override fun onDestroy() {
        rotationJob?.cancel()
        stateObserverJob?.cancel()
        targetOverlayManager.destroyAll()
        floatingAppOverlay.hide()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeStateForOverlays() {
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            RotationRepository.state.collect { state ->
                if (canDrawOverlays()) {
                    val (w, h) = targetOverlayManager.screenSize()
                    RotationRepository.clampAllTargetsToScreen(w, h, targetOverlayManager.targetRadiusPx)
                    targetOverlayManager.sync(state)
                    floatingAppOverlay.update(state)
                }
                updateNotification(state.isRunning, state.activeDelayMs)
            }
        }
    }

    private fun showFloatingApp(expand: Boolean) {
        if (!canDrawOverlays()) return
        val state = RotationRepository.state.value
        targetOverlayManager.sync(state)
        floatingAppOverlay.show(state, expand = expand)
    }

    private fun addNextTarget() {
        if (!canDrawOverlays()) return
        if (RotationRepository.state.value.isRunning) return
        val (w, h) = targetOverlayManager.screenSize()
        RotationRepository.generateTarget(w, h, targetOverlayManager.targetRadiusPx)
    }

    private fun addAllTargets() {
        if (!canDrawOverlays()) return
        if (RotationRepository.state.value.isRunning) return
        val (w, h) = targetOverlayManager.screenSize()
        RotationRepository.generateAllTargets(w, h, targetOverlayManager.targetRadiusPx)
    }

    private fun toggleAutoLootTarget() {
        if (!canDrawOverlays()) return
        if (RotationRepository.state.value.isRunning) return
        val (w, h) = targetOverlayManager.screenSize()
        RotationRepository.toggleAutoLootTarget(w, h, targetOverlayManager.targetRadiusPx)
    }

    private fun clearAllTargets() {
        if (RotationRepository.state.value.isRunning) return
        RotationRepository.clearAllTargets()
    }

    private fun toggleRotation() {
        if (RotationRepository.state.value.isRunning) {
            stopRotation()
        } else {
            startRotation()
        }
    }

    private fun startRotation() {
        if (RotationRepository.state.value.isRunning) return

        if (!LicenseManager.isLicensed() && LicenseManager.trialMinutesLeft() <= 0L) {
            openLicenseScreen(forced = true)
            return
        }

        if (AutoSkillexAccessibilityService.instance == null) {
            Toast.makeText(this, R.string.toast_enable_accessibility, Toast.LENGTH_LONG).show()
            val intent = Intent(this, OnboardingActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            return
        }

        if (RotationRepository.state.value.activeRotationSlots().isEmpty()) {
            Toast.makeText(this, R.string.toast_no_active_targets, Toast.LENGTH_SHORT).show()
        }

        rotationIndex = 1 // Fresh Start resets index = 1
        RotationRepository.setRunning(true)
        if (canDrawOverlays()) {
            targetOverlayManager.sync(RotationRepository.state.value)
        }

        rotationJob?.cancel()
        rotationJob = serviceScope.launch(Dispatchers.Default) {
            // Allow WindowManager to commit FLAG_NOT_TOUCHABLE on target circles before first tap.
            delay(40L)
            runRotationLoop()
        }
    }

    private fun stopRotation() {
        rotationJob?.cancel()
        rotationJob = null
        RotationRepository.setActiveAutoLootCasting(false)
        RotationRepository.setActiveCastingSlot(null)
        RotationRepository.setRunning(false)
    }

    private fun openLicenseScreen(forced: Boolean) {
        floatingAppOverlay.collapseOverlay()
        val intent = Intent(this, LicenseActivity::class.java).apply {
            putExtra(LicenseActivity.EXTRA_FORCED, forced)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private suspend fun ensureTrialStillValid(): Boolean {
        if (LicenseManager.isLicensed()) return true
        val nowUptime = SystemClock.uptimeMillis()
        if (nowUptime - lastTrialCheckUptime < TRIAL_CHECK_INTERVAL_MS) {
            return true
        }
        lastTrialCheckUptime = nowUptime
        if (LicenseManager.trialMinutesLeft() <= 0L) {
            withContext(NonCancellable + Dispatchers.Main) {
                stopRotation()
                openLicenseScreen(forced = true)
            }
            return false
        }
        return true
    }

    /**
     * Skill rotation loop:
     * - Rebuilds enabled slots (1..9,0 order, including AutoHeal slot when AutoHeal is ON) every tick.
     * - Highlights active target with yellow glow while dispatching 80ms tap via AccessibilityService.
     * - Re-arms Delay timer AFTER the tap completes, anchored with SystemClock.uptimeMillis().
     * - When AutoLoot is ON and placed, runs a 10-tap AutoLoot batch at 500ms speed after each executed skill.
     * - Re-checks trialMinutesLeft() every ~30s while unlicensed and stops + opens LicenseActivity at 0.
     */
    private suspend fun runRotationLoop() {
        var skillsSinceAutoLoot = 0
        lastTrialCheckUptime = SystemClock.uptimeMillis()
        while (currentCoroutineContext().isActive && RotationRepository.state.value.isRunning) {
            if (!ensureTrialStillValid()) break
            val tickStartUptime = SystemClock.uptimeMillis()
            val snapshot = RotationRepository.state.value
            val accessibility = AutoSkillexAccessibilityService.instance

            if (accessibility == null) {
                RotationRepository.setActiveCastingSlot(null)
                waitLiveDelayFrom(tickStartUptime, isAutoHealWait = false)
                continue
            }

            val enabledTargets = snapshot.activeRotationSlots()
            if (enabledTargets.isEmpty()) {
                RotationRepository.setActiveCastingSlot(null)
                waitLiveDelayFrom(tickStartUptime, isAutoHealWait = false)
                continue
            }

            if (rotationIndex < 1 || rotationIndex > enabledTargets.size) {
                rotationIndex = 1
            }

            val currentTarget = enabledTargets[rotationIndex - 1]
            val isAutoHealTick = snapshot.autoHealOn && currentTarget.slotId == snapshot.autoHealSlotId
            val isBuffTick = !isAutoHealTick && currentTarget.slotId in snapshot.buffSlotIds
            RotationRepository.setActiveCastingSlot(currentTarget.slotId)

            val (screenW, screenH) = targetOverlayManager.screenSize()
            val isLandscape = screenW > screenH
            val (tapX, tapY) = withContext(Dispatchers.Main) {
                targetOverlayManager.getTargetScreenCenter(currentTarget.slotId)
                    ?: (currentTarget.centerXFor(isLandscape) to currentTarget.centerYFor(isLandscape))
            }

            // Double-tap skill slot (HOLD_MS tap 1 -> SKILL_DOUBLE_TAP_GAP_MS -> HOLD_MS tap 2) to ensure registration.
            withTimeoutOrNull(SkillSlotConstants.HOLD_MS + 1500L) {
                accessibility.tapAt(tapX, tapY, SkillSlotConstants.HOLD_MS)
            }
            if (currentCoroutineContext().isActive && RotationRepository.state.value.isRunning) {
                delay(SkillSlotConstants.SKILL_DOUBLE_TAP_GAP_MS)
                if (currentCoroutineContext().isActive && RotationRepository.state.value.isRunning) {
                    withTimeoutOrNull(SkillSlotConstants.HOLD_MS + 1500L) {
                        accessibility.tapAt(tapX, tapY, SkillSlotConstants.HOLD_MS)
                    }
                }
            }

            RotationRepository.setActiveCastingSlot(null)

            rotationIndex = if (rotationIndex >= enabledTargets.size) 1 else rotationIndex + 1

            val pressFinishedUptime = SystemClock.uptimeMillis()
            waitLiveDelayFrom(pressFinishedUptime, isAutoHealWait = isAutoHealTick)

            val postDelayState = RotationRepository.state.value
            if (!isBuffTick && postDelayState.isRunning && postDelayState.autoLootOn && postDelayState.autoLootTarget.exists) {
                skillsSinceAutoLoot++
                if (skillsSinceAutoLoot >= postDelayState.autoLootEverySkills) {
                    skillsSinceAutoLoot = 0
                    val preLootExtraMs = SkillSlotConstants.autoLootSkillExtraIntervalMs(postDelayState.activeDelayMs)
                    delay(preLootExtraMs)
                    val preLootState = RotationRepository.state.value
                    if (currentCoroutineContext().isActive && preLootState.isRunning && preLootState.autoLootOn && preLootState.autoLootTarget.exists) {
                        runAutoLootBatch(accessibility)
                        val postLootState = RotationRepository.state.value
                        if (currentCoroutineContext().isActive && postLootState.isRunning) {
                            val postLootExtraMs = maxOf(
                                SkillSlotConstants.autoLootSkillExtraIntervalMs(postLootState.activeDelayMs),
                                SkillSlotConstants.autoLootSkillExtraIntervalMs(postLootState.autoLootIntervalMs)
                            )
                            delay(postLootExtraMs)
                        }
                    }
                }
            } else if (!postDelayState.isRunning || !postDelayState.autoLootOn || !postDelayState.autoLootTarget.exists) {
                skillsSinceAutoLoot = 0
            }
        }
    }

    /**
     * Fires configured number of taps on the placed AutoLoot bullseye target at the configured speed
     * after each executed skill while AutoLoot is turned ON.
     */
    private suspend fun runAutoLootBatch(accessibility: AutoSkillexAccessibilityService) {
        var tap = 1
        while (currentCoroutineContext().isActive) {
            if (!ensureTrialStillValid()) break
            val st = RotationRepository.state.value
            if (!st.isRunning || !st.autoLootOn || !st.autoLootTarget.exists) break
            if (tap > st.autoLootTapCount) break

            val (screenW, screenH) = targetOverlayManager.screenSize()
            val isLandscape = screenW > screenH
            val (tapX, tapY) = withContext(Dispatchers.Main) {
                targetOverlayManager.getAutoLootScreenCenter()
                    ?: (st.autoLootTarget.centerXFor(isLandscape) to st.autoLootTarget.centerYFor(isLandscape))
            }

            val intervalMs = st.autoLootIntervalMs.toLong().coerceAtLeast(SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS.toLong())
            val holdMs = minOf(SkillSlotConstants.HOLD_MS, (intervalMs - 10L).coerceAtLeast(15L))

            RotationRepository.setActiveAutoLootCasting(true)
            withTimeoutOrNull(holdMs + 1500L) {
                accessibility.tapAt(tapX, tapY, holdMs)
            }
            RotationRepository.setActiveAutoLootCasting(false)

            val afterTap = RotationRepository.state.value
            if (!currentCoroutineContext().isActive || !afterTap.isRunning || !afterTap.autoLootOn) {
                break
            }
            val postWaitInterval = afterTap.autoLootIntervalMs.toLong()
            val postTapWaitMs = (postWaitInterval - holdMs).coerceAtLeast(1L)
            delay(postTapWaitMs)
            tap++
        }
        RotationRepository.setActiveAutoLootCasting(false)
    }

    /**
     * Waits until `anchorUptime + effectiveDelayMs` using SystemClock.uptimeMillis(), waking up
     * immediately if Cast Speed changes or AutoHeal is toggled off while running.
     */
    private suspend fun waitLiveDelayFrom(anchorUptime: Long, isAutoHealWait: Boolean) {
        while (currentCoroutineContext().isActive && RotationRepository.state.value.isRunning) {
            val st = RotationRepository.state.value
            val baseDelay = st.activeDelayMs.toLong()
            val effectiveDelay = if (isAutoHealWait && st.autoHealOn) {
                maxOf(baseDelay, SkillSlotConstants.AUTO_HEAL_MIN_HOLD_MS + SkillSlotConstants.HOLD_MS)
            } else {
                baseDelay
            }
            val targetUptime = anchorUptime + effectiveDelay
            val remaining = targetUptime - SystemClock.uptimeMillis()
            if (remaining <= 0L) break

            withTimeoutOrNull(remaining) {
                RotationRepository.timerWakeSignal.first()
            }
        }
    }

    private fun canDrawOverlays(): Boolean {
        return Settings.canDrawOverlays(this)
    }

    private fun startForegroundWithNotification() {
        val state = RotationRepository.state.value
        val notification = buildNotification(state.isRunning, state.activeDelayMs)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(isRunning: Boolean, delayMs: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(isRunning, delayMs))
    }

    private fun buildNotification(isRunning: Boolean, delayMs: Int): Notification {
        val showOverlayIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, RotationForegroundService::class.java).apply {
                action = ACTION_SHOW_FLOATING_APP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RotationForegroundService::class.java).apply {
                action = if (isRunning) ACTION_STOP_ROTATION else ACTION_START_ROTATION
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val closeActionIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, RotationForegroundService::class.java).apply {
                action = ACTION_SHUTDOWN
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (isRunning) {
            getString(R.string.notif_running, delayMs)
        } else {
            getString(R.string.notif_stopped)
        }

        val actionTitle = if (isRunning) getString(R.string.stop) else getString(R.string.start)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bolt)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(showOverlayIntent)
            .addAction(0, actionTitle, toggleActionIntent)
            .addAction(0, getString(R.string.close_floating_app), closeActionIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "autoskillex_rotation"
        private const val NOTIFICATION_ID = 1001
        private const val TRIAL_CHECK_INTERVAL_MS = 30_000L

        const val ACTION_START_ROTATION = "com.lemonsquarexl.autoskillex.START_ROTATION"
        const val ACTION_STOP_ROTATION = "com.lemonsquarexl.autoskillex.STOP_ROTATION"
        const val ACTION_TOGGLE_ROTATION = "com.lemonsquarexl.autoskillex.TOGGLE_ROTATION"
        const val ACTION_ADD_TARGET = "com.lemonsquarexl.autoskillex.ADD_TARGET"
        const val ACTION_SHOW_FLOATING_APP = "com.lemonsquarexl.autoskillex.SHOW_FLOATING_APP"
        const val ACTION_SYNC_OVERLAYS = "com.lemonsquarexl.autoskillex.SYNC_OVERLAYS"
        const val ACTION_SHUTDOWN = "com.lemonsquarexl.autoskillex.SHUTDOWN"

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, RotationForegroundService::class.java).apply {
                this.action = action
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
