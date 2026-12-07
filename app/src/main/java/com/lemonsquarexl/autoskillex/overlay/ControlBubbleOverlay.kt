package com.lemonsquarexl.autoskillex.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.lemonsquarexl.autoskillex.R
import com.lemonsquarexl.autoskillex.license.LicenseActivity
import com.lemonsquarexl.autoskillex.model.SkillSlot
import com.lemonsquarexl.autoskillex.model.SkillSlotConstants
import com.lemonsquarexl.autoskillex.state.RotationRepository
import com.lemonsquarexl.autoskillex.state.RotationUiState
import kotlin.math.abs
import kotlin.math.roundToInt

class ControlBubbleOverlay(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onStartStopClick: () -> Unit,
    private val onAddTargetClick: () -> Unit,
    private val onAddAllTargetsClick: () -> Unit,
    private val onClearTargetsClick: () -> Unit,
    private val onToggleAutoLootTargetClick: () -> Unit,
    private val onCloseAppClick: () -> Unit
) {
    private var rootView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var isCollapsed = false
    private var isSettingsOpen = false
    private var isHealPickerOpen = false
    private var isBuffPickerOpen = false
    private var suppressSeekBarCallback = false
    private var suppressTargetSizeCallback = false
    private var suppressAutoLootSpeedCallback = false
    private var suppressAutoLootTapsCallback = false
    private var suppressAutoLootEveryCallback = false
    private var lastIsLandscape: Boolean? = null

    private var expandedPanel: View? = null
    private var headerDivider: View? = null
    private var mainFace: View? = null
    private var settingsFace: View? = null
    private var headerStartBtn: TextView? = null
    private var mainStartBtn: TextView? = null
    private var settingsBtn: TextView? = null
    private var addTargetBtn: TextView? = null
    private var addAllBtn: TextView? = null
    private var clearAllBtn: ImageButton? = null
    private var lockSkillBtn: TextView? = null
    private var collapseBtn: ImageButton? = null
    private var closeBtn: TextView? = null
    private var buffsBtn: TextView? = null
    private var autoHealToggleBtn: TextView? = null
    private var healPickerPanel: View? = null
    private var buffPickerPanel: View? = null
    private var seekCastSpeed: SeekBar? = null
    private var tvCastSpeedValue: TextView? = null
    private var tvCastSpeedTag: TextView? = null
    private var defaultCastBtn: TextView? = null
    private var autoLootToggleBtn: TextView? = null
    private var autoLootTargetBtn: ImageButton? = null

    private var seekTargetSize: SeekBar? = null
    private var tvTargetSizeValue: TextView? = null
    private var seekAutoLootSpeed: SeekBar? = null
    private var tvAutoLootSpeedValue: TextView? = null
    private var tvAutoLootSpeedTag: TextView? = null
    private var seekAutoLootTaps: SeekBar? = null
    private var tvAutoLootTapsValue: TextView? = null
    private var seekAutoLootEvery: SeekBar? = null
    private var tvAutoLootEveryValue: TextView? = null
    private var resetTargetSizeBtn: TextView? = null
    private var saveSettingsBtn: TextView? = null
    private var licenseBtn: TextView? = null
    private var settingsBackBtn: TextView? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var resetSaveLabelRunnable: Runnable? = null

    private val slotChips = mutableMapOf<Int, TextView>()
    private val healPickChips = mutableMapOf<Int, TextView>()
    private val buffPickChips = mutableMapOf<Int, TextView>()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    @SuppressLint("InflateParams")
    fun show(state: RotationUiState, expand: Boolean = false) {
        if (expand) {
            isCollapsed = false
        }
        val (screenW, screenH) = screenSize()
        val isLandscape = screenW > screenH
        if (rootView == null) {
            val view = LayoutInflater.from(context).inflate(R.layout.overlay_control_bubble, null)
            bindViews(view)

            val density = context.resources.displayMetrics.density
            val savedPos = if (isLandscape) state.bubbleLandscapePos else state.bubblePortraitPos
            val defaultXY = (10 * density).roundToInt()
            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = savedPos?.first ?: defaultXY
                y = savedPos?.second ?: defaultXY
            }

            wireInteractions(view, layoutParams)
            windowManager.addView(view, layoutParams)
            rootView = view
            params = layoutParams
            lastIsLandscape = isLandscape
        }
        update(state)
    }

    fun onConfigurationChanged(state: RotationUiState) {
        val layoutParams = params ?: return
        val (screenW, screenH) = screenSize()
        val isLandscape = screenW > screenH
        if (lastIsLandscape != isLandscape) {
            lastIsLandscape = isLandscape
            val savedPos = if (isLandscape) state.bubbleLandscapePos else state.bubblePortraitPos
            if (savedPos != null) {
                layoutParams.x = savedPos.first
                layoutParams.y = savedPos.second
            }
        }
        clampToScreen()
    }

    fun update(state: RotationUiState) {
        if (rootView == null) {
            show(state)
            return
        }

        val (screenW, screenH) = screenSize()
        val isLandscape = screenW > screenH
        if (lastIsLandscape != null && lastIsLandscape != isLandscape) {
            lastIsLandscape = isLandscape
            val savedPos = if (isLandscape) state.bubbleLandscapePos else state.bubblePortraitPos
            if (savedPos != null) {
                params?.x = savedPos.first
                params?.y = savedPos.second
            }
        }

        expandedPanel?.visibility = View.VISIBLE
        headerDivider?.visibility = if (isCollapsed) View.GONE else View.VISIBLE
        mainFace?.visibility = if (!isCollapsed && !isSettingsOpen) View.VISIBLE else View.GONE
        settingsFace?.visibility = if (!isCollapsed && isSettingsOpen) View.VISIBLE else View.GONE
        healPickerPanel?.visibility = if (!isCollapsed && !isSettingsOpen && isHealPickerOpen) View.VISIBLE else View.GONE
        buffPickerPanel?.visibility = if (!isCollapsed && !isSettingsOpen && isBuffPickerOpen) View.VISIBLE else View.GONE
        collapseBtn?.rotation = if (isCollapsed) 180f else 0f

        settingsBtn?.setTextColor(
            ContextCompat.getColor(
                context,
                if (isSettingsOpen) R.color.accent_blue_border else R.color.text_muted
            )
        )

        // Skill Rotation 1-0 chips
        state.slots.forEach { slot ->
            renderSlotChip(slot, state)
        }

        // AutoHeal & Buffs row + inline picker highlight
        val hasAutoHeal = state.autoHealSlotId != null
        val isAutoHealCasting = state.isRunning &&
            hasAutoHeal &&
            state.activeCastingSlotId == state.autoHealSlotId
        autoHealToggleBtn?.apply {
            setBackgroundResource(
                when {
                    isAutoHealCasting -> R.drawable.bg_chip_casting
                    hasAutoHeal -> R.drawable.bg_btn_blue
                    else -> R.drawable.bg_btn_surface
                }
            )
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (hasAutoHeal || isAutoHealCasting) R.color.white else R.color.text_muted
                )
            )
        }
        healPickChips.forEach { (slotId, chip) ->
            val selected = slotId == state.autoHealSlotId
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_chip_enabled else R.drawable.bg_chip_disabled
            )
        }
        val hasBuffs = state.buffSlotIds.any { it != state.autoHealSlotId }
        buffsBtn?.apply {
            setBackgroundResource(
                if (hasBuffs) R.drawable.bg_btn_purple else R.drawable.bg_btn_surface
            )
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (hasBuffs) R.color.white else R.color.text_muted
                )
            )
        }
        buffPickChips.forEach { (slotId, chip) ->
            val isAutoHeal = slotId == state.autoHealSlotId
            val isBuff = slotId in state.buffSlotIds && !isAutoHeal
            chip.isEnabled = !isAutoHeal
            chip.alpha = if (isAutoHeal) 0.35f else 1.0f
            chip.setBackgroundResource(
                when {
                    isAutoHeal -> R.drawable.bg_chip_missing
                    isBuff -> R.drawable.bg_chip_buff
                    else -> R.drawable.bg_chip_disabled
                }
            )
        }

        // Add Target + All + Clear All buttons
        val atMax = state.allTargetsPlaced
        addTargetBtn?.apply {
            isEnabled = !atMax && !state.isRunning
            alpha = if (isEnabled) 1.0f else 0.45f
            text = if (atMax) {
                context.getString(R.string.add_target_max)
            } else {
                context.getString(R.string.add_target_count, state.existingTargetCount)
            }
        }
        addAllBtn?.apply {
            isEnabled = !atMax && !state.isRunning
            alpha = if (isEnabled) 1.0f else 0.45f
        }
        clearAllBtn?.apply {
            isEnabled = (state.existingTargetCount > 0 || state.autoLootTarget.exists) && !state.isRunning
            alpha = if (isEnabled && !state.lockSkillOn) 1.0f else 0.45f
        }
        lockSkillBtn?.apply {
            setBackgroundResource(
                if (state.lockSkillOn) R.drawable.bg_btn_blue else R.drawable.bg_btn_surface
            )
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (state.lockSkillOn) R.color.white else R.color.text_muted
                )
            )
        }

        // Cast Speed slider + Default Cast toggle
        tvCastSpeedValue?.text = context.getString(R.string.delay_ms_format, state.activeDelayMs)
        val isFasterCast = state.activeDelayMs <= SkillSlotConstants.FAST_CAST_THRESHOLD_MS
        tvCastSpeedTag?.apply {
            text = context.getString(
                if (isFasterCast) R.string.cast_speed_faster else R.string.cast_speed_slower
            )
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (isFasterCast) R.color.status_green else R.color.status_amber
                )
            )
        }
        seekCastSpeed?.let { bar ->
            val expectedProgress =
                ((state.activeDelayMs - SkillSlotConstants.MIN_DELAY_MS) / SkillSlotConstants.STEP_DELAY_MS)
                    .coerceIn(0, bar.max)
            if (bar.progress != expectedProgress) {
                suppressSeekBarCallback = true
                bar.progress = expectedProgress
                suppressSeekBarCallback = false
            }
        }
        defaultCastBtn?.apply {
            setBackgroundResource(
                if (state.isDefaultCast) R.drawable.bg_btn_blue else R.drawable.bg_btn_surface
            )
            setTextColor(
                ContextCompat.getColor(context, if (state.isDefaultCast) R.color.white else R.color.text_muted)
            )
        }

        // AutoLoot toggle + Bullseye target button
        val isAutoLootCasting = state.isRunning && state.activeAutoLootCasting
        autoLootToggleBtn?.apply {
            setBackgroundResource(
                when {
                    isAutoLootCasting -> R.drawable.bg_chip_casting
                    state.autoLootOn -> R.drawable.bg_btn_blue
                    else -> R.drawable.bg_btn_surface
                }
            )
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (state.autoLootOn || isAutoLootCasting) R.color.white else R.color.text_muted
                )
            )
        }
        autoLootTargetBtn?.apply {
            isEnabled = !state.isRunning
            setBackgroundResource(
                if (state.autoLootTarget.exists) R.drawable.bg_btn_blue else R.drawable.bg_btn_surface
            )
            alpha = if (!state.isRunning) 1.0f else 0.45f
        }

        // Settings: Target Size, AutoLoot Tap Speed, AutoLoot Tap Count sliders
        tvTargetSizeValue?.text = context.getString(R.string.target_size_dp_format, state.targetSizeDp)
        seekTargetSize?.let { bar ->
            val expectedProgress =
                ((state.targetSizeDp - SkillSlotConstants.MIN_TARGET_SIZE_DP) / SkillSlotConstants.STEP_TARGET_SIZE_DP)
                    .coerceIn(0, bar.max)
            if (bar.progress != expectedProgress) {
                suppressTargetSizeCallback = true
                bar.progress = expectedProgress
                suppressTargetSizeCallback = false
            }
        }

        tvAutoLootSpeedValue?.text = context.getString(R.string.delay_ms_format, state.autoLootIntervalMs)
        val isFasterAutoLoot = state.autoLootIntervalMs <= SkillSlotConstants.FAST_AUTO_LOOT_THRESHOLD_MS
        tvAutoLootSpeedTag?.apply {
            text = context.getString(
                if (isFasterAutoLoot) R.string.cast_speed_faster else R.string.cast_speed_slower
            )
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (isFasterAutoLoot) R.color.status_green else R.color.status_amber
                )
            )
        }
        seekAutoLootSpeed?.let { bar ->
            val expectedProgress =
                ((state.autoLootIntervalMs - SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS) /
                    SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS)
                    .coerceIn(0, bar.max)
            if (bar.progress != expectedProgress) {
                suppressAutoLootSpeedCallback = true
                bar.progress = expectedProgress
                suppressAutoLootSpeedCallback = false
            }
        }

        tvAutoLootTapsValue?.text = context.getString(R.string.auto_loot_taps_format, state.autoLootTapCount)
        seekAutoLootTaps?.let { bar ->
            val expectedProgress =
                ((state.autoLootTapCount - SkillSlotConstants.MIN_AUTO_LOOT_TAPS) /
                    SkillSlotConstants.STEP_AUTO_LOOT_TAPS)
                    .coerceIn(0, bar.max)
            if (bar.progress != expectedProgress) {
                suppressAutoLootTapsCallback = true
                bar.progress = expectedProgress
                suppressAutoLootTapsCallback = false
            }
        }

        tvAutoLootEveryValue?.text = if (state.autoLootEverySkills == 1) {
            context.getString(R.string.auto_loot_every_one)
        } else {
            context.getString(R.string.auto_loot_every_many, state.autoLootEverySkills)
        }
        seekAutoLootEvery?.let { bar ->
            val expectedProgress =
                ((state.autoLootEverySkills - SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS) /
                    SkillSlotConstants.STEP_AUTO_LOOT_EVERY_SKILLS)
                    .coerceIn(0, bar.max)
            if (bar.progress != expectedProgress) {
                suppressAutoLootEveryCallback = true
                bar.progress = expectedProgress
                suppressAutoLootEveryCallback = false
            }
        }

        // Start / Stop buttons (mint green + dark text when stopped, crimson + white text when running)
        val running = state.isRunning
        headerStartBtn?.apply {
            text = if (running) context.getString(R.string.stop) else context.getString(R.string.start)
            setBackgroundResource(
                if (running) R.drawable.bg_btn_primary_red else R.drawable.bg_btn_primary_green
            )
            setTextColor(
                ContextCompat.getColor(context, if (running) R.color.white else R.color.text_on_mint)
            )
        }
        mainStartBtn?.apply {
            text = if (running) context.getString(R.string.stop_with_icon) else context.getString(R.string.start_with_icon)
            setBackgroundResource(
                if (running) R.drawable.bg_btn_primary_red else R.drawable.bg_btn_primary_green
            )
            setTextColor(
                ContextCompat.getColor(context, if (running) R.color.white else R.color.text_on_mint)
            )
        }
        rootView?.post { clampToScreen() }
    }

    fun clampToScreen() {
        val view = rootView ?: return
        val layoutParams = params ?: return
        val (screenW, screenH) = screenSize()
        val maxX = (screenW - view.width).coerceAtLeast(0)
        val maxY = (screenH - view.height).coerceAtLeast(0)
        layoutParams.x = layoutParams.x.coerceIn(0, maxX)
        layoutParams.y = layoutParams.y.coerceIn(0, maxY)
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    fun collapseOverlay() {
        isCollapsed = true
        isHealPickerOpen = false
        isBuffPickerOpen = false
        isSettingsOpen = false
        if (rootView != null) {
            update(RotationRepository.state.value)
        }
    }

    fun hide() {
        resetSaveLabelRunnable?.let { mainHandler.removeCallbacks(it) }
        resetSaveLabelRunnable = null
        rootView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
        }
        rootView = null
        params = null
        slotChips.clear()
        healPickChips.clear()
        buffPickChips.clear()
    }

    private fun bindViews(view: View) {
        expandedPanel = view.findViewById(R.id.floatingAppPanel)
        headerDivider = view.findViewById(R.id.floatingHeaderDivider)
        mainFace = view.findViewById(R.id.floatMainFace)
        settingsFace = view.findViewById(R.id.floatSettingsFace)
        headerStartBtn = view.findViewById(R.id.btnFloatHeaderStart)
        mainStartBtn = view.findViewById(R.id.btnFloatMainStart)
        settingsBtn = view.findViewById(R.id.btnFloatSettings)
        addTargetBtn = view.findViewById(R.id.btnFloatAddTarget)
        addAllBtn = view.findViewById(R.id.btnFloatAddAllTargets)
        clearAllBtn = view.findViewById(R.id.btnFloatClearTargets)
        lockSkillBtn = view.findViewById(R.id.btnFloatLockSkill)
        collapseBtn = view.findViewById(R.id.btnFloatCollapse)
        closeBtn = view.findViewById(R.id.btnFloatClose)
        buffsBtn = view.findViewById(R.id.btnFloatBuffs)
        autoHealToggleBtn = view.findViewById(R.id.btnFloatAutoHealToggle)
        healPickerPanel = view.findViewById(R.id.floatHealPickerPanel)
        buffPickerPanel = view.findViewById(R.id.floatBuffPickerPanel)
        seekCastSpeed = view.findViewById(R.id.seekFloatCastSpeed)
        tvCastSpeedValue = view.findViewById(R.id.tvFloatCastSpeedValue)
        tvCastSpeedTag = view.findViewById(R.id.tvFloatCastSpeedTag)
        defaultCastBtn = view.findViewById(R.id.btnFloatDefaultCast)
        autoLootToggleBtn = view.findViewById(R.id.btnFloatAutoLootToggle)
        autoLootTargetBtn = view.findViewById(R.id.btnFloatAutoLootTarget)

        seekTargetSize = view.findViewById(R.id.seekFloatTargetSize)
        tvTargetSizeValue = view.findViewById(R.id.tvFloatTargetSizeValue)
        seekAutoLootSpeed = view.findViewById(R.id.seekFloatAutoLootSpeed)
        tvAutoLootSpeedValue = view.findViewById(R.id.tvFloatAutoLootSpeedValue)
        tvAutoLootSpeedTag = view.findViewById(R.id.tvFloatAutoLootSpeedTag)
        seekAutoLootTaps = view.findViewById(R.id.seekFloatAutoLootTaps)
        tvAutoLootTapsValue = view.findViewById(R.id.tvFloatAutoLootTapsValue)
        seekAutoLootEvery = view.findViewById(R.id.seekFloatAutoLootEvery)
        tvAutoLootEveryValue = view.findViewById(R.id.tvFloatAutoLootEveryValue)
        resetTargetSizeBtn = view.findViewById(R.id.btnFloatResetTargetSize)
        saveSettingsBtn = view.findViewById(R.id.btnFloatSaveSettings)
        licenseBtn = view.findViewById(R.id.btnFloatLicense)
        settingsBackBtn = view.findViewById(R.id.btnFloatSettingsBack)

        seekCastSpeed?.max =
            (SkillSlotConstants.MAX_DELAY_MS - SkillSlotConstants.MIN_DELAY_MS) /
                SkillSlotConstants.STEP_DELAY_MS

        seekTargetSize?.max =
            (SkillSlotConstants.MAX_TARGET_SIZE_DP - SkillSlotConstants.MIN_TARGET_SIZE_DP) /
                SkillSlotConstants.STEP_TARGET_SIZE_DP

        seekAutoLootSpeed?.max =
            (SkillSlotConstants.MAX_AUTO_LOOT_SPEED_MS - SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS) /
                SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS

        seekAutoLootTaps?.max =
            (SkillSlotConstants.MAX_AUTO_LOOT_TAPS - SkillSlotConstants.MIN_AUTO_LOOT_TAPS) /
                SkillSlotConstants.STEP_AUTO_LOOT_TAPS

        seekAutoLootEvery?.max =
            (SkillSlotConstants.MAX_AUTO_LOOT_EVERY_SKILLS - SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS) /
                SkillSlotConstants.STEP_AUTO_LOOT_EVERY_SKILLS

        val chipIds = mapOf(
            1 to R.id.chipSlot1,
            2 to R.id.chipSlot2,
            3 to R.id.chipSlot3,
            4 to R.id.chipSlot4,
            5 to R.id.chipSlot5,
            6 to R.id.chipSlot6,
            7 to R.id.chipSlot7,
            8 to R.id.chipSlot8,
            9 to R.id.chipSlot9,
            0 to R.id.chipSlot0
        )
        chipIds.forEach { (slotId, id) ->
            slotChips[slotId] = view.findViewById(id)
        }

        val healIds = mapOf(
            1 to R.id.healPick1,
            2 to R.id.healPick2,
            3 to R.id.healPick3,
            4 to R.id.healPick4,
            5 to R.id.healPick5,
            6 to R.id.healPick6,
            7 to R.id.healPick7,
            8 to R.id.healPick8,
            9 to R.id.healPick9,
            0 to R.id.healPick0
        )
        healIds.forEach { (slotId, id) ->
            healPickChips[slotId] = view.findViewById(id)
        }

        val buffIds = mapOf(
            1 to R.id.buffPick1,
            2 to R.id.buffPick2,
            3 to R.id.buffPick3,
            4 to R.id.buffPick4,
            5 to R.id.buffPick5,
            6 to R.id.buffPick6,
            7 to R.id.buffPick7,
            8 to R.id.buffPick8,
            9 to R.id.buffPick9,
            0 to R.id.buffPick0
        )
        buffIds.forEach { (slotId, id) ->
            buffPickChips[slotId] = view.findViewById(id)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireInteractions(view: View, layoutParams: WindowManager.LayoutParams) {
        headerStartBtn?.setOnClickListener { onStartStopClick() }
        mainStartBtn?.setOnClickListener { onStartStopClick() }
        addTargetBtn?.setOnClickListener { onAddTargetClick() }
        addAllBtn?.setOnClickListener { onAddAllTargetsClick() }
        clearAllBtn?.setOnClickListener {
            if (RotationRepository.state.value.lockSkillOn) {
                Toast.makeText(context, R.string.toast_targets_locked, Toast.LENGTH_SHORT).show()
            } else {
                onClearTargetsClick()
            }
        }
        lockSkillBtn?.setOnClickListener { RotationRepository.toggleLockSkill() }
        closeBtn?.setOnClickListener { onCloseAppClick() }

        settingsBtn?.setOnClickListener {
            isSettingsOpen = !isSettingsOpen
            isHealPickerOpen = false
            isBuffPickerOpen = false
            update(RotationRepository.state.value)
        }

        settingsBackBtn?.setOnClickListener {
            isSettingsOpen = false
            update(RotationRepository.state.value)
        }

        resetTargetSizeBtn?.setOnClickListener {
            RotationRepository.resetSettingsDefaults()
        }

        saveSettingsBtn?.setOnClickListener {
            val (screenW, screenH) = screenSize()
            RotationRepository.updateBubblePosition(layoutParams.x, layoutParams.y, screenW > screenH)
            val saved = RotationRepository.saveAllSettings()
            if (saved) {
                saveSettingsBtn?.text = context.getString(R.string.settings_saved)
                resetSaveLabelRunnable?.let { mainHandler.removeCallbacks(it) }
                val runnable = Runnable {
                    saveSettingsBtn?.text = context.getString(R.string.save_settings)
                }
                resetSaveLabelRunnable = runnable
                mainHandler.postDelayed(runnable, 1500L)
            }
        }

        licenseBtn?.setOnClickListener {
            collapseOverlay()
            val intent = Intent(context, LicenseActivity::class.java).apply {
                putExtra(LicenseActivity.EXTRA_FORCED, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        }

        collapseBtn?.setOnClickListener {
            if (isCollapsed) {
                isCollapsed = false
                update(RotationRepository.state.value)
            } else {
                collapseOverlay()
            }
        }

        slotChips.forEach { (slotId, chip) ->
            chip.setOnClickListener {
                RotationRepository.toggleSlotEnabled(slotId, allowAutoHealToggle = false)
            }
            chip.setOnLongClickListener {
                val st = RotationRepository.state.value
                val slot = st.slots.firstOrNull { it.slotId == slotId }
                if (slot != null && slot.exists && !st.isRunning && !st.lockSkillOn) {
                    RotationRepository.removeTarget(slotId)
                    true
                } else {
                    false
                }
            }
        }

        buffsBtn?.setOnClickListener {
            isBuffPickerOpen = !isBuffPickerOpen
            if (isBuffPickerOpen) isHealPickerOpen = false
            update(RotationRepository.state.value)
        }

        autoHealToggleBtn?.setOnClickListener {
            isHealPickerOpen = !isHealPickerOpen
            if (isHealPickerOpen) isBuffPickerOpen = false
            update(RotationRepository.state.value)
        }

        healPickChips.forEach { (slotId, chip) ->
            chip.setOnClickListener {
                RotationRepository.toggleAutoHealSlot(slotId)
            }
        }

        buffPickChips.forEach { (slotId, chip) ->
            chip.setOnClickListener {
                RotationRepository.toggleBuffSlot(slotId)
            }
        }

        defaultCastBtn?.setOnClickListener {
            RotationRepository.toggleDefaultCast()
        }

        autoLootToggleBtn?.setOnClickListener {
            RotationRepository.toggleAutoLoot()
            val st = RotationRepository.state.value
            if (st.autoLootOn && !st.autoLootTarget.exists) {
                Toast.makeText(context, R.string.toast_place_autoloot, Toast.LENGTH_SHORT).show()
            }
        }

        autoLootTargetBtn?.setOnClickListener {
            val st = RotationRepository.state.value
            if (st.isRunning) return@setOnClickListener
            if (st.autoLootTarget.exists && st.lockSkillOn) {
                Toast.makeText(context, R.string.toast_targets_locked, Toast.LENGTH_SHORT).show()
            } else {
                onToggleAutoLootTargetClick()
            }
        }

        seekCastSpeed?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || suppressSeekBarCallback) return
                val delayMs = SkillSlotConstants.MIN_DELAY_MS +
                    progress * SkillSlotConstants.STEP_DELAY_MS
                RotationRepository.setDelayMsFromSlider(delayMs)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekTargetSize?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || suppressTargetSizeCallback) return
                val sizeDp = SkillSlotConstants.MIN_TARGET_SIZE_DP +
                    progress * SkillSlotConstants.STEP_TARGET_SIZE_DP
                RotationRepository.setTargetSizeDp(sizeDp)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekAutoLootSpeed?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || suppressAutoLootSpeedCallback) return
                val speedMs = SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS +
                    progress * SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS
                RotationRepository.setAutoLootIntervalMs(speedMs)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekAutoLootTaps?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || suppressAutoLootTapsCallback) return
                val count = SkillSlotConstants.MIN_AUTO_LOOT_TAPS +
                    progress * SkillSlotConstants.STEP_AUTO_LOOT_TAPS
                RotationRepository.setAutoLootTapCount(count)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekAutoLootEvery?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || suppressAutoLootEveryCallback) return
                val skills = SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS +
                    progress * SkillSlotConstants.STEP_AUTO_LOOT_EVERY_SKILLS
                RotationRepository.setAutoLootEverySkills(skills)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val headerDragHandle = view.findViewById<View>(R.id.floatingHeader)
        attachDrag(headerDragHandle, view, layoutParams, onTap = null)
    }

    private fun renderSlotChip(slot: SkillSlot, state: RotationUiState) {
        val chip = slotChips[slot.slotId] ?: return
        val isAutoHealReserved = slot.slotId == state.autoHealSlotId
        val isBuff = !isAutoHealReserved && slot.slotId in state.buffSlotIds
        val isCasting = state.isRunning && state.activeCastingSlotId == slot.slotId

        val bgRes = when {
            isCasting -> R.drawable.bg_chip_casting
            isAutoHealReserved -> R.drawable.bg_chip_missing
            !slot.exists -> R.drawable.bg_chip_missing
            slot.enabled && isBuff -> R.drawable.bg_chip_buff
            slot.enabled -> R.drawable.bg_chip_enabled
            else -> R.drawable.bg_chip_disabled
        }
        chip.setBackgroundResource(bgRes)
        chip.setTextColor(
            ContextCompat.getColor(
                context,
                when {
                    isCasting -> R.color.white
                    isAutoHealReserved -> R.color.text_dim
                    !slot.exists -> R.color.text_dim
                    slot.enabled -> R.color.white
                    else -> R.color.text_muted
                }
            )
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(
        handle: View,
        root: View,
        layoutParams: WindowManager.LayoutParams,
        onTap: (() -> Unit)?
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = layoutParams.x
                    startY = layoutParams.y
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val (screenW, screenH) = screenSize()
                        layoutParams.x = (startX + dx).roundToInt().coerceIn(0, (screenW - root.width).coerceAtLeast(0))
                        layoutParams.y = (startY + dy).roundToInt().coerceIn(0, (screenH - root.height).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(root, layoutParams) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (isDragging) {
                        val (screenW, screenH) = screenSize()
                        RotationRepository.updateBubblePosition(
                            layoutParams.x,
                            layoutParams.y,
                            screenW > screenH
                        )
                    } else {
                        onTap?.invoke()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }
}
