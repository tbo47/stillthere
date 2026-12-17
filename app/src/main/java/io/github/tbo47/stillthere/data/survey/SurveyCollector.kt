package io.github.tbo47.stillthere.data.survey

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.survey.CellSeen
import io.github.tbo47.stillthere.core.survey.Position
import io.github.tbo47.stillthere.core.survey.Radio
import io.github.tbo47.stillthere.core.survey.Report
import io.github.tbo47.stillthere.core.survey.ScanPacer
import io.github.tbo47.stillthere.core.survey.SurveyRules
import io.github.tbo47.stillthere.core.survey.WifiSeen

/**
 * Listens for cell towers and Wi-Fi networks between [start] and [stop], and hands every scan
 * worth keeping to [onReport].
 *
 * Nothing here runs on a timer. Each satellite fix is the occasion to ask for a scan, if the
 * phone has moved on since the last scan that was kept ([ScanPacer]); the answer gets the
 * position the phone has when it arrives. So without a good fix – indoors, say – nothing is
 * scanned and nothing recorded, and standing still costs nothing. Where the last kept scan was
 * taken is remembered over a [stop]: looking at the phone again on the same spot records nothing.
 *
 * Everything is called on the main thread: [onFix] by the controller, the answers by the system.
 */
class SurveyCollector(private val context: Context, private val onReport: (Report) -> Unit) {
    private val wifiManager: WifiManager? = context.getSystemService(WifiManager::class.java)

