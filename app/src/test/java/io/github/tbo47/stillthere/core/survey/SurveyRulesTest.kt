package io.github.tbo47.stillthere.core.survey

import io.github.tbo47.stillthere.core.osm.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What the survey records and when it scans. */
class SurveyRulesTest {
    private val unknown = Int.MAX_VALUE // how Android writes "not known"

    private fun position(accuracy: Float = 6f, ageMs: Long = 400, lat: Double = 48.8579, lon: Double = 2.353) =
        Position(lat, lon, accuracy, ageMs = ageMs)

    // ---- positions -------------------------------------------------------------------------

    @Test
    fun `a fresh accurate fix gives a scan its position`() {
        assertTrue(SurveyRules.usable(position()))
        assertTrue(SurveyRules.usable(position(accuracy = 50f, ageMs = 5_000)))
    }

    @Test
    fun `a vague fix is not used`() {
        assertFalse(SurveyRules.usable(position(accuracy = 50.5f)))
        assertFalse("no accuracy at all", SurveyRules.usable(position(accuracy = 0f)))
    }

    @Test
    fun `an old fix is not used`() {
        assertFalse(SurveyRules.usable(position(ageMs = 5_001)))
        assertFalse("a fix from the future", SurveyRules.usable(position(ageMs = -1)))
    }

    @Test
    fun `no position written as zero is not used`() {
        assertFalse(SurveyRules.usable(position(lat = 0.0, lon = 0.0)))
        assertFalse(SurveyRules.usable(position(lat = 0.7, lon = -0.9)))
        assertTrue("Greenwich is a real place", SurveyRules.usable(position(lat = 51.4779, lon = 0.0)))
        assertFalse(SurveyRules.usable(position(lat = 91.0)))
    }

    // ---- cells -----------------------------------------------------------------------------

    private fun lte(
        mcc: Int? = 208, mnc: Int? = 1, tac: Int = 3001, ci: Long = 12_345_678, pci: Int = 301,
        rsrp: Int = -95, ta: Int = 4, serving: Boolean = true, ageMs: Long = 200,
    ) = SurveyRules.cell(Radio.LTE, mcc, mnc, tac, ci, pci, rsrp, ta, serving, ageMs)

    @Test
    fun `a complete cell is kept with all it says`() {
        assertEquals(
            CellSeen(Radio.LTE, 208, 1, 3001, 12_345_678, code = 301, signalDbm = -95, timingAdvance = 4, serving = true, ageMs = 200),
            lte(),
        )
    }

    @Test
    fun `a cell without its full identity is dropped`() {
        assertNull("neighbours come without country", lte(mcc = null))
        assertNull(lte(mnc = null))
        assertNull(lte(tac = unknown))
        assertNull(lte(ci = unknown.toLong()))
        assertNull("some phones write 0 for unknown", lte(mcc = 0))
        assertNull(lte(tac = 0))
        assertNull(lte(ci = 0))
        assertNull(lte(ci = -1))
    }

    @Test
    fun `reserved and impossible ids are dropped`() {
        assertNull(lte(tac = 65_534))
        assertNull(lte(ci = 268_435_456))
        assertNull(SurveyRules.cell(Radio.GSM, 208, 1, 120, 65_536, unknown, -80, 1, true, 0))
        // 5G has larger numbers for both.
        val nr = SurveyRules.cell(Radio.NR, 208, 15, 1_000_000, 30_000_000_000, 700, -100, unknown, true, 0)
        assertEquals(1_000_000, nr?.area)
        assertEquals(30_000_000_000, nr?.cell)
    }

    @Test
    fun `details out of range are left out and the cell is kept`() {
        val cell = lte(pci = unknown, rsrp = unknown, ta = unknown)!!
        assertNull(cell.code)
        assertNull(cell.signalDbm)
        assertNull(cell.timingAdvance)
        assertNull("a positive signal is not a signal", lte(rsrp = 20)!!.signalDbm)
    }

    @Test
    fun `timing advance is kept for GSM and LTE only`() {
        assertEquals(3, SurveyRules.cell(Radio.GSM, 208, 1, 120, 4_000, unknown, -80, 3, true, 0)!!.timingAdvance)
        assertNull(SurveyRules.cell(Radio.UMTS, 208, 1, 120, 4_000, 77, -80, 3, true, 0)!!.timingAdvance)
        assertNull(SurveyRules.cell(Radio.NR, 208, 1, 120, 4_000, 77, -80, 3, true, 0)!!.timingAdvance)
    }

