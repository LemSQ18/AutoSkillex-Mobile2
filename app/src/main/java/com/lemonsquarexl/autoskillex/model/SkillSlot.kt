package com.lemonsquarexl.autoskillex.model

object SkillSlotConstants {
    /** Fixed touch-down hold duration in milliseconds (matches AHK Sleep, 80). */
    const val HOLD_MS: Long = 80L

    /** Pause between the 1st and 2nd tap when double-tapping a skill slot (1-0). */
    const val SKILL_DOUBLE_TAP_GAP_MS: Long = 60L

    /** Extra slowdown (>= 20%) applied to transitions between skills and AutoLoot. */
    const val AUTO_LOOT_SKILL_EXTRA_RATIO: Double = 0.20
    const val MIN_AUTO_LOOT_SKILL_EXTRA_MS: Long = 70L

    fun autoLootSkillExtraIntervalMs(baseMs: Int): Long =
        maxOf((baseMs * AUTO_LOOT_SKILL_EXTRA_RATIO).toLong(), MIN_AUTO_LOOT_SKILL_EXTRA_MS)

    /** Minimum delay in ms before the next slot fires after AutoHeal triggers (matches AHK AutoHealMinHoldMs). */
    const val AUTO_HEAL_MIN_HOLD_MS: Long = 4000L

    /** AutoLoot tap speed (ms) and tap count bounds & defaults (executed after each skill). */
    const val MIN_AUTO_LOOT_SPEED_MS: Int = 30
    const val MAX_AUTO_LOOT_SPEED_MS: Int = 2000
    const val STEP_AUTO_LOOT_SPEED_MS: Int = 10
    const val DEFAULT_AUTO_LOOT_SPEED_MS: Int = 500
    const val FAST_AUTO_LOOT_THRESHOLD_MS: Int = 500

    const val MIN_AUTO_LOOT_TAPS: Int = 1
    const val MAX_AUTO_LOOT_TAPS: Int = 30
    const val STEP_AUTO_LOOT_TAPS: Int = 1
    const val DEFAULT_AUTO_LOOT_TAPS: Int = 10

    const val MIN_AUTO_LOOT_EVERY_SKILLS: Int = 1
    const val MAX_AUTO_LOOT_EVERY_SKILLS: Int = 10
    const val STEP_AUTO_LOOT_EVERY_SKILLS: Int = 1
    const val DEFAULT_AUTO_LOOT_EVERY_SKILLS: Int = 1

    /** Default designated AutoHeal slot (matches AHK AutoHealKey := "7"). */
    const val DEFAULT_AUTO_HEAL_SLOT_ID: Int = 7

    /** Cast Speed slider bounds and defaults (matches AHK CastMin/CastMax/Delay/DefaultCastDelay). */
    const val MIN_DELAY_MS: Int = 50
    const val MAX_DELAY_MS: Int = 5000
    const val STEP_DELAY_MS: Int = 10
    const val DEFAULT_DELAY_MS: Int = 120
    const val DEFAULT_CAST_DELAY_MS: Int = 2900
    const val FAST_CAST_THRESHOLD_MS: Int = 1000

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
    val portraitX: Float = 0f,
    val portraitY: Float = 0f,
    val landscapeX: Float = 0f,
    val landscapeY: Float = 0f
) {
    val label: String
        get() = slotId.toString()

    fun centerXFor(isLandscape: Boolean): Float = if (isLandscape) landscapeX else portraitX

    fun centerYFor(isLandscape: Boolean): Float = if (isLandscape) landscapeY else portraitY

    fun withPosition(x: Float, y: Float, isLandscape: Boolean): SkillSlot {
        return if (isLandscape) {
            copy(
                landscapeX = x,
                landscapeY = y,
                portraitX = if (portraitX == 0f && portraitY == 0f) x else portraitX,
                portraitY = if (portraitX == 0f && portraitY == 0f) y else portraitY
            )
        } else {
            copy(
                portraitX = x,
                portraitY = y,
                landscapeX = if (landscapeX == 0f && landscapeY == 0f) x else landscapeX,
                landscapeY = if (landscapeX == 0f && landscapeY == 0f) y else landscapeY
            )
        }
    }
}

data class AutoLootTarget(
    val exists: Boolean = false,
    val portraitX: Float = 0f,
    val portraitY: Float = 0f,
    val landscapeX: Float = 0f,
    val landscapeY: Float = 0f
) {
    fun centerXFor(isLandscape: Boolean): Float = if (isLandscape) landscapeX else portraitX

    fun centerYFor(isLandscape: Boolean): Float = if (isLandscape) landscapeY else portraitY

    fun withPosition(x: Float, y: Float, isLandscape: Boolean): AutoLootTarget {
        return if (isLandscape) {
            copy(
                landscapeX = x,
                landscapeY = y,
                portraitX = if (portraitX == 0f && portraitY == 0f) x else portraitX,
                portraitY = if (portraitX == 0f && portraitY == 0f) y else portraitY
            )
        } else {
            copy(
                portraitX = x,
                portraitY = y,
                landscapeX = if (landscapeX == 0f && landscapeY == 0f) x else landscapeX,
                landscapeY = if (landscapeX == 0f && landscapeY == 0f) y else landscapeY
            )
        }
    }
}
