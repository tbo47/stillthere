package io.github.tbo47.stillthere.core.survey

import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import kotlin.math.abs

/**
 * What the background survey records, and when it scans. The scheme is Network Survey's
 * (`DbUploadStore`, `WifiOptOut` in its source): a scan is kept only with an accurate position,
 * and only after the phone has moved on since the last one that was kept. The numbers that
 * differ from Network Survey's are marked.
 */
object SurveyRules {
    /**
     * A scan is only worth as much as its position. Network Survey accepts 100 m; this app
     * takes positions from the satellites alone, where 50 m is already a bad fix.
     */
    const val ACCURACY_LIMIT_M = 50f

    /** A fix older than this says where the phone was, not where it is (satellite fixes come every second). */
    const val MAX_FIX_AGE_MS = 5_000L

    /** Cell towers reach far: one report every 35 m is plenty (Network Survey's distance). */
    const val CELL_MIN_DISTANCE_M = 35.0

    /**
     * Access points reach a few dozen metres, and the survey is done on foot, so they are
     * recorded more densely than Network Survey does (35 m).
     */
    const val WIFI_MIN_DISTANCE_M = 10.0

    /** The modem is not asked more often than this (Network Survey's cellular scan interval). */
    const val CELL_INTERVAL_MS = 5_000L

    /** Between two Wi-Fi scans when Android does not limit them. */
    const val WIFI_INTERVAL_MS = 10_000L

    /**
     * Between two Wi-Fi scans when Android limits them, which is the normal case: an app gets
     * four scans in two minutes and is refused every further one until the two minutes are over.
     * A little more than 30 s, so that the fifth request never falls inside the window of the first.
     */
    const val WIFI_INTERVAL_THROTTLED_MS = 31_000L

    /**
     * The list of access points Android hands out also holds those of earlier scans. One heard
     * longer ago than this was heard somewhere else.
     */
    const val MAX_WIFI_AGE_MS = 8_000L

    /** The modem repeats its last measurement when asked too soon; older than this it is not used. */
    const val MAX_CELL_AGE_MS = 10_000L

    /** Whether a satellite fix may give a scan its position. */
    fun usable(position: Position): Boolean =
        position.accuracyM > 0f && position.accuracyM <= ACCURACY_LIMIT_M &&
            position.ageMs in 0..MAX_FIX_AGE_MS &&
            position.lat in -90.0..90.0 && position.lon in -180.0..180.0 &&
            // "No position" is often written 0, 0; BeaconDB drops everything this close to it too.
            !(abs(position.lat) <= 1.0 && abs(position.lon) <= 1.0)

    // ---- cells -----------------------------------------------------------------------------

    private const val MAX_16_BIT_AREA = 65_533 // 0, 0xFFFE and 0xFFFF are reserved
    private const val MAX_24_BIT_AREA = 16_777_213
    private const val MAX_28_BIT_CELL = 268_435_455L
    private const val MAX_36_BIT_CELL = 68_719_476_735L

    /**
     * A cell as the phone reports it, or null when it cannot be told from every other cell in
     * the world: without country, network, area and its own id a cell is of no use to a database,
     * and that is how neighbouring cells usually come. Android writes "unknown" as the largest
     * number there is (and some phones as 0 or -1), which the ranges below also catch. Details
     * that are out of range are dropped, the cell is kept.
     */
    fun cell(
        radio: Radio,
        mcc: Int?,
        mnc: Int?,
        area: Int,
        cell: Long,
        code: Int,
        signalDbm: Int,
        timingAdvance: Int,
        serving: Boolean,
        ageMs: Long,
    ): CellSeen? {
        if (mcc == null || mcc !in 1..999 || mnc == null || mnc !in 0..999) return null
        val maxArea = if (radio == Radio.NR) MAX_24_BIT_AREA else MAX_16_BIT_AREA
        val maxCell = when (radio) {
            Radio.GSM -> 65_535L
            Radio.UMTS, Radio.LTE -> MAX_28_BIT_CELL
            Radio.NR -> MAX_36_BIT_CELL
        }
        if (area !in 1..maxArea || cell !in 1..maxCell) return null
        if (ageMs !in 0..MAX_CELL_AGE_MS) return null
        val codes = when (radio) {
            Radio.GSM -> IntRange.EMPTY
            Radio.UMTS -> 0..511
            Radio.LTE -> 0..503
            Radio.NR -> 0..1007
        }
        val signals = when (radio) {
            Radio.GSM -> -113..-51
            Radio.UMTS -> -121..-25
            Radio.LTE -> -140..-43
            Radio.NR -> -156..-31
        }
        // OpenCelliD defines the timing advance for GSM and LTE only.
        val advances = when (radio) {
            Radio.GSM -> 0..219
            Radio.LTE -> 0..1282
            else -> IntRange.EMPTY
        }
        return CellSeen(
            radio = radio, mcc = mcc, mnc = mnc, area = area, cell = cell,
            code = code.takeIf { it in codes },
            signalDbm = signalDbm.takeIf { it in signals },
            timingAdvance = timingAdvance.takeIf { it in advances },
            serving = serving,
            ageMs = ageMs,
        )
    }

