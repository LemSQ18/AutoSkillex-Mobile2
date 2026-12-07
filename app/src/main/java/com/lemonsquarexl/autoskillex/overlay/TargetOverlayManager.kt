package com.lemonsquarexl.autoskillex.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.lemonsquarexl.autoskillex.R
import com.lemonsquarexl.autoskillex.model.AutoLootTarget
import com.lemonsquarexl.autoskillex.model.SkillSlot
import com.lemonsquarexl.autoskillex.model.SkillSlotConstants
import com.lemonsquarexl.autoskillex.state.RotationRepository
import com.lemonsquarexl.autoskillex.state.RotationUiState
import kotlin.math.abs
import kotlin.math.roundToInt

class TargetOverlayManager(
    private val context: Context,
    private val windowManager: WindowManager
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private var currentSizeDp: Int = SkillSlotConstants.DEFAULT_TARGET_SIZE_DP

    private val targetSizePx: Int
        get() = (context.resources.displayMetrics.density * currentSizeDp).roundToInt()

    val targetRadiusPx: Float
        get() = targetSizePx / 2f

    private data class TargetHolder(
        val root: View,
        val label: TextView?,
        val iconView: ImageView?,
        val params: WindowManager.LayoutParams
    )

    private val holders = mutableMapOf<Int, TargetHolder>()

    fun screenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    fun sync(state: RotationUiState) {
        currentSizeDp = state.targetSizeDp
        val sizePx = targetSizePx
        val radiusPx = targetRadiusPx
        val (screenW, screenH) = screenSize()
        val isLandscape = screenW > screenH

        val existingIds = state.slots.filter { it.exists }.map { it.slotId }.toMutableSet()
        if (state.autoLootTarget.exists) {
            existingIds.add(AUTOLOOT_VIEW_ID)
        }

        val toRemove = holders.keys.filter { it !in existingIds }
        toRemove.forEach { viewId ->
            holders.remove(viewId)?.let { holder ->
                runCatching { windowManager.removeView(holder.root) }
                    .onFailure { runCatching { windowManager.removeViewImmediate(holder.root) } }
            }
        }

        state.slots.filter { it.exists }.forEach { slot ->
            val holder = holders[slot.slotId] ?: createSkillTargetView(slot, state.isRunning, sizePx, radiusPx, isLandscape).also {
                holders[slot.slotId] = it
            }
            updateSkillTargetHolder(holder, slot, state, screenW, screenH, isLandscape, sizePx, radiusPx)
        }

        if (state.autoLootTarget.exists) {
            val holder = holders[AUTOLOOT_VIEW_ID] ?: createAutoLootTargetView(state.autoLootTarget, state.isRunning, sizePx, radiusPx, isLandscape).also {
                holders[AUTOLOOT_VIEW_ID] = it
            }
            updateAutoLootHolder(holder, state.autoLootTarget, state, screenW, screenH, isLandscape, sizePx, radiusPx)
        }
    }

    fun onConfigurationChanged() {
        val (screenW, screenH) = screenSize()
        RotationRepository.clampAllTargetsToScreen(screenW, screenH, targetRadiusPx)
    }

    fun getTargetScreenCenter(slotId: Int): Pair<Float, Float>? {
        val holder = holders[slotId] ?: return null
        val loc = IntArray(2)
        holder.root.getLocationOnScreen(loc)
        val w = if (holder.root.width > 0) holder.root.width else targetSizePx
        val h = if (holder.root.height > 0) holder.root.height else targetSizePx
        return (loc[0] + w / 2f) to (loc[1] + h / 2f)
    }

    fun getAutoLootScreenCenter(): Pair<Float, Float>? = getTargetScreenCenter(AUTOLOOT_VIEW_ID)

    fun destroyAll() {
        holders.values.forEach { holder ->
            runCatching { windowManager.removeView(holder.root) }
                .onFailure { runCatching { windowManager.removeViewImmediate(holder.root) } }
        }
        holders.clear()
    }

    private fun updateSkillTargetHolder(
        holder: TargetHolder,
        slot: SkillSlot,
        state: RotationUiState,
        screenW: Int,
        screenH: Int,
        isLandscape: Boolean,
        sizePx: Int,
        radiusPx: Float
    ) {
        updateHolderLayout(
            holder,
            slot.centerXFor(isLandscape),
            slot.centerYFor(isLandscape),
            state.isRunning,
            screenW,
            screenH,
            sizePx,
            radiusPx
        )

        val inRotation = state.isSlotInRotation(slot)
        val isBuff = slot.slotId in state.buffSlotIds && slot.slotId != state.autoHealSlotId
        val isCasting = state.isRunning && state.activeCastingSlotId == slot.slotId
        val bgRes = when {
            isCasting -> R.drawable.bg_target_casting
            inRotation && isBuff -> R.drawable.bg_target_buff
            inRotation -> R.drawable.bg_target_enabled
            else -> R.drawable.bg_target_disabled
        }
        holder.label?.apply {
            setBackgroundResource(bgRes)
            text = slot.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (currentSizeDp * 0.34f).coerceIn(11f, 22f))
        }

        // Keep running overlay alpha <= 0.72f (below Android 12+ 0.80f obscuring-touch block limit)
        holder.root.alpha = when {
            isCasting -> 0.72f
            state.isRunning -> 0.38f
            inRotation -> 0.92f
            else -> 0.70f
        }
    }

    private fun updateAutoLootHolder(
        holder: TargetHolder,
        loot: AutoLootTarget,
        state: RotationUiState,
        screenW: Int,
        screenH: Int,
        isLandscape: Boolean,
        sizePx: Int,
        radiusPx: Float
    ) {
        updateHolderLayout(
            holder,
            loot.centerXFor(isLandscape),
            loot.centerYFor(isLandscape),
            state.isRunning,
            screenW,
            screenH,
            sizePx,
            radiusPx
        )

        val isCasting = state.isRunning && state.activeAutoLootCasting
        val bgRes = when {
            isCasting -> R.drawable.bg_target_casting
            state.autoLootOn -> R.drawable.bg_target_enabled
            else -> R.drawable.bg_target_disabled
        }
        holder.iconView?.apply {
            setBackgroundResource(bgRes)
            val pad = (sizePx * 0.22f).roundToInt().coerceIn(6, 18)
            setPadding(pad, pad, pad, pad)
        }

        holder.root.alpha = when {
            isCasting -> 0.72f
            state.isRunning -> 0.38f
            state.autoLootOn -> 0.92f
            else -> 0.70f
        }
    }

    private fun updateHolderLayout(
        holder: TargetHolder,
        centerX: Float,
        centerY: Float,
        isRunning: Boolean,
        screenW: Int,
        screenH: Int,
        sizePx: Int,
        radiusPx: Float
    ) {
        val maxX = (screenW - sizePx).coerceAtLeast(0)
        val maxY = (screenH - sizePx).coerceAtLeast(0)
        val desiredX = (centerX - radiusPx).roundToInt().coerceIn(0, maxX)
        val desiredY = (centerY - radiusPx).roundToInt().coerceIn(0, maxY)

        val desiredFlags = flagsForMode(isRunning)
        val layoutChanged = holder.params.width != sizePx ||
            holder.params.height != sizePx ||
            holder.params.x != desiredX ||
            holder.params.y != desiredY ||
            holder.params.flags != desiredFlags

        if (layoutChanged) {
            holder.params.width = sizePx
            holder.params.height = sizePx
            holder.params.x = desiredX
            holder.params.y = desiredY
            holder.params.flags = desiredFlags
            runCatching { windowManager.updateViewLayout(holder.root, holder.params) }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun createSkillTargetView(
        slot: SkillSlot,
        isRunning: Boolean,
        sizePx: Int,
        radiusPx: Float,
        isLandscape: Boolean
    ): TargetHolder {
        val root = LayoutInflater.from(context).inflate(R.layout.overlay_skill_target, null)
        val label = root.findViewById<TextView>(R.id.tvTargetLabel)
        label.text = slot.label

        val params = buildTargetParams(
            slot.centerXFor(isLandscape),
            slot.centerYFor(isLandscape),
            isRunning,
            sizePx,
            radiusPx
        )

        val holder = TargetHolder(root, label, null, params)
        attachDragTouchListener(holder, slot.slotId)
        windowManager.addView(root, params)
        return holder
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun createAutoLootTargetView(
        loot: AutoLootTarget,
        isRunning: Boolean,
        sizePx: Int,
        radiusPx: Float,
        isLandscape: Boolean
    ): TargetHolder {
        val root = LayoutInflater.from(context).inflate(R.layout.overlay_autoloot_target, null)
        val icon = root.findViewById<ImageView>(R.id.ivAutoLootTargetIcon)

        val params = buildTargetParams(
            loot.centerXFor(isLandscape),
            loot.centerYFor(isLandscape),
            isRunning,
            sizePx,
            radiusPx
        )

        val holder = TargetHolder(root, null, icon, params)
        attachDragTouchListener(holder, AUTOLOOT_VIEW_ID)
        windowManager.addView(root, params)
        return holder
    }

    private fun buildTargetParams(
        centerX: Float,
        centerY: Float,
        isRunning: Boolean,
        sizePx: Int,
        radiusPx: Float
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayWindowType(),
            flagsForMode(isRunning),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (centerX - radiusPx).roundToInt()
            y = (centerY - radiusPx).roundToInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragTouchListener(holder: TargetHolder, targetKey: Int) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false
        var longPressed = false

        val longPressRunnable = Runnable {
            val st = RotationRepository.state.value
            if (!isDragging && !st.isRunning && !st.lockSkillOn) {
                longPressed = true
                holder.root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (targetKey == AUTOLOOT_VIEW_ID) {
                    RotationRepository.removeAutoLootTarget()
                } else {
                    RotationRepository.removeTarget(targetKey)
                }
            }
        }

        holder.root.setOnTouchListener { _, event ->
            val currentState = RotationRepository.state.value
            if (currentState.isRunning) {
                return@setOnTouchListener false
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = holder.params.x
                    startY = holder.params.y
                    isDragging = false
                    longPressed = false
                    if (!currentState.lockSkillOn) {
                        mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (longPressed || currentState.lockSkillOn) return@setOnTouchListener true
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    val dragThreshold = touchSlop * 1.5f
                    if (!isDragging && (abs(dx) > dragThreshold || abs(dy) > dragThreshold)) {
                        isDragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (isDragging) {
                        val sizePx = targetSizePx
                        val (screenW, screenH) = screenSize()
                        val maxX = (screenW - sizePx).coerceAtLeast(0)
                        val maxY = (screenH - sizePx).coerceAtLeast(0)
                        holder.params.x = (startX + dx).roundToInt().coerceIn(0, maxX)
                        holder.params.y = (startY + dy).roundToInt().coerceIn(0, maxY)
                        runCatching { windowManager.updateViewLayout(holder.root, holder.params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (isDragging && !currentState.lockSkillOn) {
                        val (screenW, screenH) = screenSize()
                        val isLandscape = screenW > screenH
                        val radiusPx = targetRadiusPx
                        val centerX = holder.params.x + radiusPx
                        val centerY = holder.params.y + radiusPx
                        if (targetKey == AUTOLOOT_VIEW_ID) {
                            RotationRepository.updateAutoLootPosition(centerX, centerY, isLandscape)
                        } else {
                            RotationRepository.updateTargetPosition(targetKey, centerX, centerY, isLandscape)
                        }
                    } else if (!longPressed) {
                        if (targetKey == AUTOLOOT_VIEW_ID) {
                            RotationRepository.toggleAutoLoot()
                        } else {
                            RotationRepository.toggleSlotEnabled(targetKey, allowAutoHealToggle = true)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    true
                }

                else -> false
            }
        }
    }

    private fun flagsForMode(isRunning: Boolean): Int {
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        return if (isRunning) {
            base or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            base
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

    companion object {
        private const val AUTOLOOT_VIEW_ID = -1
    }
}
