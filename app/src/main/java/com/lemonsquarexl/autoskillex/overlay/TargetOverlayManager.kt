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
import android.widget.TextView
import com.lemonsquarexl.autoskillex.R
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
        val label: TextView,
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
        val existingIds = state.slots.filter { it.exists }.map { it.slotId }.toSet()

        val toRemove = holders.keys.filter { it !in existingIds }
        toRemove.forEach { slotId ->
            holders.remove(slotId)?.let { holder ->
                runCatching { windowManager.removeViewImmediate(holder.root) }
            }
        }

        state.slots.filter { it.exists }.forEach { slot ->
            val holder = holders[slot.slotId] ?: createTargetView(slot, state.isRunning, sizePx, radiusPx).also {
                holders[slot.slotId] = it
            }
            updateTargetHolder(holder, slot, state, screenW, screenH, sizePx, radiusPx)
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

    fun destroyAll() {
        holders.values.forEach { holder ->
            runCatching { windowManager.removeViewImmediate(holder.root) }
        }
        holders.clear()
    }

    private fun updateTargetHolder(
        holder: TargetHolder,
        slot: SkillSlot,
        state: RotationUiState,
        screenW: Int,
        screenH: Int,
        sizePx: Int,
        radiusPx: Float
    ) {
        val maxX = (screenW - sizePx).coerceAtLeast(0)
        val maxY = (screenH - sizePx).coerceAtLeast(0)
        val desiredX = (slot.centerX - radiusPx).roundToInt().coerceIn(0, maxX)
        val desiredY = (slot.centerY - radiusPx).roundToInt().coerceIn(0, maxY)

        val desiredFlags = flagsForMode(state.isRunning)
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

        val inRotation = state.isSlotInRotation(slot)
        val isCasting = state.isRunning && state.activeCastingSlotId == slot.slotId
        val bgRes = when {
            isCasting -> R.drawable.bg_target_casting
            inRotation -> R.drawable.bg_target_enabled
            else -> R.drawable.bg_target_disabled
        }
        holder.label.setBackgroundResource(bgRes)
        holder.label.text = slot.label
        holder.label.setTextSize(TypedValue.COMPLEX_UNIT_SP, (currentSizeDp * 0.34f).coerceIn(11f, 22f))

        // Keep running overlay alpha <= 0.72f (below Android 12+ 0.80f obscuring-touch block limit)
        holder.root.alpha = when {
            isCasting -> 0.72f
            state.isRunning -> 0.38f
            inRotation -> 0.92f
            else -> 0.70f
        }
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun createTargetView(
        slot: SkillSlot,
        isRunning: Boolean,
        sizePx: Int,
        radiusPx: Float
    ): TargetHolder {
        val inflater = LayoutInflater.from(context)
        val root = inflater.inflate(R.layout.overlay_skill_target, null)
        val label = root.findViewById<TextView>(R.id.tvTargetLabel)
        label.text = slot.label

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayWindowType(),
            flagsForMode(isRunning),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (slot.centerX - radiusPx).roundToInt()
            y = (slot.centerY - radiusPx).roundToInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val holder = TargetHolder(root, label, params)
        attachDragTouchListener(holder, slot.slotId)
        windowManager.addView(root, params)
        return holder
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragTouchListener(holder: TargetHolder, slotId: Int) {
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
                RotationRepository.removeTarget(slotId)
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
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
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
                        val radiusPx = targetRadiusPx
                        val centerX = holder.params.x + radiusPx
                        val centerY = holder.params.y + radiusPx
                        RotationRepository.updateTargetPosition(slotId, centerX, centerY)
                    } else if (!longPressed) {
                        RotationRepository.toggleSlotEnabled(slotId, allowAutoHealToggle = true)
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
}
