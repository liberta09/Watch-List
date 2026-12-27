package com.kaan.watchlist.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class VerificationRulesTest {
    @Test
    fun `arka arkaya gonderme 60 saniye engellenir`() {
        assertEquals(0, VerificationRules.waitSeconds(0, 500_000))
        assertEquals(60, VerificationRules.waitSeconds(1_000, 1_000))
        assertEquals(1, VerificationRules.waitSeconds(1_000, 60_999))
        assertEquals(0, VerificationRules.waitSeconds(1_000, 61_000))
        assertEquals(0, VerificationRules.waitSeconds(1_000, 900_000))
    }
}