    @Test
    fun `GSM has no scrambling code`() {
        assertNull(SurveyRules.cell(Radio.GSM, 208, 1, 120, 4_000, 77, -80, 3, true, 0)!!.code)
        assertEquals(77, SurveyRules.cell(Radio.UMTS, 208, 1, 120, 4_000, 77, -80, 3, true, 0)!!.code)
    }

    @Test
    fun `a measurement the modem repeats from long ago is dropped`() {
        assertNull(lte(ageMs = 10_001))
        assertNull(lte(ageMs = -5))
    }

    @Test
    fun `a cell listed for both SIMs counts once`() {
        val first = lte(serving = true)!!
        val second = lte(serving = false, rsrp = -99)!!
        val other = lte(ci = 999)!!
        assertEquals(listOf(first, other), SurveyRules.distinctCells(listOf(first, second, other)))
    }

    // ---- Wi-Fi -----------------------------------------------------------------------------

    @Test
    fun `an access point is kept with a lower-case address`() {
        assertEquals(
            WifiSeen("a4:2b:b0:12:cd:ef", "Bistro", frequencyMhz = 5180, signalDbm = -61, ageMs = 900),
            SurveyRules.wifi("A4:2B:B0:12:CD:EF", "Bistro", 5180, -61, 900),
        )
    }

    @Test
    fun `hidden networks must not be collected`() {
        assertFalse(SurveyRules.wifiAllowed(null))
        assertFalse(SurveyRules.wifiAllowed(""))
        assertFalse("a name of NUL characters is how some hide", SurveyRules.wifiAllowed("\u0000\u0000\u0000"))
        assertNull(SurveyRules.wifi("a4:2b:b0:12:cd:ef", "", 2412, -60, 0))
    }

    @Test
    fun `networks whose owner opted out must not be collected`() {
        assertFalse(SurveyRules.wifiAllowed("Dupont_nomap"))
        assertFalse(SurveyRules.wifiAllowed("Dupont_NoMap"))
        assertFalse(SurveyRules.wifiAllowed("Dupont_optout"))
        assertFalse("anywhere in the name, as the BeaconDB server reads it", SurveyRules.wifiAllowed("x_nomap_5G"))
        assertTrue(SurveyRules.wifiAllowed("Dupont nomap"))
        assertTrue(SurveyRules.wifiAllowed("Livebox-4F2A"))
    }

    @Test
    fun `an address that is none is dropped`() {
        assertNull(SurveyRules.wifi(null, "Bistro", 2412, -60, 0))
        assertNull(SurveyRules.wifi("00:00:00:00:00:00", "Bistro", 2412, -60, 0))
        assertNull(SurveyRules.wifi("ff:ff:ff:ff:ff:ff", "Bistro", 2412, -60, 0))
        assertNull("what Android shows instead of a real address", SurveyRules.wifi("02:00:00:00:00:00", "Bistro", 2412, -60, 0))
        assertNull(SurveyRules.wifi("a4:2b:b0:12:cd", "Bistro", 2412, -60, 0))
        assertNull(SurveyRules.wifi("any", "Bistro", 2412, -60, 0))
    }

    @Test
    fun `an access point of an earlier scan is dropped`() {
        assertEquals(8_000L, SurveyRules.wifi("a4:2b:b0:12:cd:ef", "Bistro", 2412, -60, 8_000)?.ageMs)
        assertNull(SurveyRules.wifi("a4:2b:b0:12:cd:ef", "Bistro", 2412, -60, 8_001))
    }

    @Test
    fun `a frequency or signal that cannot be is left out`() {
        val ap = SurveyRules.wifi("a4:2b:b0:12:cd:ef", "Bistro", 0, 0, 0)!!
        assertNull(ap.frequencyMhz)
        assertNull(ap.signalDbm)
    }

    @Test
    fun `the same address counts once`() {
        val a = WifiSeen("a4:2b:b0:12:cd:ef", "Bistro")
        val b = WifiSeen("a4:2b:b0:12:cd:f0", "Bistro")
        assertEquals(listOf(a, b), SurveyRules.distinctWifi(listOf(a, a.copy(signalDbm = -70), b)))
    }

    // ---- pacing ----------------------------------------------------------------------------

    private val bhv = LatLon(48.8579, 2.3530)
    /** About 11 m north of [bhv] for every 0.0001. */
    private fun north(steps: Int) = LatLon(bhv.lat + steps * 0.0001, bhv.lon)

