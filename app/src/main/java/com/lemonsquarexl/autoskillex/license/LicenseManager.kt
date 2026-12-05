package com.lemonsquarexl.autoskillex.license

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

const val TRIAL_MINUTES: Long = 1440L

object LicenseManager {

    private const val SECRET_SALT = "LEMON_APU_V17_2026"
    private const val KEY_PREFIX = "ASK-"
    private const val PREFS_FILE_NAME = "autoskillex_license_prefs"

    private const val KEY_LICENSE_KEY = "LicenseKey"
    private const val KEY_TRIAL_START = "TrialStart"
    private const val KEY_TRIAL_SIG = "TrialSig"
    private const val KEY_TRIAL_LAST = "TrialLast"
    private const val KEY_TRIAL_LAST_SIG = "TrialLastSig"
    private const val KEY_DEVICE_CODE = "DeviceCode"

    private val lock = Any()

    @Volatile
    private var initialized = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var encryptedPrefs: SharedPreferences? = null

    @Volatile
    private var cachedDeviceCode: String? = null

    @Volatile
    private var cachedLicensed: Boolean = false

    fun init(context: Context) {
        synchronized(lock) {
            val appCtx = context.applicationContext
            appContext = appCtx
            if (!initialized || encryptedPrefs == null) {
                encryptedPrefs = openEncryptedPrefs(appCtx)
            }
            val code = resolveDeviceCodeLocked(appCtx, encryptedPrefs)
            cachedDeviceCode = code
            val savedKey = encryptedPrefs?.getString(KEY_LICENSE_KEY, null)
            cachedLicensed = validateKey(code, savedKey)
            initialized = true
        }
    }

    fun getDeviceCode(): String {
        synchronized(lock) {
            cachedDeviceCode?.let { return it }
            val ctx = appContext
            val code = if (ctx != null) {
                resolveDeviceCodeLocked(ctx, encryptedPrefs)
            } else {
                generateRandomHex8()
            }
            cachedDeviceCode = code
            return code
        }
    }

    fun isLicensed(): Boolean {
        synchronized(lock) {
            val prefs = encryptedPrefs ?: return false
            val code = cachedDeviceCode ?: return false
            val savedKey = prefs.getString(KEY_LICENSE_KEY, null)
            val valid = validateKey(code, savedKey)
            cachedLicensed = valid
            return valid
        }
    }

    fun trialMinutesLeft(): Long {
        synchronized(lock) {
            val prefs = encryptedPrefs ?: return 0L
            val code = getDeviceCode()
            val nowMinutes = System.currentTimeMillis() / 60_000L
            return evaluateTrial(
                nowMinutes = nowMinutes,
                deviceCode = code,
                storage = SharedPrefsTrialStorage(prefs)
            )
        }
    }

    fun activate(key: String): Boolean {
        synchronized(lock) {
            val ctx = appContext
            if (encryptedPrefs == null && ctx != null) {
                encryptedPrefs = openEncryptedPrefs(ctx)
            }
            val prefs = encryptedPrefs ?: return false
            val code = getDeviceCode()
            val trimmed = key.trim()
            if (!validateKey(code, trimmed)) {
                return false
            }
            val saved = prefs.edit().putString(KEY_LICENSE_KEY, trimmed).commit()
            if (saved) {
                cachedLicensed = true
            }
            return saved
        }
    }

    fun state(): LicenseState {
        if (isLicensed()) {
            return LicenseState.Licensed
        }
        val left = trialMinutesLeft()
        return if (left > 0L) LicenseState.Trial(left) else LicenseState.Expired
    }

    private fun openEncryptedPrefs(context: Context): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("HardwareIds")
    private fun resolveDeviceCodeLocked(context: Context, prefs: SharedPreferences?): String {
        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Exception) {
            null
        }

        if (!androidId.isNullOrEmpty()) {
            val derived = sha256First8Upper(androidId)
            if (prefs != null && prefs.getString(KEY_DEVICE_CODE, null) != derived) {
                prefs.edit().putString(KEY_DEVICE_CODE, derived).apply()
            }
            return derived
        }

        val existing = prefs?.getString(KEY_DEVICE_CODE, null)
        if (!existing.isNullOrEmpty()) {
            return existing
        }

