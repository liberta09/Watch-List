package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRulesTest {
    private fun required(json: String, current: Boolean = false) = UpdateRules.isRequired(current, 31, UpdateRules.minVersionCode(json))

    @Test fun `esit surum zorunlu degildir`() = assertFalse(required("""{ "minVersionCode": 31 }"""))

    @Test fun `dusuk surum guncellenmek zorundadir`() = assertTrue(required("""{ "minVersionCode": 32 }"""))

    @Test fun `yuksek surum zorunlu degildir`() = assertFalse(required("""{ "minVersionCode": 30 }"""))

    @Test fun `eksik alan kilitlemez`() {
        for (json in listOf("{}", """{ "minVersion": 32 }""", """{ "minVersionCode": null }""")) {
            assertNull(json, UpdateRules.minVersionCode(json))
            assertFalse(json, required(json))
        }
    }

    @Test fun `sayi olmayan deger kilitlemez`() {
        for (value in listOf("\"32\"", "\"abc\"", "true", "[32]", "{}", "32.5", "99999999999", "1e999999999")) {
            assertNull(value, UpdateRules.minVersionCode("""{ "minVersionCode": $value }"""))
        }
    }

    @Test fun `bozuk dosya kilitlemez`() {
        for (json in listOf("", "404: Not Found", "<html></html>", "[]", "32", """{ "minVersionCode": 32""")) assertNull(json, UpdateRules.minVersionCode(json))
    }

    @Test fun `sifir ve eksi deger zorunlu kilmaz`() {
        assertEquals(0, UpdateRules.minVersionCode("""{ "minVersionCode": 0 }"""))
        assertEquals(-5, UpdateRules.minVersionCode("""{ "minVersionCode": -5 }"""))
        assertFalse(required("""{ "minVersionCode": 0 }"""))
        assertFalse(required("""{ "minVersionCode": -5 }"""))
    }

    @Test fun `basarisiz okuma durumu degistirmez, dusuk deger kaldirir`() {
        assertTrue(required("404: Not Found", current = true))
        assertFalse(required("404: Not Found", current = false))
        assertFalse(required("""{ "minVersionCode": 31 }""", current = true))
    }

    @Test fun `son basarili okumadan alti saat sonra yeniden bakilir`() {
        val hour = 60 * 60 * 1000L
        assertTrue(UpdateRules.isCheckDue(null, 100 * hour))
        assertFalse(UpdateRules.isCheckDue(100 * hour, 106 * hour - 1))
        assertTrue(UpdateRules.isCheckDue(100 * hour, 106 * hour))
        assertTrue(UpdateRules.isCheckDue(100 * hour, 99 * hour))
    }
}
