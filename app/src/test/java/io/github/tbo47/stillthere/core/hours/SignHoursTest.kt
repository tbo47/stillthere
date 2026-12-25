package io.github.tbo47.stillthere.core.hours

import io.github.tbo47.stillthere.core.ai.PoiExtractionNormalizer
import io.github.tbo47.stillthere.core.ai.PoiScanJsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignHoursTest {
    private fun osm(text: String) = SignHours.toOpeningHours(text)

    @Test
    fun valuesFromTheField() {
        assertEquals("Mo-Sa 11:00-13:00,14:00-19:00", osm("Mo-Sa 11h-13h/14h-19h"))
        assertEquals(
            "Mo-Fr 12:00-15:00,18:00-22:00; Sa,Su 18:00-22:00",
            osm("Mo-Fr 12h-15h; 18h-22h; Week End 18h-22h"),
        )
    }

    @Test
    fun theResultIsWhatTheEditorReads() {
        for (sign in listOf("Mo-Sa 11h-13h/14h-19h", "Mo-Fr 12h-15h; 18h-22h; Week End 18h-22h")) {
            val value = osm(sign)
            val rules = OpeningHours.parse(value)
            assertTrue(value, rules.all { it is WeekdayRule })
            assertEquals(value, OpeningHours.format(rules))
        }
    }

    @Test
    fun timesAsHoursAndMinutes() {
        assertEquals("Mo-Fr 09:30-18:00", osm("Mo-Fr 9h30-18h"))
        assertEquals("Mo-Fr 09:30-18:00", osm("Mo-Fr 9 h 30 - 18 h 00"))
        assertEquals("Mo-Fr 09:30-18:00", osm("Mo-Fr 9H30-18H"))
        assertEquals("Mo-Fr 09:30-18:00", osm("Mo-Fr 9.30-18.00"))
        assertEquals("Mo-Fr 09:00-18:00", osm("Mo-Fr 9:00-18:00"))
        assertEquals("Mo-Fr 09:00-18:00", osm("Mo-Fr 9-18"))
        assertEquals("Mo-Fr 09:00-18:30", osm("Mo-Fr 0900-1830"))
        assertEquals("Mo-Fr 09:00-18:30", osm("Mo-Fr 9-18.30 Uhr"))
        assertEquals("Mo-Fr 09:00-18:30", osm("Mo-Fr 9u-18u30"))
        assertEquals("Mo-Fr 09:00-12:00", osm("Mo-Fr 9 heures - midi"))
    }

    @Test
    fun twelveHourClock() {
        assertEquals("Mo-Fr 09:00-17:00", osm("Mo-Fr 9am-5pm"))
        assertEquals("Mo-Fr 09:30-17:30", osm("Mo-Fr 9:30 AM - 5:30 PM"))
        assertEquals("Mo-Fr 09:00-17:00", osm("Mo-Fr 9 a.m. - 5 p.m."))
        assertEquals("Mo-Fr 00:00-12:00", osm("Mo-Fr 12am-12pm"))
        // One "am" or "pm" for both ends.
        assertEquals("Mo-Fr 09:00-17:00", osm("Mo-Fr 9-5pm"))
        assertEquals("Mo-Fr 13:00-17:00", osm("Mo-Fr 1-5pm"))
        assertEquals("Mo-Fr 10:00-12:00", osm("Mo-Fr 10-12pm"))
        assertEquals("Mo-Fr 09:00-17:00", osm("Mo-Fr 9am-5"))
        assertEquals("Fr,Sa 20:00-02:00", osm("Fr,Sa 8pm-2"))
    }

    @Test
    fun midnightAsClosingTime() {
        assertEquals("Fr,Sa 18:00-24:00", osm("Fr,Sa 18h-minuit"))
        assertEquals("Fr,Sa 18:00-24:00", osm("Fr,Sa 6pm-12am"))
        assertEquals("Fr,Sa 18:00-24:00", osm("Fr,Sa 18:00-00:00"))
        assertEquals("Mo-Su 00:00-06:00", osm("midnight-6am"))
    }

    @Test
    fun rangesOfOneDayAreJoinedByAComma() {
        val expected = "Mo-Fr 09:00-12:00,14:00-18:00"
        assertEquals(expected, osm("Mo-Fr 9h-12h / 14h-18h"))
        assertEquals(expected, osm("Mo-Fr 9h-12h, 14h-18h"))
        assertEquals(expected, osm("Mo-Fr 9h-12h et 14h-18h"))
        assertEquals(expected, osm("Mo-Fr 9h-12h & 14h-18h"))
        assertEquals(expected, osm("Mo-Fr 9h-12h + 14h-18h"))
        assertEquals(expected, osm("Mo-Fr 9h-12h 14h-18h"))
        assertEquals(expected, osm("Mo-Fr 09:00-12:00 and 14:00-18:00"))
        assertEquals(expected, osm("Mo-Fr: 09:00-12:00, 14:00-18:00"))
    }

    @Test
    fun timesWithoutDaysContinueTheRuleBefore() {
        assertEquals("Mo-Fr 09:00-12:00,14:00-18:00", osm("Mo-Fr 09:00-12:00; 14:00-18:00"))
        assertEquals("Mo-Fr 09:00-12:00,14:00-18:00; Sa 09:00-12:00", osm("Mo-Fr 9h-12h\n14h-18h\nSa 9h-12h"))
        // Days on a line of their own.
        assertEquals("Mo-Fr 09:00-12:00,14:00-18:00; Su off", osm("Lundi-Vendredi\n9h-12h\n14h-18h\nDimanche\nFermé"))
        // Times alone are every day, and a second part still continues the first.
        assertEquals("Mo-Su 09:00-19:00", osm("9h-19h"))
        assertEquals("Mo-Su 09:00-12:00,14:00-19:00", osm("9h-12h; 14h-19h"))
        // Not after a closed day, and not after a part that was not understood.
        assertEquals("Su off; Mo-Su 09:00-18:00", osm("Su off; 9h-18h"))
        assertEquals("Dec 25 off; Mo-Su 09:00-18:00", osm("Dec 25 off; 9h-18h"))
    }

    @Test
    fun wordsForSeveralDays() {
        assertEquals("Sa,Su 10:00-18:00", osm("week-end 10h-18h"))
        assertEquals("Sa,Su 10:00-18:00", osm("Weekends 10am-6pm"))
        assertEquals("Sa,Su off", osm("Wochenende geschlossen"))
        assertEquals("Mo-Fr 08:00-17:00", osm("Weekdays 8am-5pm"))
        assertEquals("Mo-Su 09:00-20:00", osm("Tous les jours 9h-20h"))
        assertEquals("Mo-Su 09:00-20:00", osm("Ouvert 7j/7 de 9h à 20h"))
        assertEquals("Mo-Su 09:00-20:00", osm("Daily 9am-8pm"))
        assertEquals("Mo-Sa 09:00-19:00; PH off", osm("Lu-Sa 9h-19h; jours fériés fermé"))
        assertEquals("Mo-Sa,PH 09:00-19:00", osm("Mo-Sa,PH 9h-19h"))
    }

    @Test
    fun aroundTheClock() {
        assertEquals("24/7", osm("24/7"))
        assertEquals("24/7", osm("7j/7 24h/24"))
        assertEquals("24/7", osm("24h/24 7j/7"))
        assertEquals("Mo-Fr 00:00-24:00", osm("Mo-Fr 24h/24"))
    }

    @Test
    fun wordsBetweenDaysAndTimes() {
        assertEquals(
            "Mo-Fr 09:00-12:00,14:00-19:00; Sa 09:00-12:00",
            osm("Du lundi au vendredi de 9h à 12h et de 14h à 19h; samedi de 9h à 12h"),
        )
        assertEquals("Mo-Fr 09:00-17:00; Sa,Su off", osm("Monday to Friday 9am to 5pm; Saturday and Sunday closed"))
        assertEquals("Mo-Fr 09:00-18:30; Sa 09:00-13:00", osm("Montag bis Freitag 9.00 - 18.30 Uhr; Sa 9-13 Uhr"))
        assertEquals("Mo-Fr 09:00-13:00,15:00-19:00", osm("Dal lunedì al venerdì dalle 9 alle 13 e dalle 15 alle 19"))
        assertEquals("Mo-Fr 09:00-14:00,17:00-20:00", osm("De lunes a viernes de 9:00 a 14:00 y de 17:00 a 20:00"))
        assertEquals("Mo-Fr 09:00-18:00", osm("ma t/m vr 9u-18u"))
        assertEquals("Mo-Fr 09:00-18:00", osm("Seg a Sex das 9h às 18h"))
        assertEquals("Mo,We,Fr 10:00-12:00", osm("Mo/We/Fr 10h-12h"))
        assertEquals("Tu-Sa 09:30-12:30,14:00-19:00; Mo,Su off", osm("Mardi-Samedi : 9h30-12h30 / 14h-19h, fermé dimanche et lundi"))
    }

    @Test
    fun severalRulesWithoutASemicolon() {
        assertEquals("Mo-Fr 09:00-12:00; Sa 10:00-14:00", osm("Mo-Fr 9h-12h, Sa 10h-14h"))
        assertEquals("Mo-Fr 09:00-12:00; Sa 10:00-14:00", osm("Mo-Fr 9h-12h Sa 10h-14h"))
        assertEquals("Mo-Sa 09:00-19:00; Su off", osm("Mo-Sa 9h-19h, Su fermé"))
        // A rule after `;` replaces earlier ones on its days, and the hours after midnight of the
        // evening before with them: such rules stay joined by a comma.
        assertEquals("Mo-Sa 09:00-12:00, We 15:00-18:00", osm("Mo-Sa 09:00-12:00, We 15:00-18:00"))
        assertEquals("Mo-Th,Su 11:00-03:00, Fr,Sa 11:00-05:00", osm("Su-Th 11:00-03:00, Fr-Sa 11:00-05:00"))
    }

    @Test
    fun whatIsAlreadyRightStaysAsItIs() {
        for (value in listOf(
            "Mo-Fr 09:00-18:00",
            "Mo-Fr 08:00-12:00,13:00-17:30; Sa 08:00-12:00",
            "Mo-Fr 08:00-12:00,13:00-17:30; Sa 08:00-12:00; PH off",
            "Mo 10:00-12:00,12:30-15:00; Tu-Fr 08:00-12:00,12:30-15:00; Sa 08:00-12:00",
            "Mo-Su,PH 15:00-03:00",
            "Mo-Sa 08:00-20:00; Su,PH off",
            "Fr,Sa 22:00-02:00",
            "Mo-Su 06:00-26:00",
            "24/7",
        )) {
            assertEquals(value, osm(value))
        }
    }

    @Test
    fun whatIsNotUnderstoodIsKeptAsWritten() {
        for (value in listOf(
            "Mo-Fr 09:00-18:00; Dec 25 off",
            "sunrise-sunset",
            "Mo-Fr 10:00+",
            "Apr-Oct Mo-Su 10:00-18:00",
            "Mo-Fr 09:00-18:00 \"by appointment; ring the bell\"",
            "Mo-Sa 08:00-13:00,14:00-17:00 || \"by appointment\"",
            "week 1-10 Mo 10:00-12:00",
            "Su[1] 10:00-12:00",
            "SH Mo-Fr 10:00-12:00",
            "Mo-Fr",
            "off",
            "Mo 25:00-26:00",
            "Mo 10:00-12:00 off",
            "Mo-Fr 9h-12h sur rendez-vous",
            "7/8-23",
        )) {
            assertEquals(value, osm(value))
        }
        // The parts around one that is not understood are still put right.
        assertEquals("Mo-Fr 09:00-18:00; Dec 25 off; Sa 09:00-12:00", osm("Mo-Fr 9h-18h; Dec 25 off; Sa 9h-12h"))
    }

    @Test
    fun cleaningTwiceChangesNothing() {
        for (sign in listOf(
            "Mo-Sa 11h-13h/14h-19h",
            "Mo-Fr 12h-15h; 18h-22h; Week End 18h-22h",
            "Su-Th 11:00-03:00, Fr-Sa 11:00-05:00",
            "Du lundi au vendredi de 9h à 12h et de 14h à 19h; samedi de 9h à 12h",
            "9h-19h",
            "Mo-Fr 9h-18h; Dec 25 off",
        )) {
            val once = osm(sign)
            assertEquals(once, osm(once))
        }
    }

    @Test
    fun emptyValues() {
        assertEquals("", osm(""))
        assertEquals("", osm(" ; \n"))
        assertNull(PoiExtractionNormalizer.cleanOpeningHours(null))
        assertNull(PoiExtractionNormalizer.cleanOpeningHours("  "))
        assertNull(PoiExtractionNormalizer.cleanOpeningHours("N/A"))
    }

    @Test
    fun theScannerCleansWhatTheModelReturns() {
        val parsed = PoiScanJsonParser.parse("""{"opening_hours": "Lu–Sa 11h–13h / 14h–19h\nDi fermé"}""")
        assertEquals("Mo-Sa 11:00-13:00,14:00-19:00; Su off", parsed!!.openingHours)
    }
}
