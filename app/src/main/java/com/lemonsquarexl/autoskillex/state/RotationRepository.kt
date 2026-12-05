package com.lemonsquarexl.autoskillex.state

import android.content.Context
import com.lemonsquarexl.autoskillex.data.RotationPreferences
import com.lemonsquarexl.autoskillex.model.SkillSlot
import com.lemonsquarexl.autoskillex.model.SkillSlotConstants
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RotationUiState(
    val slots: List<SkillSlot> = emptyList(),
    val isRunning: Boolean = false,
    val activeCastingSlotId: Int? = null,
    val activeDelayMs: Int = SkillSlotConstants.DEFAULT_DELAY_MS,
    val customDelayMs: Int = SkillSlotConstants.DEFAULT_DELAY_MS,
    val autoHealOn: Boolean = false,
    val autoHealSlotId: Int = SkillSlotConstants.DEFAULT_AUTO_HEAL_SLOT_ID,
    val targetSizeDp: Int = SkillSlotConstants.DEFAULT_TARGET_SIZE_DP,
    val accessibilityConnected: Boolean = false,
    val showControlBubble: Boolean = true,
    val lockSkillOn: Boolean = false
) {
    val isDefaultCast: Boolean
        get() = activeDelayMs == SkillSlotConstants.DEFAULT_CAST_DELAY_MS

    val existingTargetCount: Int
        get() = slots.count { it.exists }

    val allTargetsPlaced: Boolean
        get() = existingTargetCount >= SkillSlotConstants.SLOT_ORDER.size

    fun isSlotInRotation(slot: SkillSlot): Boolean {
        if (!slot.exists) return false
        return if (slot.slotId == autoHealSlotId) {
            autoHealOn
        } else {
            slot.enabled
        }
    }

    fun activeRotationSlots(): List<SkillSlot> {
        return slots.filter { isSlotInRotation(it) }
    }
}

object RotationRepository {

    private lateinit var prefs: RotationPreferences

    private val _state = MutableStateFlow(RotationUiState())
    val state: StateFlow<RotationUiState> = _state.asStateFlow()

    /** Emitted whenever Cast Speed or AutoHeal state changes while running so active waits re-arm immediately. */
    val timerWakeSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = RotationPreferences(context.applicationContext)

        val savedDelay = prefs.loadActiveDelayMs()
        val savedCustom = prefs.loadCustomDelayMs()
        val savedAutoHealOn = prefs.loadAutoHealOn()
        val savedAutoHealSlot = prefs.loadAutoHealSlotId()
        val savedTargetSizeDp = prefs.loadTargetSizeDp()
        val savedSlots = prefs.loadSlots().map { slot ->
            if (slot.slotId == savedAutoHealSlot) slot.copy(enabled = false) else slot
        }
        val savedBubble = prefs.loadShowControlBubble()
        val savedLockSkill = prefs.loadLockSkillOn()

