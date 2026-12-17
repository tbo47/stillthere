package io.github.tbo47.stillthere.ui

import io.github.tbo47.stillthere.core.survey.SendOutcome
import io.github.tbo47.stillthere.data.survey.SurveyPrefs
import io.github.tbo47.stillthere.data.survey.SurveyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The defaults of the survey, and what the "Cell towers and Wi-Fi" dialog says about how it is going. */
class SurveyStatusLinesTest {
    private val prefs = SurveyPrefs(introSeen = true)

    private fun lines(
        prefs: SurveyPrefs = this.prefs,
        status: SurveyStatus = SurveyStatus(),
        emulator: Boolean = false,
        onWifi: Boolean = false,
    ) = statusLines(prefs, status, emulator, onWifi)

    @Test
    fun `recording is wanted from the start, over any connection, without a token`() {
        val fresh = SurveyPrefs()
        assertTrue(fresh.wifi)
        assertTrue(fresh.cells)
        assertTrue(fresh.wanted)
        assertFalse(fresh.paused)
        assertFalse(fresh.wifiOnly)
        assertEquals("", fresh.token)
        assertFalse("but nothing is recorded before the explanation is answered", fresh.recording)
    }

    @Test
    fun `a pause stops the recording and keeps what is wanted`() {
        assertTrue(prefs.recording)
        val paused = prefs.copy(paused = true)
        assertFalse(paused.recording)
        assertTrue(paused.wanted)
        assertEquals(prefs, paused.copy(paused = false))
        assertFalse("with both kinds off there is nothing to record", prefs.copy(wifi = false, cells = false).recording)
    }

    @Test
    fun `the question at the first start, left as it stands, means yes`() {
        val fresh = SurveyPrefs()
        val answered = fresh.introAnswered(send = fresh.wanted)
        assertEquals(fresh.copy(introSeen = true), answered)
        assertTrue(answered.wifi && answered.cells && answered.recording)
    }

    @Test
    fun `a no at the first start records nothing`() {
        val answered = SurveyPrefs().introAnswered(send = false)
        assertTrue(answered.introSeen)
        assertFalse(answered.wanted)
        assertFalse(answered.recording)
    }

    @Test
    fun `a yes keeps what the settings said before, unless that was nothing`() {
        val cellsOnly = SurveyPrefs(wifi = false).introAnswered(send = true)
        assertFalse(cellsOnly.wifi)
        assertTrue(cellsOnly.cells)
        val nothing = SurveyPrefs(wifi = false, cells = false).introAnswered(send = true)
        assertTrue(nothing.wifi && nothing.cells)
    }

    @Test
    fun `nothing is said before anything was recorded`() {
        assertEquals(emptyList<StatusLine>(), lines())
    }

    @Test
    fun `what waits and what was sent`() {
        assertEquals(listOf(StatusLine("1 scan waiting to be sent, 0 sent so far.")), lines(status = SurveyStatus(waiting = 1)))
        assertEquals(listOf(StatusLine("0 scans waiting to be sent, 12 sent so far.")), lines(prefs.copy(sent = 12)))
    }

    @Test
    fun `the networks of the day come first`() {
        assertEquals(
            listOf(StatusLine("128 Wi-Fi networks seen today."), StatusLine("3 scans waiting to be sent, 12 sent so far.")),
            lines(prefs.copy(sent = 12), SurveyStatus(waiting = 3, wifiToday = 128)),
        )
        assertEquals(listOf(StatusLine("1 Wi-Fi network seen today.")), lines(status = SurveyStatus(wifiToday = 1)))
    }

    @Test
    fun `with Wi-Fi only the scans are said to wait for Wi-Fi`() {
        val wifiOnly = prefs.copy(wifiOnly = true)
        val waiting = SurveyStatus(waiting = 7)
        assertEquals(
            listOf(
                StatusLine("7 scans waiting to be sent, 0 sent so far."),
                StatusLine("The phone is not on Wi-Fi: they wait until it is."),
            ),
            lines(wifiOnly, waiting, onWifi = false),
        )
        assertEquals("on Wi-Fi they are about to go", 1, lines(wifiOnly, waiting, onWifi = true).size)
        assertEquals("without the option the mobile network will do", 1, lines(prefs, waiting, onWifi = false).size)
        assertEquals("nothing waits", emptyList<StatusLine>(), lines(wifiOnly, onWifi = false))
    }

    @Test
    fun `a refused token is a problem, a server out of reach is not`() {
        val refused = lines(prefs.copy(token = "x"), SurveyStatus(waiting = 2, openCellId = SendOutcome.REFUSED_TOKEN), onWifi = true)
        assertEquals(
            StatusLine("OpenCelliD does not accept this access token. Cell towers wait until it is corrected.", problem = true),
            refused.last(),
        )
        val down = lines(status = SurveyStatus(waiting = 2, beaconDb = SendOutcome.NO_CONNECTION), onWifi = true)
        assertEquals(StatusLine("BeaconDB could not be reached last time. The app tries again."), down.last())
        assertEquals("a success leaves nothing to say", 1, lines(status = SurveyStatus(waiting = 2, beaconDb = SendOutcome.SENT)).size)
    }

    @Test
    fun `an emulator says that it sends nothing`() {
        val text = lines(status = SurveyStatus(waiting = 3), emulator = true).map { it.text }
        assertEquals(
            listOf(
                "3 scans waiting to be sent, 0 sent so far.",
                "This is an emulator. Its cell tower and its Wi-Fi network are not real, so nothing is sent from it.",
            ),
            text,
        )
    }
}
