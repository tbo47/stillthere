package io.github.tbo47.stillthere

import io.github.tbo47.stillthere.data.survey.SurveyPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

/** The text of the permanent notification: the networks of the day, and what is being recorded. */
class SurveyNotificationTest {
    private val both = SurveyPrefs(introSeen = true)

    private fun text(prefs: SurveyPrefs, wifiToday: Int?) = SurveyService.notificationText(prefs, wifiToday)

    @Test
    fun `the number of networks seen today comes first`() {
        assertEquals(
            "128 Wi-Fi networks seen today. Recording cell towers and Wi-Fi networks along the way.",
            text(both, 128),
        )
        assertEquals(
            "1 Wi-Fi network seen today. Recording Wi-Fi networks along the way.",
            text(both.copy(cells = false), 1),
        )
    }

    @Test
    fun `after midnight it says zero`() {
        assertEquals(
            "0 Wi-Fi networks seen today. Recording cell towers and Wi-Fi networks along the way.",
            text(both, 0),
        )
    }

    @Test
    fun `no number before it has been read, nor while Wi-Fi networks are not recorded`() {
        assertEquals("Recording cell towers and Wi-Fi networks along the way.", text(both, null))
        assertEquals("Recording cell towers along the way.", text(both.copy(wifi = false), 128))
        assertEquals("So that your position is exact when you look again.", text(both.copy(wifi = false, cells = false), 128))
    }
}
