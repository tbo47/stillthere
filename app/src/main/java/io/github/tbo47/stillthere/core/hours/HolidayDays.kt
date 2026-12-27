package io.github.tbo47.stillthere.core.hours

import java.time.LocalDate

/**
 * The days of the year that the "Working days" dialog offers under the weekdays: the ones a
 * notice on the door is likely to be about right now.
 *
 * A day is offered from a month before it until two weeks after it, which is when such a notice
 * hangs there, and no longer once a rule for it is entered. The rule that is entered holds for
 * every year, not for the coming one only.
 */
object HolidayDays {
    /** The fourth Thursday of November. */
    val THANKSGIVING = NthWeekday(month = 11, weekday = 3, nth = 4)

    private val EVERYWHERE = listOf(DateOfYear(12, 24), DateOfYear(12, 25), DateOfYear(12, 31), DateOfYear(1, 1))

    /**
     * By lower-case ISO country code, as `RegionIndex.countryAt` gives it: overseas territories
     * come under their country.
     */
    private val BY_COUNTRY: Map<String, List<YearDay>> = mapOf(
        "fr" to listOf(DateOfYear(5, 1), DateOfYear(7, 14)),
        "us" to listOf(DateOfYear(7, 4), THANKSGIVING),
    )

    const val MONTHS_BEFORE = 1L
    const val DAYS_AFTER = 14L

    /**
     * The days to offer for a POI in [country] on [today], the nearest first, without those
     * [rules] already has a rule for.
     */
    fun offered(country: String?, today: LocalDate, rules: List<OhRule>): List<YearDay> {
        val entered = rules.filterIsInstance<DateRule>().map { it.day }.toSet()
        return (EVERYWHERE + BY_COUNTRY[country].orEmpty())
            .filter { it !in entered }
            .mapNotNull { day -> dateNear(day, today)?.let { day to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    /** The date of [day] that [today] is within reach of, in this year, the last or the next. */
    private fun dateNear(day: YearDay, today: LocalDate): LocalDate? =
        (today.year - 1..today.year + 1)
            .mapNotNull { day.dateIn(it) }
            .firstOrNull { !today.isBefore(it.minusMonths(MONTHS_BEFORE)) && !today.isAfter(it.plusDays(DAYS_AFTER)) }
}
