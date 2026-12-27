package io.github.tbo47.stillthere.core.hours

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HolidayDaysTest {

    private val christmasEve = DateOfYear(12, 24)
    private val christmas = DateOfYear(12, 25)
    private val newYearsEve = DateOfYear(12, 31)
    private val newYear = DateOfYear(1, 1)

    private fun offered(country: String?, date: String, value: String? = null) =
        HolidayDays.offered(country, LocalDate.parse(date), OpeningHours.parse(value))

    @Test
    fun offersADayFromAMonthBeforeUntilTwoWeeksAfter() {
        assertEquals(emptyList<YearDay>(), offered(null, "2026-11-23"))
        assertEquals(listOf(christmasEve), offered(null, "2026-11-24"))
        assertEquals(listOf(christmasEve, christmas), offered(null, "2026-11-25"))
        assertEquals(listOf(christmasEve, christmas, newYearsEve, newYear), offered(null, "2026-12-01"))
        // The notice about both days is still on the door after the first of them.
        assertEquals(listOf(christmasEve, christmas, newYearsEve, newYear), offered(null, "2026-12-27"))
        assertEquals(listOf(christmasEve, christmas, newYearsEve, newYear), offered(null, "2027-01-07"))
        assertEquals(listOf(christmas, newYearsEve, newYear), offered(null, "2027-01-08"))
        assertEquals(listOf(newYear), offered(null, "2027-01-15"))
        assertEquals(emptyList<YearDay>(), offered(null, "2027-01-16"))
        assertEquals(emptyList<YearDay>(), offered("fr", "2027-03-31"))
    }

    @Test
    fun offersTheDaysOfTheCountry() {
        val firstOfMay = DateOfYear(5, 1)
        val bastilleDay = DateOfYear(7, 14)
        val fourthOfJuly = DateOfYear(7, 4)
        assertEquals(listOf(firstOfMay), offered("fr", "2026-04-01"))
        assertEquals(listOf(firstOfMay), offered("fr", "2026-05-15"))
        assertEquals(emptyList<YearDay>(), offered("fr", "2026-05-16"))
        assertEquals(listOf(bastilleDay), offered("fr", "2026-06-14"))
        assertEquals(listOf(fourthOfJuly), offered("us", "2026-06-14"))
        assertEquals(emptyList<YearDay>(), offered("de", "2026-06-14"))
        assertEquals(emptyList<YearDay>(), offered(null, "2026-06-14"))
    }

    @Test
    fun thanksgivingMovesWithTheYear() {
        // 26 November in 2026, 25 November in 2027.
        assertEquals(emptyList<YearDay>(), offered("us", "2026-10-25"))
        assertEquals(listOf(HolidayDays.THANKSGIVING), offered("us", "2026-10-26"))
        assertEquals(listOf(HolidayDays.THANKSGIVING), offered("us", "2027-10-25"))
        assertEquals(
            listOf(HolidayDays.THANKSGIVING, christmasEve, christmas, newYearsEve, newYear),
            offered("us", "2026-12-10"),
        )
        assertEquals(listOf(christmasEve, christmas, newYearsEve, newYear), offered("us", "2026-12-11"))
        assertEquals(listOf(christmasEve, christmas, newYearsEve, newYear), offered("fr", "2026-12-10"))
    }

    @Test
    fun aDayWithARuleIsNotOfferedAgain() {
        assertEquals(
            listOf(christmasEve, newYearsEve, newYear),
            offered("fr", "2026-12-27", "Mo-Sa 09:00-19:00; Dec 25 off"),
        )
        assertEquals(
            listOf(newYearsEve),
            offered("fr", "2026-12-27", "Mo-Sa 09:00-19:00; Dec 24 09:00-16:00; Dec 25 off; Jan 1 off"),
        )
        assertEquals(emptyList<YearDay>(), offered("us", "2026-11-01", "Nov Th[4] off"))
        // A rule kept as written is not looked into.
        assertEquals(
            listOf(christmasEve, christmas, newYearsEve, newYear),
            offered("fr", "2026-12-27", "Mo-Sa 09:00-19:00; Dec 25,Jan 01 off"),
        )
    }
}
