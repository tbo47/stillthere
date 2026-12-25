package io.github.tbo47.stillthere.core.ai

import io.github.tbo47.stillthere.core.hours.OpeningHours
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
    fun bothPromptsSpellOutTheSyntaxOfTheHours() {
        val rule = PoiExtractionPrompt.OPENING_HOURS_RULE
        assertTrue(rule in PoiExtractionPrompt.IMAGE_PROMPT)
        assertTrue(rule in PoiExtractionPrompt.ocrPrompt("Lundi-Vendredi 9h-19h"))
        // The examples given to the models are themselves values the editor reads.
        for (example in listOf(
            "Mo-Sa 11:00-13:00,14:00-19:00",
            "Mo-Fr 12:00-15:00,18:00-22:00; Sa-Su 18:00-22:00",
            "Su off",
            "24/7",
        )) {
            assertTrue(example, "\"$example\"" in rule)
            assertTrue(example, OpeningHours.parse(example).all { it is WeekdayRule })
        }
    }

    @Test
    fun repairsHoursWrittenAsOnTheSign() {
        val first = PoiScanJsonParser.parse("""{"opening_hours": "Mo-Sa 11h-13h/14h-19h"}""")
        assertEquals("Mo-Sa 11:00-13:00,14:00-19:00", first!!.openingHours)
        val second = PoiScanJsonParser.parse("""{"opening_hours": "Mo-Fr 12h-15h; 18h-22h; Week End 18h-22h"}""")
        assertEquals("Mo-Fr 12:00-15:00,18:00-22:00; Sa,Su 18:00-22:00", second!!.openingHours)
        assertTrue(second.parsedWeekdayRules()!!.all { it is WeekdayRule })
        // Without a model the lines of the sign are copied, and repaired in the same way.
        val copied = OcrFallbackParser.parse("Chez Lucie\nLun-Ven 9h30-12h30 / 14h-19h\nSam 9h30-13h00")
        assertEquals("Mo-Fr 09:30-12:30,14:00-19:00; Sa 09:30-13:00", copied.openingHours)
        // What the user types in the review goes through the same repair when it is saved.
        val tags = PoiTagApplier.apply(emptyMap(), null, null, null, "Lu-Ve 9h-12h et 14h-18h")
        assertEquals("Mo-Fr 09:00-12:00,14:00-18:00", tags["opening_hours"])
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
