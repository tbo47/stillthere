package io.github.tbo47.stillthere.core.osm

import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * For how long a check counts: the choices in the menu. [id] is what is stored, so it must not
 * change; [label] is what the user reads.
 */
enum class FreshFor(val id: String, val label: String, val period: Period) {
    DAYS_60("60d", "60 days", Period.ofDays(60)),
    MONTHS_6("6m", "6 months", Period.ofMonths(6)),
    MONTHS_12("12m", "12 months", Period.ofMonths(12));

    companion object {
        /** The limit for shops and the like. */
        val DEFAULT = DAYS_60

        /** The stored choice, or the default when there is none (or one that is not offered). */
        fun of(id: String?): FreshFor = entries.find { it.id == id } ?: DEFAULT
    }
}

/**
 * `check_date=YYYY-MM-DD` records the last day somebody verified on the ground that a POI is
 * still there. Only this one key counts (not `survey:date`, not the object's
 * last-edit time), and an object without it has never been checked. For how long a check counts
 * is up to the user ([FreshFor]).
 *
 * The last-edit time is used for one thing only: pointing out the
 * objects nobody has touched for years ([untouchedYears]).
 */
object CheckDate {
    const val KEY = "check_date"

    /**
     * Schools, hospitals, churches... (see [PoiKind.isStructure]) hardly ever open or close: a
     * check of one counts for this long, whatever the user has chosen for the rest.
     */
    val STRUCTURE_FRESH_FOR = FreshFor.MONTHS_12

    /**
     * After five years without an edit an object is pointed
     * out. Shops change hands faster than that, so it is probably wrong in some way.
     */
    const val UNTOUCHED_AFTER_DAYS = 365 * 5

    /** What a missing or unreadable date counts as: long enough ago to always be old. */
    private val NEVER: LocalDate = LocalDate.of(2020, 1, 1)

    fun format(date: LocalDate): String = date.toString() // ISO-8601, i.e. yyyy-MM-dd

    /** Accepts `2024-05-17`, and also the less precise `2024-05` and `2024` seen in the wild. */
    fun parse(value: String?): LocalDate? {
        val v = value?.trim().orEmpty()
        val parts = v.split('-')
        if (parts.isEmpty() || parts.size > 3) return null
        val year = parts[0].takeIf { it.length == 4 }?.toIntOrNull() ?: return null
        val month = if (parts.size > 1) parts[1].toIntOrNull() ?: return null else 1
        val day = if (parts.size > 2) parts[2].toIntOrNull() ?: return null else 1
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    /** Days since the object was last checked. */
    fun ageDays(tags: Map<String, String>, today: LocalDate): Long =
        ChronoUnit.DAYS.between(parse(tags[KEY]) ?: NEVER, today)

    /**
     * True when the object is due for another look: its last check is [freshFor] ago or more.
     * Months are calendar months: checked on 14 June, it is due again on 14 December.
     */
    fun needsCheck(tags: Map<String, String>, today: LocalDate, freshFor: FreshFor): Boolean {
        val limit = if (PoiKind.isStructure(tags)) STRUCTURE_FRESH_FOR else freshFor
        val checked = parse(tags[KEY]) ?: NEVER
        return !today.isBefore(checked.plus(limit.period))
    }

    /**
     * For how many years nobody has edited [poi] on the server, when that is long enough to be
     * suspicious ([UNTOUCHED_AFTER_DAYS]) and it has not been confirmed since; null otherwise.
     *
     * Any edit counts, not only one to `check_date`: somebody who corrected the opening hours
     * last year has looked at the place. An object edited so long ago cannot carry a younger
     * check date, so "not confirmed since" is about the user: once they tick the POI or save it
     * in the editor it is no longer pointed out, although the upload is still to come. An object
     * the user added has no edit time and is never pointed out.
     */
    fun untouchedYears(poi: Poi, today: LocalDate, freshFor: FreshFor): Int? {
        val edited = editDay(poi.element.timestamp) ?: return null
        val days = ChronoUnit.DAYS.between(edited, today)
        if (days < UNTOUCHED_AFTER_DAYS || !needsCheck(poi.tags, today, freshFor)) return null
        return (days / 365.0).roundToInt()
    }

    /** The day (in UTC) of a server timestamp such as `2019-03-02T10:00:00Z`. */
    private fun editDay(timestamp: String?): LocalDate? =
        timestamp?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** The tags with today's date as `check_date`. */
    fun confirmed(tags: Map<String, String>, today: LocalDate): Map<String, String> =
        LinkedHashMap(tags).apply { put(KEY, format(today)) }

    /**
     * The tags to store when the editor saves [after] over [before]: `check_date` becomes today.
     *
     * Some objects also carry a date for one tag, e.g. `check_date:opening_hours`. Such a date is
     * never added, but one that is already there follows its tag: set to today when the tag was
     * changed, removed when the tag was removed. Left alone it would vouch for a value that is
     * no longer on the object.
     */
    fun saved(before: Map<String, String>, after: Map<String, String>, today: LocalDate): Map<String, String> {
        val result = LinkedHashMap(after)
        for (key in after.keys) {
            if (!isPerTagKey(key)) continue
            val subject = key.removePrefix(PER_TAG_PREFIX)
            if (before[subject] == after[subject]) continue
            if (subject in after) result[key] = format(today) else result.remove(key)
        }
        result[KEY] = format(today)
        return result
    }

    /** True for `check_date` itself and for per-tag dates such as `check_date:opening_hours`. */
    fun isCheckKey(key: String): Boolean = key == KEY || isPerTagKey(key)

    /** The tag a per-tag date is about: `opening_hours` for `check_date:opening_hours`; else null. */
    fun subjectOf(key: String): String? = if (isPerTagKey(key)) key.removePrefix(PER_TAG_PREFIX) else null

    private fun isPerTagKey(key: String) = key.startsWith(PER_TAG_PREFIX) && key.length > PER_TAG_PREFIX.length

    private const val PER_TAG_PREFIX = "$KEY:"
}
