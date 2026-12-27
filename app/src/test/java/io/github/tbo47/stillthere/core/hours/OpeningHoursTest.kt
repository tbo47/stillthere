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
            "Mo-Fr 09:00-18:00; Dec 24-26 off",
            "Mo-Fr 09:00-18:00; Jan 01,Dec 25 off",
            "Dec 25: off",
            "2026 Dec 25 off",
            "Dec 25",
            "Feb 30 off",
            "Nov Th[6] off",
            "Dec 25 off \"Christmas\"",
            "easter off",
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
        val rules = OpeningHours.parse("Mo-Fr 09:00-18:00; Dec 24-26 off")
        assertTrue(rules[0] is WeekdayRule)
        assertEquals(RawRule("Dec 24-26 off"), rules[1])
    }

    @Test
    fun readsARuleForOneDayOfTheYear() {
        assertEquals(
            listOf(
                WeekdayRule(setOf(0, 1, 2, 3, 4), spans = listOf(TimeSpan(540, 1080))),
                DateRule(DateOfYear(12, 24), spans = listOf(TimeSpan(540, 720), TimeSpan(780, 960))),
                DateRule(DateOfYear(12, 25), closed = true),
                DateRule(NthWeekday(month = 11, weekday = 3, nth = 4), closed = true),
            ),
            OpeningHours.parse("Mo-Fr 09:00-18:00; Dec 24 09:00-12:00,13:00-16:00; Dec 25 off; Nov Th[4] off"),
        )
        assertEquals(listOf(DateRule(NthWeekday(5, 0, -1), closed = true)), OpeningHours.parse("May Mo[-1] off"))
        assertEquals(listOf(DateRule(DateOfYear(2, 29), closed = true)), OpeningHours.parse("Feb 29 off"))
    }

    @Test
    fun writesTheDayOfTheMonthWithTwoDigits() {
        for (value in listOf(
            "Mo-Fr 09:00-18:00; Dec 25 off",
            "Mo-Sa 09:00-19:00; Dec 24 09:00-16:00; Dec 25 off; Jan 01 off",
            "Mo-Sa 09:00-19:00; Nov Th[4] off",
            "Jul 14 off",
        )) {
            assertEquals(value, roundTrip(value))
        }
        assertEquals("Jan 01 off", roundTrip("jan 1 closed"))
        assertEquals("Nov Th[4] off", roundTrip("NOV th[4] off"))
        assertEquals("Dec 31 09:00-16:00", roundTrip("Dec 31 9:00 - 16:00"))
    }

    @Test
    fun daysOfTheYearAreWrittenAfterEverythingElse() {
        val weekdays = WeekdayRule(setOf(0, 1, 2, 3, 4, 5), spans = listOf(TimeSpan(540, 1140)))
        val christmas = DateRule(DateOfYear(12, 25), closed = true)
        val newYear = DateRule(DateOfYear(1, 1), closed = true)
        // In the order of entry, the weekdays would open the shop again on 25 December.
        assertEquals(
            "Mo-Sa 09:00-19:00; Su off; Dec 25 off; Jan 01 off",
            OpeningHours.format(listOf(christmas, weekdays, newYear, WeekdayRule(setOf(6), closed = true))),
        )
        assertEquals("Mo-Sa 09:00-19:00; Dec 25 off", roundTrip("Dec 25 off; Mo-Sa 09:00-19:00"))
        assertEquals("Apr-Oct Mo-Su 10:00-18:00; Dec 25 off", roundTrip("Dec 25 off; Apr-Oct Mo-Su 10:00-18:00"))
    }

    @Test
    fun alwaysOpenBeforeAnotherRuleIsNotWrittenAs247() {
        val closedAtChristmas = listOf(DateRule(DateOfYear(12, 25), closed = true), OpeningHours.ALWAYS_OPEN)
        assertEquals("Mo-Su 00:00-24:00; Dec 25 off", OpeningHours.format(closedAtChristmas))
        assertEquals(closedAtChristmas.reversed(), OpeningHours.parse("Mo-Su 00:00-24:00; Dec 25 off"))
        // With the other rule deleted it is the whole value again.
        assertEquals("24/7", OpeningHours.format(OpeningHours.parse("Mo-Su 00:00-24:00; Dec 25 off").take(1)))
    }

    @Test
    fun theDateADayOfTheYearFallsOn() {
        assertEquals(java.time.LocalDate.of(2026, 12, 25), DateOfYear(12, 25).dateIn(2026))
        assertEquals(java.time.LocalDate.of(2028, 2, 29), DateOfYear(2, 29).dateIn(2028))
        assertEquals(null, DateOfYear(2, 29).dateIn(2026))
        val thanksgiving = NthWeekday(month = 11, weekday = 3, nth = 4)
        assertEquals(java.time.LocalDate.of(2026, 11, 26), thanksgiving.dateIn(2026))
        assertEquals(java.time.LocalDate.of(2027, 11, 25), thanksgiving.dateIn(2027))
        assertEquals(java.time.LocalDate.of(2026, 5, 25), NthWeekday(5, 0, -1).dateIn(2026))
        // November 2026 has four Thursdays, October 2026 five.
        assertEquals(null, NthWeekday(11, 3, 5).dateIn(2026))
        assertEquals(java.time.LocalDate.of(2026, 10, 29), NthWeekday(10, 3, 5).dateIn(2026))
    }

    @Test
    fun aRuleKeepsItsDaysWhenItsTimesChange() {
        val christmasEve = DateRule(DateOfYear(12, 24), closed = true)
        assertEquals(DateRule(DateOfYear(12, 24), listOf(TimeSpan(540, 960))), christmasEve.withTimes(listOf(TimeSpan(540, 960))))
        val sunday = WeekdayRule(setOf(6), publicHolidays = true, spans = listOf(TimeSpan(540, 720)))
        assertEquals(WeekdayRule(setOf(6), publicHolidays = true, closed = true), sunday.withTimes(emptyList(), closed = true))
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
        // A day of the year and a raw rule name no weekday, so they do not count as a first rule.
        assertEquals(OpeningHours.WORKING_DAYS, OpeningHours.suggestedDays(OpeningHours.parse("Dec 25 off")))
        assertEquals(OpeningHours.WORKING_DAYS, OpeningHours.suggestedDays(OpeningHours.parse("Dec 24-26 off")))
    }

    @Test
    fun dayLabels() {
        assertEquals("Mo-We, Fr, PH", OpeningHours.formatDays(WeekdayRule(setOf(0, 1, 2, 4), publicHolidays = true), ", "))
        assertEquals("PH", OpeningHours.formatDays(WeekdayRule(emptySet(), publicHolidays = true)))
        assertEquals("Sa,Su", OpeningHours.formatDays(WeekdayRule(setOf(5, 6))))
    }
}
