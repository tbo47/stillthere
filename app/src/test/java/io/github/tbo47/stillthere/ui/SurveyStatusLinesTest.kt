package io.github.tbo47.stillthere.ui

import io.github.tbo47.stillthere.core.survey.SendOutcome
import io.github.tbo47.stillthere.core.survey.SurveyInvite
import io.github.tbo47.stillthere.core.survey.UseDays
import io.github.tbo47.stillthere.data.survey.SurveyPrefs
import io.github.tbo47.stillthere.data.survey.SurveyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The defaults of the survey, the answers to its invitation, what an older version leaves behind,
 * and what the menu and the "Cell towers and Wi-Fi" dialog say about how it is going.
 */
class SurveyStatusLinesTest {
    /** Somebody who has switched the recording on. */
    private val prefs = SurveyPrefs(wifi = true, cells = true)

    private fun lines(
        prefs: SurveyPrefs = this.prefs,
        status: SurveyStatus = SurveyStatus(),
        emulator: Boolean = false,
        onWifi: Boolean = false,
    ) = statusLines(prefs, status, emulator, onWifi)

    @Test
    fun `nothing is recorded from the start`() {
        val fresh = SurveyPrefs()
        assertFalse(fresh.wifi)
        assertFalse(fresh.cells)
        assertFalse(fresh.wanted)
        assertFalse(fresh.recording)
        assertFalse(fresh.paused)
        assertFalse(fresh.wifiOnly)
        assertEquals("", fresh.token)
        assertEquals("the user has not been asked and has not said anything", 0, fresh.decidedDay)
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
    fun `a yes to the invitation switches both kinds on`() {
        val asked = SurveyPrefs(useDays = UseDays(3, "2026-12-26"))
        val yes = asked.invited(accept = true)
        assertTrue(yes.wifi && yes.cells && yes.recording)
        assertEquals("the day of the answer is kept", 3, yes.decidedDay)
    }

    @Test
    fun `a no to the invitation changes nothing but the day it was given`() {
        val asked = SurveyPrefs(useDays = UseDays(3, "2026-12-26"))
        assertEquals(asked.copy(decidedDay = 3), asked.invited(accept = false))
        assertFalse(asked.invited(accept = false).wanted)
    }

    @Test
    fun `a switch of the settings counts as an answer`() {
        val on = SurveyPrefs(useDays = UseDays(7, "2026-12-26")).copy(cells = true).decided()
        assertEquals(7, on.decidedDay)
        assertEquals("before the first day of use was counted", 1, SurveyPrefs().decided().decidedDay)
    }

    // What an installation of version 0.3 or earlier had stored, which asked at the first start
    // with recording on unless the user said no.

    @Test
    fun `an old installation that never answered the first question records nothing`() {
        val old = SurveyPrefs(wifi = true, cells = true, useDays = UseDays(1, "2026-12-20"))
        val kept = old.afterQuestionAtFirstStart(answered = false)
        assertFalse(kept.wanted)
        assertEquals("and is invited like anybody else", 0, kept.decidedDay)
    }

    @Test
    fun `an old installation that said yes goes on recording`() {
        val old = SurveyPrefs(wifi = true, cells = false, token = "t", sent = 40, useDays = UseDays(9, "2026-12-20"))
        assertEquals(old, old.afterQuestionAtFirstStart(answered = true))
    }

    @Test
    fun `an old installation that said no is not invited right away`() {
        val old = SurveyPrefs(wifi = false, cells = false, useDays = UseDays(9, "2026-12-20"))
        val kept = old.afterQuestionAtFirstStart(answered = true)
        assertFalse(kept.wanted)
        assertEquals(9, kept.decidedDay)
        assertFalse(SurveyInvite.due(daysUsed = 10, wanted = kept.wanted, decidedOnDay = kept.decidedDay))
        assertTrue(SurveyInvite.due(daysUsed = 39, wanted = kept.wanted, decidedOnDay = kept.decidedDay))
    }

    @Test
    fun `the menu says what is recorded, or that nothing is`() {
        assertEquals(
            "Off. Switched on, the app records cell towers and Wi-Fi networks along the way, for BeaconDB and OpenCelliD.",
            surveyMenuLine(SurveyPrefs()),
        )
        assertEquals("Recording cell towers and Wi-Fi networks along the way, for BeaconDB and OpenCelliD.", surveyMenuLine(prefs))
        assertEquals("Recording cell towers along the way, for BeaconDB and OpenCelliD.", surveyMenuLine(prefs.copy(wifi = false)))
        assertEquals("Wi-Fi networks go to BeaconDB alone", "Recording Wi-Fi networks along the way, for BeaconDB.", surveyMenuLine(prefs.copy(cells = false)))
        assertEquals("a pause does not change it", surveyMenuLine(prefs), surveyMenuLine(prefs.copy(paused = true)))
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
