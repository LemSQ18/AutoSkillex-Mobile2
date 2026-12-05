package com.lemonsquarexl.autoskillex.model

object SkillSlotConstants {
    /** Fixed touch-down hold duration in milliseconds (matches AHK Sleep, 80). */
    const val HOLD_MS: Long = 80L

    /** Minimum delay in ms before the next slot fires after AutoHeal triggers (matches AHK AutoHealMinHoldMs). */
    const val AUTO_HEAL_MIN_HOLD_MS: Long = 4000L

    /** Default designated AutoHeal slot (matches AHK AutoHealKey := "7"). */
    const val DEFAULT_AUTO_HEAL_SLOT_ID: Int = 7

    /** Cast Speed slider bounds and defaults (matches AHK CastMin/CastMax/Delay/DefaultCastDelay). */
    const val MIN_DELAY_MS: Int = 50
    const val MAX_DELAY_MS: Int = 5000
    const val STEP_DELAY_MS: Int = 10
    const val DEFAULT_DELAY_MS: Int = 120
    const val DEFAULT_CAST_DELAY_MS: Int = 2900

    /** Floating target circle size bounds in dp. */
    const val MIN_TARGET_SIZE_DP: Int = 28
    const val MAX_TARGET_SIZE_DP: Int = 72
    const val STEP_TARGET_SIZE_DP: Int = 2
    const val DEFAULT_TARGET_SIZE_DP: Int = 48

    /** Canonical slot rotation & generation order: 1,2,3,4,5,6,7,8,9,0. */
    val SLOT_ORDER: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 0)

    /** All slots start deactivated when added; user enables them explicitly. */
    val DEFAULT_ENABLED_SLOTS: Set<Int> = emptySet()
}

data class SkillSlot(
    val slotId: Int,
    val exists: Boolean = false,
    val enabled: Boolean = false,
    val centerX: Float = 0f,
    val centerY: Float = 0f
) {
    val label: String
        get() = slotId.toString()
}