        _state.value = RotationUiState(
            slots = savedSlots,
            isRunning = false,
            activeCastingSlotId = null,
            activeDelayMs = savedDelay,
            customDelayMs = savedCustom,
            autoHealOn = savedAutoHealOn,
            autoHealSlotId = savedAutoHealSlot,
            targetSizeDp = savedTargetSizeDp,
            showControlBubble = savedBubble,
            lockSkillOn = savedLockSkill
        )
    }

    fun generateTarget(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float): SkillSlot? {
        val currentSlots = _state.value.slots
        val nextFree = currentSlots.firstOrNull { !it.exists } ?: return null

        val existingIndex = currentSlots.count { it.exists }
        val col = existingIndex % 5
        val row = existingIndex / 5
        val spacing = targetRadiusPx * 2.3f
        val areaCenterX = if (screenWidth > screenHeight) screenWidth * 0.66f else screenWidth * 0.56f
        val startX = areaCenterX - spacing * 2f
        val baseY = (screenHeight * 0.45f) + row * spacing
        val spawnX = (startX + col * spacing).coerceIn(targetRadiusPx, (screenWidth - targetRadiusPx).coerceAtLeast(targetRadiusPx))
        val spawnY = baseY.coerceIn(targetRadiusPx, (screenHeight - targetRadiusPx).coerceAtLeast(targetRadiusPx))

        // Newly added targets always start deactivated (enabled = false)
        val created = nextFree.copy(
            exists = true,
            enabled = false,
            centerX = spawnX,
            centerY = spawnY
        )

        val updated = currentSlots.map { if (it.slotId == created.slotId) created else it }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
        return created
    }

    fun generateAllTargets(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float) {
        val currentSlots = _state.value.slots
        if (currentSlots.all { it.exists }) return

        val spacing = targetRadiusPx * 2.3f
        val areaCenterX = if (screenWidth > screenHeight) screenWidth * 0.66f else screenWidth * 0.56f
        val startX = areaCenterX - spacing * 2f
        val maxX = (screenWidth - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        val maxY = (screenHeight - targetRadiusPx).coerceAtLeast(targetRadiusPx)

        var existingIndex = currentSlots.count { it.exists }
        val updated = currentSlots.map { slot ->
            if (slot.exists) {
                slot
            } else {
                val col = existingIndex % 5
                val row = existingIndex / 5
                existingIndex++
                val spawnX = (startX + col * spacing).coerceIn(targetRadiusPx, maxX)
                val spawnY = ((screenHeight * 0.45f) + row * spacing).coerceIn(targetRadiusPx, maxY)
                slot.copy(
                    exists = true,
                    enabled = false,
                    centerX = spawnX,
                    centerY = spawnY
                )
            }
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    fun toggleLockSkill() {
        val nextLocked = !_state.value.lockSkillOn
        _state.update { it.copy(lockSkillOn = nextLocked) }
        prefs.saveLockSkillOn(nextLocked)
    }

    fun clearAllTargets() {
        if (_state.value.lockSkillOn) return
        val cleared = _state.value.slots.map { slot ->
            slot.copy(
                exists = false,
                enabled = false,
                centerX = 0f,
                centerY = 0f
            )
        }
        _state.update { it.copy(slots = cleared) }
        prefs.saveSlots(cleared)
    }

    fun toggleSlotEnabled(slotId: Int, allowAutoHealToggle: Boolean = false) {
        val current = _state.value
        if (slotId == current.autoHealSlotId) {
            if (allowAutoHealToggle) {
                toggleAutoHeal()
            }
            return
        }
        val updated = current.slots.map { slot ->
            if (slot.slotId == slotId) slot.copy(enabled = !slot.enabled) else slot
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    fun toggleAutoHeal() {
        val nextOn = !_state.value.autoHealOn
        _state.update { it.copy(autoHealOn = nextOn) }
        prefs.saveAutoHealOn(nextOn)
        if (_state.value.isRunning) {
            timerWakeSignal.tryEmit(Unit)
        }
    }

    fun setAutoHealSlotId(slotId: Int) {
        if (slotId !in SkillSlotConstants.SLOT_ORDER) return
        val current = _state.value
        if (current.autoHealSlotId == slotId) return

        val updatedSlots = current.slots.map { slot ->
            if (slot.slotId == slotId) slot.copy(enabled = false) else slot
        }
        _state.update {
            it.copy(
                autoHealSlotId = slotId,
                slots = updatedSlots
            )
        }
        prefs.saveAutoHealSlotId(slotId)
        prefs.saveSlots(updatedSlots)
        if (current.isRunning) {
            timerWakeSignal.tryEmit(Unit)
        }
    }

    fun setTargetSizeDp(rawDp: Int) {
        val clamped = rawDp.coerceIn(
            SkillSlotConstants.MIN_TARGET_SIZE_DP,
            SkillSlotConstants.MAX_TARGET_SIZE_DP
        )
        val stepped = SkillSlotConstants.MIN_TARGET_SIZE_DP +
            ((clamped - SkillSlotConstants.MIN_TARGET_SIZE_DP + SkillSlotConstants.STEP_TARGET_SIZE_DP / 2) /
                SkillSlotConstants.STEP_TARGET_SIZE_DP) * SkillSlotConstants.STEP_TARGET_SIZE_DP
        val finalDp = stepped.coerceIn(
            SkillSlotConstants.MIN_TARGET_SIZE_DP,
            SkillSlotConstants.MAX_TARGET_SIZE_DP
        )
        _state.update { it.copy(targetSizeDp = finalDp) }
        prefs.saveTargetSizeDp(finalDp)
    }

    fun saveAllSettings(): Boolean {
        if (!::prefs.isInitialized) return false
        return prefs.saveAllSettings(_state.value)
    }

    fun removeTarget(slotId: Int) {
        if (_state.value.lockSkillOn) return
        val updated = _state.value.slots.map { slot ->
            if (slot.slotId == slotId) {
                slot.copy(
                    exists = false,
                    enabled = false,
                    centerX = 0f,
                    centerY = 0f
                )
            } else {
                slot
            }
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    fun updateTargetPosition(slotId: Int, centerX: Float, centerY: Float) {
        if (_state.value.lockSkillOn) return
        val updated = _state.value.slots.map { slot ->
            if (slot.slotId == slotId && slot.exists) {
                slot.copy(centerX = centerX, centerY = centerY)
            } else {
                slot
            }
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    fun clampAllTargetsToScreen(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float) {
        if (screenWidth <= 0 || screenHeight <= 0) return
        val maxX = (screenWidth - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        val maxY = (screenHeight - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        var changed = false
        val updated = _state.value.slots.map { slot ->
            if (!slot.exists) {
                slot
            } else {
                val cx = slot.centerX.coerceIn(targetRadiusPx, maxX)
                val cy = slot.centerY.coerceIn(targetRadiusPx, maxY)
                if (cx != slot.centerX || cy != slot.centerY) {
                    changed = true
                    slot.copy(centerX = cx, centerY = cy)
                } else {
                    slot
                }
            }
        }
        if (changed) {
            _state.update { it.copy(slots = updated) }
            prefs.saveSlots(updated)
        }
    }

    fun setDelayMsFromSlider(rawDelayMs: Int) {
        val stepped = snapDelay(rawDelayMs)
        _state.update {
            it.copy(
                activeDelayMs = stepped,
                customDelayMs = stepped
            )
        }
        prefs.saveActiveDelayMs(stepped)
        prefs.saveCustomDelayMs(stepped)
        if (_state.value.isRunning) {
            timerWakeSignal.tryEmit(Unit)
        }
    }

    fun toggleDefaultCast() {
        val current = _state.value
        val nextActive: Int
        val nextCustom: Int
        if (current.isDefaultCast) {
            nextActive = current.customDelayMs
            nextCustom = current.customDelayMs
        } else {
            nextCustom = if (current.activeDelayMs != SkillSlotConstants.DEFAULT_CAST_DELAY_MS) {
                current.activeDelayMs
            } else {
                current.customDelayMs
            }
            nextActive = SkillSlotConstants.DEFAULT_CAST_DELAY_MS
        }
        _state.update {
            it.copy(
                activeDelayMs = nextActive,
                customDelayMs = nextCustom
            )
        }
        prefs.saveActiveDelayMs(nextActive)
        prefs.saveCustomDelayMs(nextCustom)
        if (_state.value.isRunning) {
            timerWakeSignal.tryEmit(Unit)
        }
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _state.update { it.copy(accessibilityConnected = connected) }
    }

    fun setShowControlBubble(show: Boolean) {
        _state.update { it.copy(showControlBubble = show) }
        prefs.saveShowControlBubble(show)
    }

    fun setRunning(running: Boolean) {
        _state.update {
            it.copy(
                isRunning = running,
                activeCastingSlotId = if (running) it.activeCastingSlotId else null
            )
        }
    }

    fun setActiveCastingSlot(slotId: Int?) {
        if (_state.value.activeCastingSlotId == slotId) return
        _state.update { it.copy(activeCastingSlotId = slotId) }
    }

    private fun snapDelay(raw: Int): Int {
        val clamped = raw.coerceIn(SkillSlotConstants.MIN_DELAY_MS, SkillSlotConstants.MAX_DELAY_MS)
        val steps = (clamped - SkillSlotConstants.MIN_DELAY_MS + SkillSlotConstants.STEP_DELAY_MS / 2) /
            SkillSlotConstants.STEP_DELAY_MS
        return (SkillSlotConstants.MIN_DELAY_MS + steps * SkillSlotConstants.STEP_DELAY_MS)
            .coerceIn(SkillSlotConstants.MIN_DELAY_MS, SkillSlotConstants.MAX_DELAY_MS)
    }
}