    @Test
    fun `the first fix asks for a scan and the first result is kept`() {
        val pacer = ScanPacer(10.0)
        assertTrue(pacer.due(bhv, nowMs = 0, intervalMs = 10_000))
        assertTrue(pacer.moved(bhv))
    }

    @Test
    fun `no scan is asked for before the interval is over`() {
        val pacer = ScanPacer(10.0)
        pacer.asked(1_000)
        assertFalse(pacer.due(bhv, nowMs = 10_999, intervalMs = 10_000))
        assertTrue(pacer.due(bhv, nowMs = 11_000, intervalMs = 10_000))
    }

    @Test
    fun `standing still costs no scans`() {
        val pacer = ScanPacer(10.0)
        pacer.asked(0)
        pacer.kept(bhv)
        assertFalse(pacer.due(bhv, nowMs = 60_000, intervalMs = 10_000))
        assertFalse("5.5 m is not far enough", pacer.due(LatLon(bhv.lat + 0.00005, bhv.lon), 60_000, 10_000))
        assertTrue("11 m is", pacer.due(north(1), 60_000, 10_000))
    }

    @Test
    fun `cells are spaced wider than access points`() {
        val pacer = ScanPacer(SurveyRules.CELL_MIN_DISTANCE_M)
        pacer.kept(bhv)
        assertFalse(pacer.moved(north(3))) // 33 m
        assertTrue(pacer.moved(north(4)))  // 44 m
    }

    @Test
    fun `under Android's limit a Wi-Fi scan is asked for every 31 seconds`() {
        assertEquals(31_000L, SurveyRules.wifiIntervalMs(throttled = true))
        assertEquals(10_000L, SurveyRules.wifiIntervalMs(throttled = false))
        // Four scans in two minutes are allowed: the fifth request comes after the first has left the window.
        assertTrue(4 * SurveyRules.WIFI_INTERVAL_THROTTLED_MS > 120_000)
    }

    // ---- using the app often ---------------------------------------------------------------

    @Test
    fun `a day of use counts once`() {
        val monday = LocalDate.of(2026, 12, 14)
        val first = UseDays().on(monday)
        assertEquals(UseDays(1, "2026-12-14"), first)
        assertEquals(first, first.on(monday))
        assertEquals(UseDays(2, "2026-12-15"), first.on(monday.plusDays(1)))
        assertEquals("a clock set back is no new day", first, first.on(monday.minusDays(3)))
        assertEquals(UseDays(6, "2026-12-14"), UseDays(5, "not a date").on(monday))
    }

    @Test
    fun `nobody is invited to record before the third day of use`() {
        assertEquals(3, SurveyInvite.MIN_DAYS)
        assertFalse("the first start", SurveyInvite.due(daysUsed = 0, wanted = false, decidedOnDay = 0))
        assertFalse(SurveyInvite.due(daysUsed = 1, wanted = false, decidedOnDay = 0))
        assertFalse(SurveyInvite.due(daysUsed = 2, wanted = false, decidedOnDay = 0))
        assertTrue(SurveyInvite.due(daysUsed = 3, wanted = false, decidedOnDay = 0))
        assertTrue("it waits for an answer", SurveyInvite.due(daysUsed = 8, wanted = false, decidedOnDay = 0))
    }

    @Test
    fun `the invitation returns after thirty more days of use`() {
        assertEquals(30, SurveyInvite.REMIND_AFTER_DAYS)
        assertFalse("the day it was answered", SurveyInvite.due(daysUsed = 3, wanted = false, decidedOnDay = 3))
        assertFalse(SurveyInvite.due(daysUsed = 32, wanted = false, decidedOnDay = 3))
        assertTrue(SurveyInvite.due(daysUsed = 33, wanted = false, decidedOnDay = 3))
        assertFalse("and thirty days after that answer", SurveyInvite.due(daysUsed = 62, wanted = false, decidedOnDay = 33))
        assertTrue(SurveyInvite.due(daysUsed = 63, wanted = false, decidedOnDay = 33))
        assertFalse("switched off in the settings on the second day", SurveyInvite.due(daysUsed = 3, wanted = false, decidedOnDay = 2))
    }

    @Test
    fun `nobody who records is invited`() {
        assertFalse(SurveyInvite.due(daysUsed = 3, wanted = true, decidedOnDay = 0))
        assertFalse(SurveyInvite.due(daysUsed = 90, wanted = true, decidedOnDay = 3))
    }