    /** Null on a device without a mobile radio (a Wi-Fi tablet). */
    private val telephony: TelephonyManager? =
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)) {
            context.getSystemService(TelephonyManager::class.java)
        } else {
            null
        }

    private var wifiOn = false
    private var cellsOn = false

    private val wifiPacer = ScanPacer(SurveyRules.WIFI_MIN_DISTANCE_M)
    private val cellPacer = ScanPacer(SurveyRules.CELL_MIN_DISTANCE_M)
    private var fix: Location? = null

    /** Android announces every finished Wi-Fi scan, whoever asked for it. */
    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // false: the scan failed and the list is still the previous one.
            if (intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)) onWifiResults()
        }
    }

    private val cellCallback = object : TelephonyManager.CellInfoCallback() {
        override fun onCellInfo(cells: MutableList<CellInfo>) = onCells(cells)
    }

    /** Begins to listen, for [wifi] networks, [cells] or both. Every start is followed by a [stop]. */
    fun start(wifi: Boolean, cells: Boolean) {
        context.registerReceiver(scanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        wifiOn = wifi
        cellsOn = cells
    }

    /** From here on nothing is recorded, not even the answer to a scan that was still asked for. */
    fun stop() {
        context.unregisterReceiver(scanReceiver)
        wifiOn = false
        cellsOn = false
    }

    /** Whether Android limits how often this app may scan for Wi-Fi networks. */
    val wifiThrottled: Boolean
        get() = try {
            wifiManager?.isScanThrottleEnabled ?: true
        } catch (_: SecurityException) {
            true
        }

    /** A fix of the satellite receiver: remembered for the answers, and the moment to ask. */
    @SuppressLint("MissingPermission") // there is no fix without the precise location; a refusal is caught
    fun onFix(location: Location) {
        // A position somebody made up would put real towers in the wrong place.
        if (location.isMock) return
        fix = location
        val at = currentPosition()?.let { LatLon(it.lat, it.lon) } ?: return
        val now = SystemClock.elapsedRealtime()
        try {
            if (wifiOn && wifiManager != null && wifiPacer.due(at, now, SurveyRules.wifiIntervalMs(wifiThrottled))) {
                wifiPacer.asked(now)
                // Deprecated for years and still the only way to ask. A refusal (false) is
                // Android's limit at work; the next fix after the interval asks again.
                @Suppress("DEPRECATION")
                wifiManager.startScan()
            }
            if (cellsOn && telephony != null && cellPacer.due(at, now, SurveyRules.CELL_INTERVAL_MS)) {
                cellPacer.asked(now)
                telephony.requestCellInfoUpdate(context.mainExecutor, cellCallback)
            }
        } catch (_: SecurityException) {
            // The permission was taken away this very moment.
        } catch (_: UnsupportedOperationException) {
            // No mobile radio after all.
        }
    }

    /** The position for a scan that has just arrived, or null when the last fix is too old or too vague. */
    private fun currentPosition(): Position? {
        val fix = fix ?: return null
        val rounded = Geo.rounded(LatLon(fix.latitude, fix.longitude))
        val position = Position(
            lat = rounded.lat,
            lon = rounded.lon,
            accuracyM = if (fix.hasAccuracy()) fix.accuracy else 0f,
            altitudeM = if (fix.hasAltitude()) Math.round(fix.altitude * 10) / 10.0 else null,
            speedMps = if (fix.hasSpeed()) fix.speed else null,
            headingDeg = if (fix.hasBearing()) fix.bearing else null,
            ageMs = (SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos) / 1_000_000,
        )
        return position.takeIf(SurveyRules::usable)
    }

    @SuppressLint("MissingPermission")
    private fun onWifiResults() {
        if (!wifiOn || wifiManager == null) return
        val position = currentPosition() ?: return
        val at = LatLon(position.lat, position.lon)
        if (!wifiPacer.moved(at)) return
        val now = SystemClock.elapsedRealtime()
        val results = try {
            wifiManager.scanResults.orEmpty()
        } catch (_: SecurityException) {
            return
        }
        val seen = SurveyRules.distinctWifi(results.mapNotNull { wifi(it, now) })
        if (seen.isEmpty()) return
        wifiPacer.kept(at)
        onReport(Report(timeMs = System.currentTimeMillis(), position = position, wifi = seen))
    }

    private fun wifi(result: ScanResult, nowMs: Long): WifiSeen? {
        // The name as bytes: read as text they keep the opt-out markers readable whatever the encoding.
        val name = result.wifiSsid?.bytes?.takeIf { it.isNotEmpty() }?.let { String(it, Charsets.UTF_8) }
        // ScanResult.timestamp: microseconds since boot when the access point was last heard.
        return SurveyRules.wifi(result.BSSID, name, result.frequency, result.level, nowMs - result.timestamp / 1000)
    }

    private fun onCells(cells: List<CellInfo>) {
        if (!cellsOn) return
        val position = currentPosition() ?: return
        val at = LatLon(position.lat, position.lon)
        if (!cellPacer.moved(at)) return
        val now = SystemClock.elapsedRealtime()
        val seen = SurveyRules.distinctCells(cells.mapNotNull { cell(it, now) })
        if (seen.isEmpty()) return
        cellPacer.kept(at)
        onReport(Report(timeMs = System.currentTimeMillis(), position = position, cells = seen))
    }

    /** CDMA and TD-SCDMA cells are left out: neither database takes them from this format. */
    private fun cell(info: CellInfo, nowMs: Long): CellSeen? {
        val age = nowMs - info.timestampMillis
        val serving = info.isRegistered
        val none = CellInfo.UNAVAILABLE
        return when (info) {
            is CellInfoGsm -> info.cellIdentity.let { id ->
                val signal = info.cellSignalStrength
                SurveyRules.cell(
                    Radio.GSM, id.mccString?.toIntOrNull(), id.mncString?.toIntOrNull(), id.lac, id.cid.toLong(),
                    none, signal.dbm, signal.timingAdvance, serving, age,
                )
            }
            is CellInfoWcdma -> info.cellIdentity.let { id ->
                SurveyRules.cell(
                    Radio.UMTS, id.mccString?.toIntOrNull(), id.mncString?.toIntOrNull(), id.lac, id.cid.toLong(),
                    id.psc, info.cellSignalStrength.dbm, none, serving, age,
                )
            }
            is CellInfoLte -> info.cellIdentity.let { id ->
                val signal = info.cellSignalStrength
                SurveyRules.cell(
                    Radio.LTE, id.mccString?.toIntOrNull(), id.mncString?.toIntOrNull(), id.tac, id.ci.toLong(),
                    id.pci, signal.rsrp, signal.timingAdvance, serving, age,
                )
            }
            is CellInfoNr -> (info.cellIdentity as? CellIdentityNr)?.let { id ->
                val rsrp = (info.cellSignalStrength as? CellSignalStrengthNr)?.ssRsrp ?: none
                SurveyRules.cell(
                    Radio.NR, id.mccString?.toIntOrNull(), id.mncString?.toIntOrNull(), id.tac, id.nci,
                    id.pci, rsrp, none, serving, age,
                )
            }
            else -> null
        }
    }
}
