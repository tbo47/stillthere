package io.github.tbo47.stillthere.core.survey

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * The body of a "geosubmit" request, the format BeaconDB takes over from Mozilla's location
 * service (Ichnaea, `api/geosubmit2`): `{"items": [report, ...]}`.
 *
 * A report is one scan: a time, a position, and everything heard there. Network Survey sends
 * every tower and every access point as a report of its own; here those of one scan stay
 * together, as the format intends, which says the same in fewer bytes.
 *
 * What the BeaconDB server reads was checked in its source (`src/submission/report.rs`, December
 * 2026): whole numbers for the signal and the ages, lower-case radio types, and nothing else
 * than the fields written here. It ignores the fields it does not know (`serving`,
 * `timingAdvance`, `frequency`, `source`), which are in the Ichnaea format.
 */
object Geosubmit {
    /** All ages count back from the report's `timestamp`, in milliseconds. */
    fun body(reports: List<Report>): String =
        buildJsonObject { put("items", buildJsonArray { for (report in reports) add(item(report)) }) }.toString()

    fun item(report: Report): JsonObject = buildJsonObject {
        put("timestamp", JsonPrimitive(report.timeMs))
        put("position", buildJsonObject {
            val p = report.position
            put("latitude", JsonPrimitive(p.lat))
            put("longitude", JsonPrimitive(p.lon))
            put("accuracy", JsonPrimitive(p.accuracyM))
            p.altitudeM?.let { put("altitude", JsonPrimitive(it)) }
            p.speedMps?.let { put("speed", JsonPrimitive(it)) }
            p.headingDeg?.let { put("heading", JsonPrimitive(it)) }
            put("age", JsonPrimitive(age(p.ageMs)))
            // Only satellite fixes are ever recorded.
            put("source", JsonPrimitive("gps"))
        })
        if (report.cells.isNotEmpty()) {
            put("cellTowers", buildJsonArray {
                for (c in report.cells) add(buildJsonObject {
                    put("radioType", JsonPrimitive(c.radio.geosubmit))
                    put("mobileCountryCode", JsonPrimitive(c.mcc))
                    put("mobileNetworkCode", JsonPrimitive(c.mnc))
                    put("locationAreaCode", JsonPrimitive(c.area))
                    put("cellId", JsonPrimitive(c.cell))
                    c.code?.let { put("primaryScramblingCode", JsonPrimitive(it)) }
                    c.signalDbm?.let { put("signalStrength", JsonPrimitive(it)) }
                    c.timingAdvance?.let { put("timingAdvance", JsonPrimitive(it)) }
                    put("serving", JsonPrimitive(if (c.serving) 1 else 0))
                    put("age", JsonPrimitive(age(c.ageMs)))
                })
            })
        }
        // Checked again although nothing else is ever stored: this is the last place before it leaves.
        val wifi = report.wifi.filter { SurveyRules.wifiAllowed(it.ssid) }
        if (wifi.isNotEmpty()) {
            put("wifiAccessPoints", buildJsonArray {
                for (w in wifi) add(buildJsonObject {
                    put("macAddress", JsonPrimitive(w.mac))
                    put("ssid", JsonPrimitive(w.ssid))
                    w.frequencyMhz?.let { put("frequency", JsonPrimitive(it)) }
                    w.signalDbm?.let { put("signalStrength", JsonPrimitive(it)) }
                    put("age", JsonPrimitive(age(w.ageMs)))
                })
            })
        }
    }

    /** True when a report holds nothing BeaconDB may get, so that it need not be sent at all. */
    fun isEmpty(report: Report): Boolean = report.cells.isEmpty() && report.wifi.none { SurveyRules.wifiAllowed(it.ssid) }

    /** The server reads ages as 32-bit numbers. */
    private fun age(ms: Long): Int = ms.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
}