    /** The same cell can be listed once per SIM: the first mention is kept. */
    fun distinctCells(cells: List<CellSeen>): List<CellSeen> =
        cells.distinctBy { listOf(it.radio, it.mcc, it.mnc, it.area, it.cell) }

    // ---- Wi-Fi -----------------------------------------------------------------------------

    private val MAC = Regex("([0-9a-f]{2}:){5}[0-9a-f]{2}")

    /** Addresses that stand for "none": all zero, broadcast, and the one Android shows instead of a real one. */
    private val NO_MAC = setOf("00:00:00:00:00:00", "ff:ff:ff:ff:ff:ff", "02:00:00:00:00:00")

    /** The name ending by which the owner of an access point asks location services to leave it out. */
    const val NOMAP = "_nomap"

    /** A second marker with the same meaning, which BeaconDB honours as well. */
    const val OPTOUT = "_optout"

    /**
     * Whether an access point with this name may be collected. Hidden networks (no name, or only
     * NUL characters) and networks whose owner opted out must not be. The specification names
     * the ending `_nomap`; like Network Survey and the BeaconDB server this looks for both
     * markers anywhere in the name, in any case: leaving out a few more costs nothing.
     */
    fun wifiAllowed(ssid: String?): Boolean {
        if (ssid == null || ssid.all { it == '\u0000' }) return false
        val lower = ssid.lowercase()
        return NOMAP !in lower && OPTOUT !in lower
    }

    /** An access point as the phone reports it, or null when it must not or cannot be recorded. */
    fun wifi(bssid: String?, ssid: String?, frequencyMhz: Int, signalDbm: Int, ageMs: Long): WifiSeen? {
        if (!wifiAllowed(ssid)) return null
        val mac = bssid?.trim()?.lowercase() ?: return null
        if (!MAC.matches(mac) || mac in NO_MAC) return null
        if (ageMs !in 0..MAX_WIFI_AGE_MS) return null
        return WifiSeen(
            mac = mac,
            ssid = ssid!!,
            frequencyMhz = frequencyMhz.takeIf { it in 2_400..7_200 },
            signalDbm = signalDbm.takeIf { it in -150..-1 },
            ageMs = ageMs,
        )
    }

    fun distinctWifi(wifi: List<WifiSeen>): List<WifiSeen> = wifi.distinctBy { it.mac }

    /** How long to wait between two Wi-Fi scans. */
    fun wifiIntervalMs(throttled: Boolean): Long = if (throttled) WIFI_INTERVAL_THROTTLED_MS else WIFI_INTERVAL_MS
}

/**
 * Decides, for one kind of scan, when to ask for the next one and whether its result is kept:
 * only after the phone has moved [minDistanceM] from where the last kept scan was taken, and
 * not more often than the interval allows. Standing still therefore costs no scans at all.
 */
class ScanPacer(private val minDistanceM: Double) {
    private var keptAt: LatLon? = null
    private var askedMs: Long? = null

    /** True when the phone is far enough from the last kept scan (or none was kept yet). */
    fun moved(at: LatLon): Boolean = keptAt?.let { Geo.distanceMeters(it, at) >= minDistanceM } ?: true

    /** True when a scan should be asked for now; [nowMs] on any clock that only moves forward. */
    fun due(at: LatLon, nowMs: Long, intervalMs: Long): Boolean =
        moved(at) && (askedMs?.let { nowMs - it >= intervalMs } ?: true)

    fun asked(nowMs: Long) {
        askedMs = nowMs
    }

    fun kept(at: LatLon) {
        keptAt = at
    }
}
