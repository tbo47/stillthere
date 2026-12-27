package io.github.tbo47.stillthere.core.survey

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * On how many different days the app has been used. It is counted to recognise somebody who
 * uses the app often, see [SurveyInvite] and [ThrottleHint].
 */
data class UseDays(val count: Int = 0, val lastDay: String? = null) {
    /** The count after the app was used on [today]: one more when that is a new day. */
    fun on(today: LocalDate): UseDays {
        val last = try {
            lastDay?.let(LocalDate::parse)
        } catch (_: DateTimeParseException) {
            null
        }
        // A clock that was set back does not count as a new day.
        return if (last != null && !today.isAfter(last)) this else UseDays(count + 1, today.toString())
    }
}

/**
 * When the app invites the user to switch the recording of cell towers and Wi-Fi networks on.
 * Nothing is recorded, and nothing is asked, when the app is first started. The invitation is
 * kept for those who use the app often, and comes back, rarely, for as long as nothing is
 * recorded.
 */
object SurveyInvite {
    /** "Often": the app was used on this many different days. */
    const val MIN_DAYS = 3

    /** Once answered, the invitation returns when the app has been used on this many more days. */
    const val REMIND_AFTER_DAYS = 30

    /**
     * @param daysUsed     see [UseDays]
     * @param wanted       something is recorded already, or would be but for a pause
     * @param decidedOnDay what [daysUsed] was when the user last said what is to be recorded, by
     *                     answering the invitation or in the settings; 0 when they never did
     */
    fun due(daysUsed: Int, wanted: Boolean, decidedOnDay: Int): Boolean =
        !wanted && if (decidedOnDay <= 0) daysUsed >= MIN_DAYS else daysUsed - decidedOnDay >= REMIND_AFTER_DAYS
}

/**
 * When the app suggests switching off Android's limit on Wi-Fi scans. The switch is in the
 * developer options, which most people have never opened, so the suggestion is kept for those
 * who use the app often enough to gain from it. It comes back, rarely, for as long as the
 * limit is on.
 */
object ThrottleHint {
    /**
     * "Often": the app was used on this many different days. As many days of use also lie
     * between the user saying what is to be recorded and this suggestion: somebody who has just
     * answered [SurveyInvite] is not asked the next thing right away.
     */
    const val MIN_DAYS = 3

    /** Once shown, the suggestion returns when the app has been used on this many more days. */
    const val REMIND_AFTER_DAYS = 30

    /**
     * @param daysUsed     see [UseDays]
     * @param recording    Wi-Fi networks are being recorded: otherwise the limit does not matter
     * @param throttled    Android limits Wi-Fi scans on this phone right now
     * @param shownOnDay   what [daysUsed] was when the suggestion was last shown; 0 when it never was
     * @param decidedOnDay what [daysUsed] was when the user last said what is to be recorded, see
     *                     [SurveyInvite.due]; 0 when they never did
     */
    fun due(daysUsed: Int, recording: Boolean, throttled: Boolean, shownOnDay: Int, decidedOnDay: Int = 0): Boolean =
        recording && throttled && daysUsed - decidedOnDay >= MIN_DAYS &&
            if (shownOnDay <= 0) daysUsed >= MIN_DAYS else daysUsed - shownOnDay >= REMIND_AFTER_DAYS
}
