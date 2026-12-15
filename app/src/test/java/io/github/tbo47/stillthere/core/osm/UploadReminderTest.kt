package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadReminderTest {

    private val now = 1_797_000_000_000L
    private val minute = 60_000L

    private fun due(pending: Int, waitedMs: Long) = UploadReminder.due(pending, now - waitedMs, now)

    @Test
    fun moreThanFiftyPendingEditsAreSuggestedHoweverYoung() {
        assertFalse(due(pending = 50, waitedMs = minute))
        assertTrue(due(pending = 51, waitedMs = minute))
    }

    @Test
    fun aSingleEditIsSuggestedOnceItIsOlderThanTwoHours() {
        assertFalse(due(pending = 1, waitedMs = 119 * minute))
        assertFalse("two hours exactly is not older", due(pending = 1, waitedMs = 120 * minute))
        assertTrue(due(pending = 1, waitedMs = 120 * minute + 1))
    }

    @Test
    fun nothingPendingNothingSuggested() {
        assertFalse(UploadReminder.due(0, null, now))
        // The count and the age are read one after the other: an upload may end in between.
        assertFalse(due(pending = 0, waitedMs = 300 * minute))
        assertFalse(UploadReminder.due(3, null, now))
    }

    @Test
    fun aClockThatWasSetBackSuggestsNothing() {
        assertFalse(due(pending = 1, waitedMs = -300 * minute))
        assertTrue(due(pending = 51, waitedMs = -300 * minute))
    }
}
