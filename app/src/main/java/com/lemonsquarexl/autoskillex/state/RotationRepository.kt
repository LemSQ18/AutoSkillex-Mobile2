package com.lemonsquarexl.autoskillex.state

import android.content.Context
import com.lemonsquarexl.autoskillex.data.RotationPreferences
import com.lemonsquarexl.autoskillex.model.AutoLootTarget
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
    val activeAutoLootCasting: Boolean = false,
    val activeDelayMs: Int = SkillSlotConstants.DEFAULT_DELAY_MS,
    val customDelayMs: Int = SkillSlotConstants.DEFAULT_DELAY_MS,
    val autoHealSlotId: Int? = null,
    val buffSlotIds: Set<Int> = emptySet(),
    val autoLootOn: Boolean = false,
    val autoLootTarget: AutoLootTarget = AutoLootTarget(),
    val autoLootIntervalMs: Int = SkillSlotConstants.DEFAULT_AUTO_LOOT_SPEED_MS,
    val autoLootTapCount: Int = SkillSlotConstants.DEFAULT_AUTO_LOOT_TAPS,
    val autoLootEverySkills: Int = SkillSlotConstants.DEFAULT_AUTO_LOOT_EVERY_SKILLS,
    val targetSizeDp: Int = SkillSlotConstants.DEFAULT_TARGET_SIZE_DP,
    val accessibilityConnected: Boolean = false,
    val showControlBubble: Boolean = true,
    val lockSkillOn: Boolean = false,
    val bubblePortraitPos: Pair<Int, Int>? = null,
    val bubbleLandscapePos: Pair<Int, Int>? = null
) {
    val autoHealOn: Boolean
        get() = autoHealSlotId != null

    val isDefaultCast: Boolean
        get() = activeDelayMs == SkillSlotConstants.DEFAULT_CAST_DELAY_MS

    val existingTargetCount: Int
        get() = slots.count { it.exists }

    val allTargetsPlaced: Boolean
        get() = existingTargetCount >= SkillSlotConstants.SLOT_ORDER.size

    fun isSlotInRotation(slot: SkillSlot): Boolean {
        if (!slot.exists) return false
        return if (autoHealSlotId != null && slot.slotId == autoHealSlotId) {
            true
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

    /** Emitted whenever Cast Speed, AutoHeal, or AutoLoot state changes while running so active waits re-arm immediately. */
    val timerWakeSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = RotationPreferences(context.applicationContext)

        val savedDelay = prefs.loadActiveDelayMs()
        val savedCustom = prefs.loadCustomDelayMs()
        val savedAutoHealSlot = prefs.loadAutoHealSlotId()
        val savedBuffSlotIds = prefs.loadBuffSlotIds(savedAutoHealSlot)
        val savedAutoLootOn = prefs.loadAutoLootOn()
        val savedAutoLootTarget = prefs.loadAutoLootTarget()
        val savedAutoLootIntervalMs = prefs.loadAutoLootIntervalMs()
        val savedAutoLootTapCount = prefs.loadAutoLootTapCount()
        val savedAutoLootEverySkills = prefs.loadAutoLootEverySkills()
        val savedTargetSizeDp = prefs.loadTargetSizeDp()
        val savedSlots = prefs.loadSlots().map { slot ->
            if (savedAutoHealSlot != null && slot.slotId == savedAutoHealSlot) slot.copy(enabled = false) else slot
        }
        val savedBubble = prefs.loadShowControlBubble()
        val savedLockSkill = prefs.loadLockSkillOn()
        val savedPortBubble = prefs.loadBubblePosition(isLandscape = false)
        val savedLandBubble = prefs.loadBubblePosition(isLandscape = true)

        _state.value = RotationUiState(
            slots = savedSlots,
            isRunning = false,
            activeCastingSlotId = null,
            activeAutoLootCasting = false,
            activeDelayMs = savedDelay,
            customDelayMs = savedCustom,
            autoHealSlotId = savedAutoHealSlot,
            buffSlotIds = savedBuffSlotIds,
            autoLootOn = savedAutoLootOn,
            autoLootTarget = savedAutoLootTarget,
            autoLootIntervalMs = savedAutoLootIntervalMs,
            autoLootTapCount = savedAutoLootTapCount,
            autoLootEverySkills = savedAutoLootEverySkills,
            targetSizeDp = savedTargetSizeDp,
            showControlBubble = savedBubble,
            lockSkillOn = savedLockSkill,
            bubblePortraitPos = savedPortBubble,
            bubbleLandscapePos = savedLandBubble
        )
    }

    fun generateTarget(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float): SkillSlot? {
        val currentSlots = _state.value.slots
        val nextFree = currentSlots.firstOrNull { !it.exists } ?: return null

        val isLandscape = screenWidth > screenHeight
        val existingIndex = currentSlots.count { it.exists }
        val col = existingIndex % 5
        val row = existingIndex / 5
        val spacing = targetRadiusPx * 2.3f
        val areaCenterX = if (isLandscape) screenWidth * 0.66f else screenWidth * 0.56f
        val startX = areaCenterX - spacing * 2f
        val baseY = (screenHeight * 0.45f) + row * spacing
        val spawnX = (startX + col * spacing).coerceIn(targetRadiusPx, (screenWidth - targetRadiusPx).coerceAtLeast(targetRadiusPx))
        val spawnY = baseY.coerceIn(targetRadiusPx, (screenHeight - targetRadiusPx).coerceAtLeast(targetRadiusPx))

        // Newly added targets always start deactivated (enabled = false)
        val created = nextFree.copy(exists = true, enabled = false).withPosition(spawnX, spawnY, isLandscape)

        val updated = currentSlots.map { if (it.slotId == created.slotId) created else it }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
        return created
    }

    fun generateAllTargets(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float) {
        val currentSlots = _state.value.slots
        if (currentSlots.all { it.exists }) return

        val isLandscape = screenWidth > screenHeight
        val spacing = targetRadiusPx * 2.3f
        val areaCenterX = if (isLandscape) screenWidth * 0.66f else screenWidth * 0.56f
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
                slot.copy(exists = true, enabled = false).withPosition(spawnX, spawnY, isLandscape)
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

    fun toggleAutoLoot() {
        val nextOn = !_state.value.autoLootOn
        _state.update { it.copy(autoLootOn = nextOn) }
        prefs.saveAutoLootOn(nextOn)
        if (_state.value.isRunning) {
            timerWakeSignal.tryEmit(Unit)
        }
    }

    fun toggleAutoLootTarget(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float) {
        val current = _state.value
        if (current.autoLootTarget.exists) {
            if (current.lockSkillOn) return
            removeAutoLootTarget()
            return
        }
        val isLandscape = screenWidth > screenHeight
        val maxX = (screenWidth - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        val maxY = (screenHeight - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        val spawnX = (screenWidth * if (isLandscape) 0.52f else 0.50f).coerceIn(targetRadiusPx, maxX)
        val spawnY = (screenHeight * 0.66f).coerceIn(targetRadiusPx, maxY)
        val placed = AutoLootTarget(exists = true).withPosition(spawnX, spawnY, isLandscape)
        _state.update { it.copy(autoLootTarget = placed) }
        prefs.saveAutoLootTarget(placed)
    }

    fun removeAutoLootTarget() {
        if (_state.value.lockSkillOn) return
        val cleared = AutoLootTarget()
        _state.update { it.copy(autoLootTarget = cleared) }
        prefs.saveAutoLootTarget(cleared)
    }

    fun updateAutoLootPosition(centerX: Float, centerY: Float, isLandscape: Boolean) {
        if (_state.value.lockSkillOn) return
        val cur = _state.value.autoLootTarget
        if (!cur.exists) return
        val updated = cur.withPosition(centerX, centerY, isLandscape)
        _state.update { it.copy(autoLootTarget = updated) }
        prefs.saveAutoLootTarget(updated)
    }

    fun clearAllTargets() {
        if (_state.value.lockSkillOn) return
        val clearedSlots = _state.value.slots.map { slot ->
            SkillSlot(slotId = slot.slotId)
        }
        val clearedLoot = AutoLootTarget()
        _state.update { it.copy(slots = clearedSlots, autoLootTarget = clearedLoot) }
        prefs.saveSlots(clearedSlots)
        prefs.saveAutoLootTarget(clearedLoot)
    }

    fun toggleSlotEnabled(slotId: Int, allowAutoHealToggle: Boolean = false) {
        val current = _state.value
        if (current.autoHealSlotId != null && slotId == current.autoHealSlotId) {
            if (allowAutoHealToggle) {
                clearAutoHealSlot()
            }
            return
        }
        val updated = current.slots.map { slot ->
            if (slot.slotId == slotId) slot.copy(enabled = !slot.enabled) else slot
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    fun clearAutoHealSlot() {
        val current = _state.value
        if (current.autoHealSlotId == null) return
        _state.update { it.copy(autoHealSlotId = null) }
        prefs.saveAutoHealSlotId(null)
        if (current.isRunning) {
            timerWakeSignal.tryEmit(Unit)
        }
    }

    fun toggleBuffSlot(slotId: Int) {
        if (slotId !in SkillSlotConstants.SLOT_ORDER) return
        val current = _state.value
        if (slotId == current.autoHealSlotId) return
        val nextBuffs = if (slotId in current.buffSlotIds) {
            current.buffSlotIds - slotId
        } else {
            current.buffSlotIds + slotId
        }
        _state.update { it.copy(buffSlotIds = nextBuffs) }
        prefs.saveBuffSlotIds(nextBuffs)
    }

    fun toggleAutoHealSlot(slotId: Int) {
        if (slotId !in SkillSlotConstants.SLOT_ORDER) return
        val current = _state.value
        if (current.autoHealSlotId == slotId) {
            clearAutoHealSlot()
            return
        }

        val updatedSlots = current.slots.map { slot ->
            if (slot.slotId == slotId) slot.copy(enabled = false) else slot
        }
        val updatedBuffs = current.buffSlotIds - slotId
        _state.update {
            it.copy(
                autoHealSlotId = slotId,
                slots = updatedSlots,
                buffSlotIds = updatedBuffs
            )
        }
        prefs.saveAutoHealSlotId(slotId)
        prefs.saveSlots(updatedSlots)
        if (updatedBuffs != current.buffSlotIds) {
            prefs.saveBuffSlotIds(updatedBuffs)
        }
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

    fun setAutoLootIntervalMs(rawMs: Int) {
        val clamped = rawMs.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS,
            SkillSlotConstants.MAX_AUTO_LOOT_SPEED_MS
        )
        val stepped = SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS +
            ((clamped - SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS + SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS / 2) /
                SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS) * SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS
        val finalMs = stepped.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS,
            SkillSlotConstants.MAX_AUTO_LOOT_SPEED_MS
        )
        _state.update { it.copy(autoLootIntervalMs = finalMs) }
        prefs.saveAutoLootIntervalMs(finalMs)
    }

    fun setAutoLootTapCount(rawCount: Int) {
        val finalCount = rawCount.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_TAPS,
            SkillSlotConstants.MAX_AUTO_LOOT_TAPS
        )
        _state.update { it.copy(autoLootTapCount = finalCount) }
        prefs.saveAutoLootTapCount(finalCount)
    }

    fun setAutoLootEverySkills(rawSkills: Int) {
        val finalSkills = rawSkills.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS,
            SkillSlotConstants.MAX_AUTO_LOOT_EVERY_SKILLS
        )
        _state.update { it.copy(autoLootEverySkills = finalSkills) }
        prefs.saveAutoLootEverySkills(finalSkills)
    }

    fun resetSettingsDefaults() {
        setTargetSizeDp(SkillSlotConstants.DEFAULT_TARGET_SIZE_DP)
        setAutoLootIntervalMs(SkillSlotConstants.DEFAULT_AUTO_LOOT_SPEED_MS)
        setAutoLootTapCount(SkillSlotConstants.DEFAULT_AUTO_LOOT_TAPS)
        setAutoLootEverySkills(SkillSlotConstants.DEFAULT_AUTO_LOOT_EVERY_SKILLS)
    }

    fun updateBubblePosition(x: Int, y: Int, isLandscape: Boolean) {
        _state.update {
            if (isLandscape) {
                it.copy(bubbleLandscapePos = x to y)
            } else {
                it.copy(bubblePortraitPos = x to y)
            }
        }
        if (::prefs.isInitialized) {
            prefs.saveBubblePosition(x, y, isLandscape)
        }
    }

    fun saveAllSettings(): Boolean {
        if (!::prefs.isInitialized) return false
        return prefs.saveAllSettings(_state.value)
    }

    fun removeTarget(slotId: Int) {
        if (_state.value.lockSkillOn) return
        val updated = _state.value.slots.map { slot ->
            if (slot.slotId == slotId) SkillSlot(slotId = slotId) else slot
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    fun updateTargetPosition(slotId: Int, centerX: Float, centerY: Float, isLandscape: Boolean) {
        if (_state.value.lockSkillOn) return
        val updated = _state.value.slots.map { slot ->
            if (slot.slotId == slotId && slot.exists) {
                slot.withPosition(centerX, centerY, isLandscape)
            } else {
                slot
            }
        }
        _state.update { it.copy(slots = updated) }
        prefs.saveSlots(updated)
    }

    /**
     * Clamps ONLY the active orientation's coordinates so brief portrait visits never overwrite
     * saved horizontal/landscape target positions.
     */
    fun clampAllTargetsToScreen(screenWidth: Int, screenHeight: Int, targetRadiusPx: Float) {
        if (screenWidth <= 0 || screenHeight <= 0) return
        val isLandscape = screenWidth > screenHeight
        val maxX = (screenWidth - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        val maxY = (screenHeight - targetRadiusPx).coerceAtLeast(targetRadiusPx)
        var slotsChanged = false
        val updatedSlots = _state.value.slots.map { slot ->
            if (!slot.exists) {
                slot
            } else {
                val curX = slot.centerXFor(isLandscape)
                val curY = slot.centerYFor(isLandscape)
                val cx = curX.coerceIn(targetRadiusPx, maxX)
                val cy = curY.coerceIn(targetRadiusPx, maxY)
                if (cx != curX || cy != curY) {
                    slotsChanged = true
                    slot.withPosition(cx, cy, isLandscape)
                } else {
                    slot
                }
            }
        }

        val curLoot = _state.value.autoLootTarget
        var lootChanged = false
        val updatedLoot = if (curLoot.exists) {
            val curX = curLoot.centerXFor(isLandscape)
            val curY = curLoot.centerYFor(isLandscape)
            val cx = curX.coerceIn(targetRadiusPx, maxX)
            val cy = curY.coerceIn(targetRadiusPx, maxY)
            if (cx != curX || cy != curY) {
                lootChanged = true
                curLoot.withPosition(cx, cy, isLandscape)
            } else {
                curLoot
            }
        } else {
            curLoot
        }

        if (slotsChanged || lootChanged) {
            _state.update {
                it.copy(
                    slots = if (slotsChanged) updatedSlots else it.slots,
                    autoLootTarget = if (lootChanged) updatedLoot else it.autoLootTarget
                )
            }
            if (slotsChanged) prefs.saveSlots(updatedSlots)
            if (lootChanged) prefs.saveAutoLootTarget(updatedLoot)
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
                activeCastingSlotId = if (running) it.activeCastingSlotId else null,
                activeAutoLootCasting = if (running) it.activeAutoLootCasting else false
            )
        }
    }

    fun setActiveCastingSlot(slotId: Int?) {
        if (_state.value.activeCastingSlotId == slotId && !_state.value.activeAutoLootCasting) return
        _state.update {
            it.copy(
                activeCastingSlotId = slotId,
                activeAutoLootCasting = false
            )
        }
    }

    fun setActiveAutoLootCasting(casting: Boolean) {
        if (_state.value.activeAutoLootCasting == casting) return
        _state.update {
            it.copy(
                activeAutoLootCasting = casting,
                activeCastingSlotId = if (casting) null else it.activeCastingSlotId
            )
        }
    }

    private fun snapDelay(raw: Int): Int {
        val clamped = raw.coerceIn(SkillSlotConstants.MIN_DELAY_MS, SkillSlotConstants.MAX_DELAY_MS)
        val steps = (clamped - SkillSlotConstants.MIN_DELAY_MS + SkillSlotConstants.STEP_DELAY_MS / 2) /
            SkillSlotConstants.STEP_DELAY_MS
        return (SkillSlotConstants.MIN_DELAY_MS + steps * SkillSlotConstants.STEP_DELAY_MS)
            .coerceIn(SkillSlotConstants.MIN_DELAY_MS, SkillSlotConstants.MAX_DELAY_MS)
    }
}