        val generated = generateRandomHex8()
        prefs?.edit()?.putString(KEY_DEVICE_CODE, generated)?.commit()
        return generated
    }

    private fun sha256First8Upper(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(8)
        for (i in 0 until 4) {
            hex.append("%02X".format(Locale.US, digest[i].toInt() and 0xFF))
        }
        return hex.toString()
    }

    private fun generateRandomHex8(): String {
        val bytes = ByteArray(4)
        SecureRandom().nextBytes(bytes)
        val hex = StringBuilder(8)
        for (b in bytes) {
            hex.append("%02X".format(Locale.US, b.toInt() and 0xFF))
        }
        return hex.toString()
    }

    internal fun hash(s: String): String {
        var h = 0L
        for (c in s) {
            h = (h * 31L + c.code) % 4294967295L
        }
        return "%08X".format(Locale.US, h)
    }

    internal fun expectedKeyFor(deviceCode: String): String {
        val raw = hash(deviceCode + SECRET_SALT)
        return KEY_PREFIX + raw.substring(0, 4) + "-" + raw.substring(4, 8)
    }

    internal fun validateKey(deviceCode: String, key: String?): Boolean {
        val trimmed = key?.trim() ?: return false
        if (trimmed.isEmpty()) return false
        return trimmed == expectedKeyFor(deviceCode)
    }

    internal fun signTrial(value: String, deviceCode: String): String {
        return hash(value + deviceCode + SECRET_SALT + "TRIAL")
    }

    internal fun evaluateTrial(
        nowMinutes: Long,
        deviceCode: String,
        storage: TrialStorage
    ): Long {
        val trialStartStr = storage.getString(KEY_TRIAL_START)
        val trialSig = storage.getString(KEY_TRIAL_SIG)

        // 1. No TrialStart saved
        if (trialStartStr.isNullOrEmpty()) {
            if (!trialSig.isNullOrEmpty()) {
                return 0L
            }
            val nowStr = nowMinutes.toString()
            storage.putAll(
                mapOf(
                    KEY_TRIAL_START to nowStr,
                    KEY_TRIAL_SIG to signTrial(nowStr, deviceCode),
                    KEY_TRIAL_LAST to nowStr,
                    KEY_TRIAL_LAST_SIG to signTrial("${nowStr}L", deviceCode)
                )
            )
            return TRIAL_MINUTES
        }

        // 2. TrialSig != sign(TrialStart)
        if (trialSig != signTrial(trialStartStr, deviceCode)) {
            return 0L
        }
        val trialStart = trialStartStr.toLongOrNull() ?: return 0L

        // 3. TrialLast missing, or TrialLastSig != sign(TrialLast + "L")
        val trialLastStr = storage.getString(KEY_TRIAL_LAST)
        val trialLastSig = storage.getString(KEY_TRIAL_LAST_SIG)
        if (trialLastStr.isNullOrEmpty() || trialLastSig != signTrial("${trialLastStr}L", deviceCode)) {
            return 0L
        }
        val trialLast = trialLastStr.toLongOrNull() ?: return 0L

        // 4. Clock rolled back
        if (nowMinutes < trialLast) {
            return 0L
        }

        // 5. Save TrialLast = now, TrialLastSig = sign(now + "L")
        val nowStr = nowMinutes.toString()
        storage.putAll(
            mapOf(
                KEY_TRIAL_LAST to nowStr,
                KEY_TRIAL_LAST_SIG to signTrial("${nowStr}L", deviceCode)
            )
        )

        // 6. Return max(0, TRIAL_MINUTES - (now - TrialStart))
        val remaining = TRIAL_MINUTES - (nowMinutes - trialStart)
        return if (remaining > 0L) remaining else 0L
    }

    internal interface TrialStorage {
        fun getString(key: String): String?
        fun putAll(values: Map<String, String>)
    }

    private class SharedPrefsTrialStorage(
        private val prefs: SharedPreferences
    ) : TrialStorage {
        override fun getString(key: String): String? = prefs.getString(key, null)

        override fun putAll(values: Map<String, String>) {
            val editor = prefs.edit()
            for ((k, v) in values) {
                editor.putString(k, v)
            }
            editor.commit()
        }
    }
}
