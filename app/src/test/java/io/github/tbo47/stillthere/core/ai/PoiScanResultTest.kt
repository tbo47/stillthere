package io.github.tbo47.stillthere.core.ai

import io.github.tbo47.stillthere.core.hours.WeekdayRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoiScanResultTest {
    @Test
    fun parsesFencedJsonAndNormalizesFields() {
        val raw = """
            Here are the details:
            ```json
            {
              "name": "Café de la Place",
              "website": "cafedelaplace.fr.",
              "phone": "+33 1 42 68 55 00",
              "opening_hours": "Mo–Fr 08:30–19:00; Sa 09:00–18:00; Su off"
            }
            ```
        """.trimIndent()

        val parsed = PoiScanJsonParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("Café de la Place", parsed!!.name)
        assertEquals("https://cafedelaplace.fr", parsed.website)
        assertEquals("+33 1 42 68 55 00", parsed.phone)
        assertEquals("Mo-Fr 08:30-19:00; Sa 09:00-18:00; Su off", parsed.openingHours)
        val rules = parsed.parsedWeekdayRules()
        assertNotNull(rules)
        assertTrue(rules!!.any { it is WeekdayRule })
    }

    @Test
    fun treatsPlaceholderValuesAsNull() {
        val raw = """{"name": "N/A", "website": "null", "phone": "-", "opening_hours": ""}"""
        val parsed = PoiScanJsonParser.parse(raw)
        assertNotNull(parsed)
        assertNull(parsed!!.name)
        assertNull(parsed.website)
        assertNull(parsed.phone)
        assertNull(parsed.openingHours)
        assertTrue(parsed.isEmpty)
    }

    @Test
    fun ocrFallbackExtractsBasicFields() {
        val ocr = """
            Boulangerie Martin
            Mo-Sa 07:00-20:00
            Tel: +33 6 12 34 56 78
            www.boulangerie-martin.fr
        """.trimIndent()

        val parsed = OcrFallbackParser.parse(ocr)
        assertEquals("Boulangerie Martin", parsed.name)
        assertEquals("https://www.boulangerie-martin.fr", parsed.website)
        assertEquals("+33 6 12 34 56 78", parsed.phone)
        assertEquals("Mo-Sa 07:00-20:00", parsed.openingHours)
    }

    @Test
    fun tagApplierPreservesExistingContactSchemeAndAppliesFields() {
        val existing = mapOf(
            "amenity" to "restaurant",
            "contact:phone" to "+33 1 00 00 00 00",
        )
        val updated = PoiTagApplier.apply(
            existingTags = existing,
            name = "Bistro Bleu",
            website = "instagram.com/bistrobleu",
            phone = "+33 1 23 45 67 89",
            openingHours = "Tu-Su 11:30-23:00",
        )
        assertEquals("restaurant", updated["amenity"])
        assertEquals("Bistro Bleu", updated["name"])
        assertEquals("https://www.instagram.com/bistrobleu", updated["contact:instagram"])
        assertEquals("+33 1 23 45 67 89", updated["contact:phone"])
        assertEquals("Tu-Su 11:30-23:00", updated["opening_hours"])
    }
}
