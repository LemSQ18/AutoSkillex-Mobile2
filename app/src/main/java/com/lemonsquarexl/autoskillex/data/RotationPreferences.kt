package com.lemonsquarexl.autoskillex.data

import android.content.Context
import android.content.SharedPreferences
import com.lemonsquarexl.autoskillex.model.AutoLootTarget
import com.lemonsquarexl.autoskillex.model.SkillSlot
import com.lemonsquarexl.autoskillex.model.SkillSlotConstants
import com.lemonsquarexl.autoskillex.state.RotationUiState
import org.json.JSONArray
import org.json.JSONObject

class RotationPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadActiveDelayMs(): Int {
        val raw = prefs.getInt(KEY_ACTIVE_DELAY_MS, SkillSlotConstants.DEFAULT_DELAY_MS)
        return clampDelay(raw)
    }

    fun saveActiveDelayMs(delayMs: Int) {
        prefs.edit().putInt(KEY_ACTIVE_DELAY_MS, clampDelay(delayMs)).apply()
    }

    fun loadCustomDelayMs(): Int {
        val raw = prefs.getInt(KEY_CUSTOM_DELAY_MS, SkillSlotConstants.DEFAULT_DELAY_MS)
        return clampDelay(raw)
    }

    fun saveCustomDelayMs(delayMs: Int) {
        prefs.edit().putInt(KEY_CUSTOM_DELAY_MS, clampDelay(delayMs)).apply()
    }

    fun loadAutoHealOn(): Boolean {
        return prefs.getBoolean(KEY_AUTO_HEAL_ON, false)
    }

    fun saveAutoHealOn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_HEAL_ON, enabled).apply()
    }

    fun loadAutoHealSlotId(): Int? {
        val wasEnabled = prefs.getBoolean(KEY_AUTO_HEAL_ON, false)
        val id = prefs.getInt(KEY_AUTO_HEAL_SLOT_ID, SkillSlotConstants.NO_AUTO_HEAL_SLOT_ID)
        return if (wasEnabled && id in SkillSlotConstants.SLOT_ORDER) id else null
    }

    fun saveAutoHealSlotId(slotId: Int?) {
        prefs.edit()
            .putInt(KEY_AUTO_HEAL_SLOT_ID, slotId ?: SkillSlotConstants.NO_AUTO_HEAL_SLOT_ID)
            .putBoolean(KEY_AUTO_HEAL_ON, slotId != null)
            .apply()
    }

    fun loadBuffSlotIds(autoHealSlotId: Int?): Set<Int> {
        val rawJson = prefs.getString(KEY_BUFF_SLOT_IDS_JSON, null) ?: return emptySet()
        return try {
            val array = JSONArray(rawJson)
            val result = linkedSetOf<Int>()
            for (i in 0 until array.length()) {
                val id = array.optInt(i, -1)
                if (id in SkillSlotConstants.SLOT_ORDER && id != autoHealSlotId) {
                    result.add(id)
                }
            }
            result
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun saveBuffSlotIds(buffSlotIds: Set<Int>) {
        prefs.edit().putString(KEY_BUFF_SLOT_IDS_JSON, encodeBuffIdsJson(buffSlotIds)).apply()
    }

    fun loadAutoLootOn(): Boolean {
        return prefs.getBoolean(KEY_AUTO_LOOT_ON, false)
    }

    fun saveAutoLootOn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOOT_ON, enabled).apply()
    }

    fun loadAutoLootTarget(): AutoLootTarget {
        val rawJson = prefs.getString(KEY_AUTO_LOOT_TARGET_JSON, null) ?: return AutoLootTarget()
        return try {
            val obj = JSONObject(rawJson)
            AutoLootTarget(
                exists = obj.optBoolean("exists", false),
                portraitX = obj.optDouble("portraitX", 0.0).toFloat(),
                portraitY = obj.optDouble("portraitY", 0.0).toFloat(),
                landscapeX = obj.optDouble("landscapeX", 0.0).toFloat(),
                landscapeY = obj.optDouble("landscapeY", 0.0).toFloat()
            )
        } catch (_: Exception) {
            AutoLootTarget()
        }
    }

    fun saveAutoLootTarget(target: AutoLootTarget) {
        prefs.edit().putString(KEY_AUTO_LOOT_TARGET_JSON, encodeAutoLootJson(target)).apply()
    }

    fun loadAutoLootIntervalMs(): Int {
        val raw = prefs.getInt(KEY_AUTO_LOOT_INTERVAL_MS, SkillSlotConstants.DEFAULT_AUTO_LOOT_SPEED_MS)
        return clampAutoLootSpeed(raw)
    }

    fun saveAutoLootIntervalMs(intervalMs: Int) {
        prefs.edit().putInt(KEY_AUTO_LOOT_INTERVAL_MS, clampAutoLootSpeed(intervalMs)).apply()
    }

    fun loadAutoLootTapCount(): Int {
        val raw = prefs.getInt(KEY_AUTO_LOOT_TAP_COUNT, SkillSlotConstants.DEFAULT_AUTO_LOOT_TAPS)
        return raw.coerceIn(SkillSlotConstants.MIN_AUTO_LOOT_TAPS, SkillSlotConstants.MAX_AUTO_LOOT_TAPS)
    }

    fun saveAutoLootTapCount(count: Int) {
        val clamped = count.coerceIn(SkillSlotConstants.MIN_AUTO_LOOT_TAPS, SkillSlotConstants.MAX_AUTO_LOOT_TAPS)
        prefs.edit().putInt(KEY_AUTO_LOOT_TAP_COUNT, clamped).apply()
    }

    fun loadAutoLootEverySkills(): Int {
        val raw = prefs.getInt(KEY_AUTO_LOOT_EVERY_SKILLS, SkillSlotConstants.DEFAULT_AUTO_LOOT_EVERY_SKILLS)
        return raw.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS,
            SkillSlotConstants.MAX_AUTO_LOOT_EVERY_SKILLS
        )
    }

    fun saveAutoLootEverySkills(skills: Int) {
        val clamped = skills.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS,
            SkillSlotConstants.MAX_AUTO_LOOT_EVERY_SKILLS
        )
        prefs.edit().putInt(KEY_AUTO_LOOT_EVERY_SKILLS, clamped).apply()
    }

    fun loadTargetSizeDp(): Int {
        val raw = prefs.getInt(KEY_TARGET_SIZE_DP, SkillSlotConstants.DEFAULT_TARGET_SIZE_DP)
        return raw.coerceIn(SkillSlotConstants.MIN_TARGET_SIZE_DP, SkillSlotConstants.MAX_TARGET_SIZE_DP)
    }

    fun saveTargetSizeDp(sizeDp: Int) {
        val clamped = sizeDp.coerceIn(SkillSlotConstants.MIN_TARGET_SIZE_DP, SkillSlotConstants.MAX_TARGET_SIZE_DP)
        prefs.edit().putInt(KEY_TARGET_SIZE_DP, clamped).apply()
    }

    fun loadShowControlBubble(): Boolean {
        return prefs.getBoolean(KEY_SHOW_CONTROL_BUBBLE, true)
    }

    fun saveShowControlBubble(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_CONTROL_BUBBLE, show).apply()
    }

    fun loadLockSkillOn(): Boolean {
        return prefs.getBoolean(KEY_LOCK_SKILL_ON, false)
    }

    fun saveLockSkillOn(locked: Boolean) {
        prefs.edit().putBoolean(KEY_LOCK_SKILL_ON, locked).apply()
    }

    fun loadBubblePosition(isLandscape: Boolean): Pair<Int, Int>? {
        val keyX = if (isLandscape) KEY_BUBBLE_LAND_X else KEY_BUBBLE_PORT_X
        val keyY = if (isLandscape) KEY_BUBBLE_LAND_Y else KEY_BUBBLE_PORT_Y
        if (!prefs.contains(keyX) || !prefs.contains(keyY)) return null
        return prefs.getInt(keyX, 0) to prefs.getInt(keyY, 0)
    }

    fun saveBubblePosition(x: Int, y: Int, isLandscape: Boolean) {
        val keyX = if (isLandscape) KEY_BUBBLE_LAND_X else KEY_BUBBLE_PORT_X
        val keyY = if (isLandscape) KEY_BUBBLE_LAND_Y else KEY_BUBBLE_PORT_Y
        prefs.edit().putInt(keyX, x).putInt(keyY, y).apply()
    }

    fun loadSlots(): List<SkillSlot> {
        val defaults = SkillSlotConstants.SLOT_ORDER.map { slotId ->
            SkillSlot(slotId = slotId)
        }
        val rawJson = prefs.getString(KEY_SLOTS_JSON, null) ?: return defaults
        return try {
            val array = JSONArray(rawJson)
            val byId = mutableMapOf<Int, SkillSlot>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.getInt("slotId")
                val legacyX = obj.optDouble("centerX", 0.0).toFloat()
                val legacyY = obj.optDouble("centerY", 0.0).toFloat()
                val portX = if (obj.has("portraitX")) obj.optDouble("portraitX", 0.0).toFloat() else legacyX
                val portY = if (obj.has("portraitY")) obj.optDouble("portraitY", 0.0).toFloat() else legacyY
                val landX = if (obj.has("landscapeX")) obj.optDouble("landscapeX", 0.0).toFloat() else legacyX
                val landY = if (obj.has("landscapeY")) obj.optDouble("landscapeY", 0.0).toFloat() else legacyY
                byId[id] = SkillSlot(
                    slotId = id,
                    exists = obj.optBoolean("exists", false),
                    enabled = obj.optBoolean("enabled", false),
                    portraitX = portX,
                    portraitY = portY,
                    landscapeX = landX,
                    landscapeY = landY
                )
            }
            SkillSlotConstants.SLOT_ORDER.map { slotId ->
                byId[slotId] ?: SkillSlot(slotId = slotId)
            }
        } catch (_: Exception) {
            defaults
        }
    }

    fun saveSlots(slots: List<SkillSlot>) {
        prefs.edit().putString(KEY_SLOTS_JSON, encodeSlotsJson(slots)).apply()
    }

    /** Synchronously commits every persisted setting in the app (including portrait & landscape positions). */
    fun saveAllSettings(state: RotationUiState): Boolean {
        val clampedSize = state.targetSizeDp.coerceIn(
            SkillSlotConstants.MIN_TARGET_SIZE_DP,
            SkillSlotConstants.MAX_TARGET_SIZE_DP
        )
        val safeHealSlot = state.autoHealSlotId?.takeIf { it in SkillSlotConstants.SLOT_ORDER }
        val editor = prefs.edit()
            .putInt(KEY_ACTIVE_DELAY_MS, clampDelay(state.activeDelayMs))
            .putInt(KEY_CUSTOM_DELAY_MS, clampDelay(state.customDelayMs))
            .putBoolean(KEY_AUTO_HEAL_ON, safeHealSlot != null)
            .putInt(KEY_AUTO_HEAL_SLOT_ID, safeHealSlot ?: SkillSlotConstants.NO_AUTO_HEAL_SLOT_ID)
            .putString(
                KEY_BUFF_SLOT_IDS_JSON,
                encodeBuffIdsJson(state.buffSlotIds.filter { it != safeHealSlot }.toSet())
            )
            .putBoolean(KEY_AUTO_LOOT_ON, state.autoLootOn)
            .putString(KEY_AUTO_LOOT_TARGET_JSON, encodeAutoLootJson(state.autoLootTarget))
            .putInt(KEY_AUTO_LOOT_INTERVAL_MS, clampAutoLootSpeed(state.autoLootIntervalMs))
            .putInt(
                KEY_AUTO_LOOT_TAP_COUNT,
                state.autoLootTapCount.coerceIn(SkillSlotConstants.MIN_AUTO_LOOT_TAPS, SkillSlotConstants.MAX_AUTO_LOOT_TAPS)
            )
            .putInt(
                KEY_AUTO_LOOT_EVERY_SKILLS,
                state.autoLootEverySkills.coerceIn(
                    SkillSlotConstants.MIN_AUTO_LOOT_EVERY_SKILLS,
                    SkillSlotConstants.MAX_AUTO_LOOT_EVERY_SKILLS
                )
            )
            .putInt(KEY_TARGET_SIZE_DP, clampedSize)
            .putBoolean(KEY_SHOW_CONTROL_BUBBLE, state.showControlBubble)
            .putBoolean(KEY_LOCK_SKILL_ON, state.lockSkillOn)
            .putString(KEY_SLOTS_JSON, encodeSlotsJson(state.slots))

        state.bubblePortraitPos?.let { (x, y) ->
            editor.putInt(KEY_BUBBLE_PORT_X, x).putInt(KEY_BUBBLE_PORT_Y, y)
        }
        state.bubbleLandscapePos?.let { (x, y) ->
            editor.putInt(KEY_BUBBLE_LAND_X, x).putInt(KEY_BUBBLE_LAND_Y, y)
        }
        return editor.commit()
    }

    private fun encodeSlotsJson(slots: List<SkillSlot>): String {
        val array = JSONArray()
        slots.forEach { slot ->
            val obj = JSONObject().apply {
                put("slotId", slot.slotId)
                put("exists", slot.exists)
                put("enabled", slot.enabled)
                put("portraitX", slot.portraitX.toDouble())
                put("portraitY", slot.portraitY.toDouble())
                put("landscapeX", slot.landscapeX.toDouble())
                put("landscapeY", slot.landscapeY.toDouble())
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun encodeBuffIdsJson(buffSlotIds: Set<Int>): String {
        val array = JSONArray()
        SkillSlotConstants.SLOT_ORDER.forEach { slotId ->
            if (slotId in buffSlotIds) {
                array.put(slotId)
            }
        }
        return array.toString()
    }

    private fun encodeAutoLootJson(target: AutoLootTarget): String {
        return JSONObject().apply {
            put("exists", target.exists)
            put("portraitX", target.portraitX.toDouble())
            put("portraitY", target.portraitY.toDouble())
            put("landscapeX", target.landscapeX.toDouble())
            put("landscapeY", target.landscapeY.toDouble())
        }.toString()
    }

    private fun clampDelay(value: Int): Int {
        if (value == SkillSlotConstants.DEFAULT_CAST_DELAY_MS) return value
        val clamped = value.coerceIn(SkillSlotConstants.MIN_DELAY_MS, SkillSlotConstants.MAX_DELAY_MS)
        val steps = (clamped - SkillSlotConstants.MIN_DELAY_MS + SkillSlotConstants.STEP_DELAY_MS / 2) /
            SkillSlotConstants.STEP_DELAY_MS
        return (SkillSlotConstants.MIN_DELAY_MS + steps * SkillSlotConstants.STEP_DELAY_MS)
            .coerceIn(SkillSlotConstants.MIN_DELAY_MS, SkillSlotConstants.MAX_DELAY_MS)
    }

    private fun clampAutoLootSpeed(value: Int): Int {
        val clamped = value.coerceIn(
            SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS,
            SkillSlotConstants.MAX_AUTO_LOOT_SPEED_MS
        )
        val steps = (clamped - SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS +
            SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS / 2) / SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS
        return (SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS +
            steps * SkillSlotConstants.STEP_AUTO_LOOT_SPEED_MS)
            .coerceIn(SkillSlotConstants.MIN_AUTO_LOOT_SPEED_MS, SkillSlotConstants.MAX_AUTO_LOOT_SPEED_MS)
    }

    companion object {
        private const val PREFS_NAME = "autoskillex_prefs"
        private const val KEY_ACTIVE_DELAY_MS = "active_delay_ms"
        private const val KEY_CUSTOM_DELAY_MS = "custom_delay_ms"
        private const val KEY_AUTO_HEAL_ON = "auto_heal_on"
        private const val KEY_AUTO_HEAL_SLOT_ID = "auto_heal_slot_id"
        private const val KEY_BUFF_SLOT_IDS_JSON = "buff_slot_ids_json"
        private const val KEY_AUTO_LOOT_ON = "auto_loot_on"
        private const val KEY_AUTO_LOOT_TARGET_JSON = "auto_loot_target_json"
        private const val KEY_AUTO_LOOT_INTERVAL_MS = "auto_loot_interval_ms"
        private const val KEY_AUTO_LOOT_TAP_COUNT = "auto_loot_tap_count"
        private const val KEY_AUTO_LOOT_EVERY_SKILLS = "auto_loot_every_skills"
        private const val KEY_TARGET_SIZE_DP = "target_size_dp"
        private const val KEY_SHOW_CONTROL_BUBBLE = "show_control_bubble"
        private const val KEY_LOCK_SKILL_ON = "lock_skill_on"
        private const val KEY_SLOTS_JSON = "slots_json"
        private const val KEY_BUBBLE_PORT_X = "bubble_port_x"
        private const val KEY_BUBBLE_PORT_Y = "bubble_port_y"
        private const val KEY_BUBBLE_LAND_X = "bubble_land_x"
        private const val KEY_BUBBLE_LAND_Y = "bubble_land_y"
    }
}
