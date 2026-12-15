package io.github.tbo47.stillthere.core.survey

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Where the phone was when something was heard: a satellite fix.
 *
 * @property ageMs how old the fix was when the scan was read
 */
data class Position(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val altitudeM: Double? = null,
    val speedMps: Float? = null,
    val headingDeg: Float? = null,
    val ageMs: Long = 0,
)

/** The mobile network generations both databases know, with the name each of them uses. */
enum class Radio(val geosubmit: String, val openCellId: String) {
    GSM("gsm", "GSM"),
    UMTS("wcdma", "UMTS"),
    LTE("lte", "LTE"),
    NR("nr", "NR"),
}

/**
 * A cell tower as the phone reports it, already checked by [SurveyRules.cell].
 *
 * @property area   location area code (GSM, UMTS) or tracking area code (LTE, NR)
 * @property cell   the cell's own id: CID, UTRAN cell id, ECI or NCI
 * @property code   primary scrambling code (UMTS) or physical cell id (LTE, NR)
 * @property ageMs  how long before the scan was read the modem measured it
 */
data class CellSeen(
    val radio: Radio,
    val mcc: Int,
    val mnc: Int,
    val area: Int,
    val cell: Long,
    val code: Int? = null,
    val signalDbm: Int? = null,
    val timingAdvance: Int? = null,
    val serving: Boolean = false,
    val ageMs: Long = 0,
)

/** A Wi-Fi access point, already checked by [SurveyRules.wifi]. [mac] is lower case with colons. */
data class WifiSeen(
    val mac: String,
    val ssid: String,
    val frequencyMhz: Int? = null,
    val signalDbm: Int? = null,
    val ageMs: Long = 0,
)

/**
 * One scan: what was heard at one position. A report holds either cells or access points, never
 * both, because the two are scanned at different moments.
 *
 * @property id     the row in the local queue, 0 before it is stored
 * @property timeMs when the scan was read, in milliseconds since 1970 (UTC)
 */
data class Report(
    val id: Long = 0,
    val timeMs: Long,
    val position: Position,
    val cells: List<CellSeen> = emptyList(),
    val wifi: List<WifiSeen> = emptyList(),
) {
    val isCells: Boolean get() = cells.isNotEmpty()
}

/**
 * How the cells or access points of a report are kept in the local queue: a JSON array of
 * objects with short keys. Keys of values that are unknown are left out.
 */
object ReportJson {
    fun cells(cells: List<CellSeen>): String = buildJsonArray {
        for (c in cells) add(buildJsonObject {
            put("r", JsonPrimitive(c.radio.name))
            put("mcc", JsonPrimitive(c.mcc))
            put("mnc", JsonPrimitive(c.mnc))
            put("a", JsonPrimitive(c.area))
            put("c", JsonPrimitive(c.cell))
            c.code?.let { put("p", JsonPrimitive(it)) }
            c.signalDbm?.let { put("s", JsonPrimitive(it)) }
            c.timingAdvance?.let { put("ta", JsonPrimitive(it)) }
            if (c.serving) put("sv", JsonPrimitive(true))
            if (c.ageMs != 0L) put("age", JsonPrimitive(c.ageMs))
        })
    }.toString()

    fun wifi(wifi: List<WifiSeen>): String = buildJsonArray {
        for (w in wifi) add(buildJsonObject {
            put("m", JsonPrimitive(w.mac))
            put("n", JsonPrimitive(w.ssid))
            w.frequencyMhz?.let { put("f", JsonPrimitive(it)) }
            w.signalDbm?.let { put("s", JsonPrimitive(it)) }
            if (w.ageMs != 0L) put("age", JsonPrimitive(w.ageMs))
        })
    }.toString()

    /** Entries that cannot be read (written by a version to come, or damaged) are skipped. */
    fun parseCells(json: String): List<CellSeen> = objects(json).mapNotNull { o ->
        val radio = Radio.entries.firstOrNull { it.name == o.text("r") } ?: return@mapNotNull null
        CellSeen(
            radio = radio,
            mcc = o.int("mcc") ?: return@mapNotNull null,
            mnc = o.int("mnc") ?: return@mapNotNull null,
            area = o.int("a") ?: return@mapNotNull null,
            cell = o.long("c") ?: return@mapNotNull null,
            code = o.int("p"),
            signalDbm = o.int("s"),
            timingAdvance = o.int("ta"),
            serving = (o["sv"] as? JsonPrimitive)?.booleanOrNull ?: false,
            ageMs = o.long("age") ?: 0,
        )
    }

    fun parseWifi(json: String): List<WifiSeen> = objects(json).mapNotNull { o ->
        WifiSeen(
            mac = o.text("m") ?: return@mapNotNull null,
            ssid = o.text("n") ?: return@mapNotNull null,
            frequencyMhz = o.int("f"),
            signalDbm = o.int("s"),
            ageMs = o.long("age") ?: 0,
        )
    }

    private fun objects(json: String): List<JsonObject> = try {
        (Json.parseToJsonElement(json) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
}
