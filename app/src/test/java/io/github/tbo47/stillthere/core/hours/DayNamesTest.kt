package io.github.tbo47.stillthere.core.hours

import io.github.tbo47.stillthere.core.ai.PoiExtractionNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayNamesTest {
    private fun en(text: String) = DayNames.toEnglish(text)

    @Test
    fun frenchSignFromTheField() {
        assertEquals("Mo-Fr 08:30-20:00; Sa 09:00-19:00", en("Lu-Ve 08:30-20:00; Sa 09:00-19:00"))
    }

    @Test
    fun englishIsLeftAsItIs() {
        val valid = "Mo-Fr 09:00-18:00; Sa 10:00-14:00; Su,PH off"
        assertEquals(valid, en(valid))
        assertEquals("24/7", en("24/7"))
        assertEquals("", en(""))
    }

    @Test
    fun englishLongNames() {
        assertEquals("Mo-Fr 09:00-17:00", en("Mon - Fri 09:00 - 17:00"))
        assertEquals("Sa,Su off", en("Saturday,Sunday closed"))
    }

    @Test
    fun abbreviationsWithDotsAndAccents() {
        assertEquals("Mo-Fr 10:00-19:00; Sa 10:00-13:00", en("Lun.-Ven. 10:00-19:00; Sam. 10:00-13:00"))
        assertEquals("We-Sa 12:00-22:00", en("Mié-Sáb 12:00-22:00"))
        assertEquals("Tu-Su 11:00-23:00", en("martedì-domenica 11:00-23:00"))
    }

    @Test
    fun theSameAbbreviationReadInTheLanguageOfTheText() {
        // French: Di is Sunday.
        assertEquals("Mo-Sa 09:00-19:00; Su off", en("Lu-Sa 09:00-19:00; Di fermé"))
        // German: Di is Tuesday, Do Thursday, So Sunday.
        assertEquals("Tu-Th 09:00-18:00; Su off", en("Di-Do 09:00-18:00; So geschlossen"))
        // Italian: Do is Sunday.
        assertEquals("Mo-Fr 08:00-20:00; Su 09:00-13:00", en("Lu-Ve 08:00-20:00; Do 09:00-13:00"))
        // Dutch: Ma is Monday.
        assertEquals("Mo-Fr 09:00-17:30; Sa 10:00-16:00; Su off", en("Ma-Vr 09:00-17:30; Za 10:00-16:00; Zo gesloten"))
        // Spanish: Mi and Vi.
        assertEquals("Mo,We,Fr 10:00-14:00", en("Lu,Mi,Vi 10:00-14:00"))
    }

    @Test
    fun portuguese() {
        assertEquals("Mo-Fr 09:00-19:00; Sa 09:00-13:00", en("Seg-Sex 09:00-19:00; Sáb 09:00-13:00"))
    }

    @Test
    fun theResultParses() {
        val cleaned = PoiExtractionNormalizer.cleanOpeningHours("Lu–Ve 08:30–20:00 ; Sa 09:00–19:00")
        assertEquals("Mo-Fr 08:30-20:00; Sa 09:00-19:00", cleaned)
        val rules = OpeningHours.parse(cleaned)
        assertTrue(rules.isNotEmpty() && rules.all { it is WeekdayRule })
    }
}
