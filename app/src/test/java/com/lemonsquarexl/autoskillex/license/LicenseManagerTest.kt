package com.lemonsquarexl.autoskillex.license

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseManagerTest {

    @Test
    fun testVectorsMatchApuExactSpecification() {
        assertEquals("ASK-1F20-F4F7", LicenseManager.expectedKeyFor("A1B2C3D4"))
        assertEquals("ASK-A6E0-2ABC", LicenseManager.expectedKeyFor("00000000"))
        assertEquals("ASK-B5D7-2BA0", LicenseManager.expectedKeyFor("3F7A91CE"))
        assertEquals(
            "B7547C9C",
            LicenseManager.hash("20261205120000" + "A1B2C3D4" + "LEMON_APU_V17_2026" + "TRIAL")
        )
    }

    @Test
    fun testValidateKeyTrimsAndEnforcesCaseSensitivity() {
        assertTrue(LicenseManager.validateKey("A1B2C3D4", "  ASK-1F20-F4F7  "))
        assertFalse(LicenseManager.validateKey("A1B2C3D4", "ask-1f20-f4f7"))
        assertFalse(LicenseManager.validateKey("A1B2C3D4", ""))
        assertFalse(LicenseManager.validateKey("A1B2C3D4", "ASK-0000-0000"))
    }

    @Test
    fun testTrialLifecycleAndTamperDetection() {
        val store = InMemoryTrialStorage()
        val code = "A1B2C3D4"
        val t0 = 29_000_000L

        assertEquals(TRIAL_MINUTES, LicenseManager.evaluateTrial(t0, code, store))
        assertEquals(TRIAL_MINUTES - 4L, LicenseManager.evaluateTrial(t0 + 4L, code, store))
        // Clock rollback must expire trial immediately
        assertEquals(0L, LicenseManager.evaluateTrial(t0 + 2L, code, store))
        // Elapsed >= TRIAL_MINUTES must return 0
        assertEquals(0L, LicenseManager.evaluateTrial(t0 + TRIAL_MINUTES, code, store))

        // Tampering signature must return 0
        val clean = InMemoryTrialStorage()
        LicenseManager.evaluateTrial(t0, code, clean)
        clean.map["TrialSig"] = "BADSIG00"
        assertEquals(0L, LicenseManager.evaluateTrial(t0 + 1L, code, clean))
    }

    private class InMemoryTrialStorage : LicenseManager.TrialStorage {
        val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putAll(values: Map<String, String>) {
            map.putAll(values)
        }
    }
}
