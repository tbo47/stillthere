package io.github.tbo47.stillthere.core.hours

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningHoursTest {

    private fun roundTrip(value: String) = OpeningHours.format(OpeningHours.parse(value))

    @Test
    fun parsesWeekdaysAndTimes() {
        val rules = OpeningHours.parse("Mo-Fr 09:00-12:00,14:00-18:00; Sa 10:00-14:00")
        assertEquals(
            listOf(
                WeekdayRule(setOf(0, 1, 2, 3, 4), spans = listOf(TimeSpan(540, 720), TimeSpan(840, 1080))),
                WeekdayRule(setOf(5), spans = listOf(TimeSpan(600, 840))),
            ),
            rules,
        )
    }

    @Test
    fun canonicalValuesSurviveUnchanged() {
        for (value in listOf(
            "Mo-Fr 09:00-18:00",
            "Mo-Fr 09:00-12:00,14:00-18:00; Sa 10:00-14:00",
            "24/7",
            "Mo,Tu 08:00-20:00",
            "Mo-Sa 08:00-20:00; Su,PH off",
            "PH off",
            "Fr,Sa 22:00-02:00",
            "Mo-Su 06:00-26:00",
        )) {
            assertEquals(value, roundTrip(value))
        }
    }

    @Test
    fun toleratesLooseSpellingAndNormalisesIt() {
        assertEquals("Mo-Fr 09:00-18:00", roundTrip("mo-fr 9:00-18:00"))
        assertEquals("Mo,Tu 09:00-18:00", roundTrip("Mo, Tu 09:00 - 18:00"))
        assertEquals("Mo-Fr 09:00-12:00,14:00-18:00", roundTrip("Mo-Fr 09:00-12:00, 14:00-18:00"))
        assertEquals("Su off", roundTrip("Su closed"))
    }

    @Test
    fun timesWithoutDaysMeanEveryDay() {
        assertEquals(
            listOf(WeekdayRule(OpeningHours.ALL_DAYS, spans = listOf(TimeSpan(480, 1200)))),
            OpeningHours.parse("08:00-20:00"),
        )
        assertEquals("Mo-Su 08:00-20:00", roundTrip("08:00-20:00"))
    }

    @Test
    fun dayRangesWrapAroundTheWeekendWhenRead() {
        val rule = OpeningHours.parse("Sa-Mo 10:00-12:00").single() as WeekdayRule
        assertEquals(setOf(5, 6, 0), rule.days)
        assertEquals("Mo,Sa,Su 10:00-12:00", OpeningHours.format(listOf(rule)))
    }

    @Test
    fun whatTheFormCannotExpressIsKeptVerbatim() {
        for (value in listOf(
            "Mo-Fr 09:00-18:00; Dec 25 off",
            "sunrise-sunset",
            "Mo-Fr 10:00+",
            "Apr-Oct Mo-Su 10:00-18:00",
            "Mo-Fr 09:00-18:00 \"by appointment; ring the bell\"",
            "Mo-Fr 09:00-12:00, Sa 10:00-14:00",
            "week 1-10 Mo 10:00-12:00",
            "Su[1] 10:00-12:00",
            "Mo-Fr 09:00-18:00 || \"call us\"",
            "SH Mo-Fr 10:00-12:00",
            "Mo-Fr",
            "off",
            "Mo 25:00-26:00",
        )) {
            assertEquals(value, roundTrip(value))
        }
        val rules = OpeningHours.parse("Mo-Fr 09:00-18:00; Dec 25 off")
        assertTrue(rules[0] is WeekdayRule)
        assertEquals(RawRule("Dec 25 off"), rules[1])
    }

    @Test
    fun semicolonInsideACommentDoesNotSplit() {
        assertEquals(1, OpeningHours.parse("Mo-Fr 09:00-18:00 \"a; b\"").size)
    }

    @Test
    fun alwaysOpenIsWrittenAs247() {
        val everyDay = WeekdayRule(OpeningHours.ALL_DAYS, spans = listOf(TimeSpan(0, 1440)))
        assertEquals("24/7", OpeningHours.format(listOf(everyDay)))
        // ... but only when it really is: holidays or a second range make it an ordinary rule.
        assertEquals("Mo-Su,PH 00:00-24:00", OpeningHours.format(listOf(everyDay.copy(publicHolidays = true))))
    }

    @Test
    fun emptyAndBlankValuesHaveNoRules() {
        assertEquals(emptyList<OhRule>(), OpeningHours.parse(null))
        assertEquals(emptyList<OhRule>(), OpeningHours.parse("  ;  "))
        assertEquals("", OpeningHours.format(emptyList()))
    }

    @Test
    fun midnightAsClosingTimeIsTheEndOfTheDay() {
        assertEquals(1440, OpeningHours.closingTime(0))
        assertEquals(120, OpeningHours.closingTime(120))
        assertEquals("18:00-24:00", OpeningHours.formatSpan(TimeSpan(1080, OpeningHours.closingTime(0))))
    }

    @Test
    fun newRulesAreOfferedTheDaysNotYetCovered() {
        assertEquals(OpeningHours.WORKING_DAYS, OpeningHours.suggestedDays(emptyList()))
        assertEquals(setOf(5, 6), OpeningHours.suggestedDays(OpeningHours.parse("Mo-Fr 09:00-18:00")))
        assertEquals(setOf(6), OpeningHours.suggestedDays(OpeningHours.parse("Mo-Fr 09:00-18:00; Sa 09:00-12:00")))
        // Raw rules say nothing the form understands, so they do not count as a first rule.
        assertEquals(OpeningHours.WORKING_DAYS, OpeningHours.suggestedDays(OpeningHours.parse("Dec 25 off")))
    }

    @Test
    fun dayLabels() {
        assertEquals("Mo-We, Fr, PH", OpeningHours.formatDays(WeekdayRule(setOf(0, 1, 2, 4), publicHolidays = true), ", "))
        assertEquals("PH", OpeningHours.formatDays(WeekdayRule(emptySet(), publicHolidays = true)))
        assertEquals("Sa,Su", OpeningHours.formatDays(WeekdayRule(setOf(5, 6))))
    }
}