    @Test
    fun `the scan limit is not pointed out right after the invitation`() {
        assertFalse("a yes on the third day", ThrottleHint.due(3, recording = true, throttled = true, shownOnDay = 0, decidedOnDay = 3))
        assertFalse(ThrottleHint.due(5, recording = true, throttled = true, shownOnDay = 0, decidedOnDay = 3))
        assertTrue("three days of use later", ThrottleHint.due(6, recording = true, throttled = true, shownOnDay = 0, decidedOnDay = 3))
        assertFalse("switched on in the settings on the first day", ThrottleHint.due(3, recording = true, throttled = true, shownOnDay = 0, decidedOnDay = 1))
        assertTrue(ThrottleHint.due(4, recording = true, throttled = true, shownOnDay = 0, decidedOnDay = 1))
        assertFalse(
            "a reminder that fell due while nothing was recorded",
            ThrottleHint.due(36, recording = true, throttled = true, shownOnDay = 5, decidedOnDay = 36),
        )
        assertTrue(ThrottleHint.due(39, recording = true, throttled = true, shownOnDay = 5, decidedOnDay = 36))
    }

    @Test
    fun `the scan limit is pointed out after three days of use`() {
        assertFalse(ThrottleHint.due(daysUsed = 2, recording = true, throttled = true, shownOnDay = 0))
        assertTrue(ThrottleHint.due(daysUsed = 3, recording = true, throttled = true, shownOnDay = 0))
        assertTrue("also when the limit only came back later", ThrottleHint.due(40, recording = true, throttled = true, shownOnDay = 0))
    }

    @Test
    fun `it is pointed out again after thirty more days of use`() {
        assertEquals(30, ThrottleHint.REMIND_AFTER_DAYS)
        assertFalse("the same day", ThrottleHint.due(daysUsed = 3, recording = true, throttled = true, shownOnDay = 3))
        assertFalse(ThrottleHint.due(daysUsed = 32, recording = true, throttled = true, shownOnDay = 3))
        assertTrue(ThrottleHint.due(daysUsed = 33, recording = true, throttled = true, shownOnDay = 3))
        assertFalse("and then thirty days after that", ThrottleHint.due(daysUsed = 62, recording = true, throttled = true, shownOnDay = 33))
        assertTrue(ThrottleHint.due(daysUsed = 63, recording = true, throttled = true, shownOnDay = 33))
    }

    @Test
    fun `the scan limit is pointed out only where it matters`() {
        assertFalse("already switched off", ThrottleHint.due(9, recording = true, throttled = false, shownOnDay = 0))
        assertFalse("no networks are recorded", ThrottleHint.due(9, recording = false, throttled = true, shownOnDay = 0))
        assertFalse("switched off since the last time", ThrottleHint.due(90, recording = true, throttled = false, shownOnDay = 3))
        assertFalse(ThrottleHint.due(90, recording = false, throttled = true, shownOnDay = 3))
    }

    // ---- the queue -------------------------------------------------------------------------

    @Test
    fun `cells survive the queue`() {
        val cells = listOf(
            lte()!!,
            SurveyRules.cell(Radio.GSM, 208, 10, 120, 4_000, unknown, unknown, unknown, false, 0)!!,
            SurveyRules.cell(Radio.NR, 208, 15, 1_000_000, 30_000_000_000, 700, -100, unknown, true, 1_500)!!,
        )
        assertEquals(cells, ReportJson.parseCells(ReportJson.cells(cells)))
    }

    @Test
    fun `access points survive the queue`() {
        val wifi = listOf(
            WifiSeen("a4:2b:b0:12:cd:ef", "Café \"Chez Léa\", 2e", 5180, -61, 900),
            WifiSeen("a4:2b:b0:12:cd:f0", "x"),
        )
        assertEquals(wifi, ReportJson.parseWifi(ReportJson.wifi(wifi)))
    }

    @Test
    fun `a damaged queue entry is skipped`() {
        assertEquals(emptyList<CellSeen>(), ReportJson.parseCells("not json"))
        assertEquals(emptyList<CellSeen>(), ReportJson.parseCells("""[{"r":"WIMAX","mcc":1,"mnc":1,"a":1,"c":1}]"""))
        assertEquals(1, ReportJson.parseWifi("""[{"m":"a4:2b:b0:12:cd:ef","n":"ok"},{"n":"no address"}]""").size)
    }
}
