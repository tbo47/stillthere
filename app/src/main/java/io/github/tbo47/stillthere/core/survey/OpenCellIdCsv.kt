package io.github.tbo47.stillthere.core.survey

import java.util.Locale
import kotlin.math.roundToInt

/**
 * The file of an OpenCelliD measurement upload (`measure/uploadCsv`): a header line, then one
 * line per cell. Columns, their order and the way values are written follow Network Survey's
 * `OpenCelliDCsvFormatter`; the meaning of each column is OpenCelliD's.
 *
 * | Column | Value |
 * |---|---|
 * | `lat`, `lon` | Six decimals |
 * | `mcc`, `mnc` | Country and network |
 * | `lac` | Location area: GSM and UMTS |
 * | `tac` | Tracking area: LTE and NR |
 * | `cellid` | The cell's id |
 * | `psc` | Primary scrambling code: UMTS |
 * | `pci` | Physical cell id: LTE and NR |
 * | `signal` | dBm, a whole number |
 * | `ta` | Timing advance: GSM and LTE |
 * | `measured_at` | When the modem measured the cell, milliseconds since 1970 |
 * | `rating` | Accuracy of the position in whole metres |
 * | `speed` | Metres per second, two decimals |
 * | `direction` | Heading in whole degrees, 0 = north |
 * | `act` | `GSM`, `UMTS`, `LTE` or `NR` |
 * | `devn` | Device name, at most 50 characters |
 *
 * `sid`, `nid` and `bid` (CDMA) are in the header and always empty. Every number is written the
 * same whatever the language of the phone: Western digits, a point for decimals.
 */
object OpenCellIdCsv {
    val COLUMNS = listOf(
        "lat", "lon", "mcc", "mnc", "sid", "lac", "tac", "nid", "cellid", "bid", "psc", "pci",
        "signal", "ta", "measured_at", "rating", "speed", "direction", "act", "devn",
    )

    const val MAX_DEVICE_NAME = 50

    /** What the server answers when it has taken the file (with status 200). */
    const val OK_BODY = "0,OK"

    /** What it answers to a token it does not know. This, too, can come with status 200. */
    const val INVALID_TOKEN_BODY = "Err: Invalid token"

    const val TOO_LARGE_BODY = "Exceeded filesize limit"

    /** The file for the cells of [reports]; reports without cells add nothing. */
    fun file(reports: List<Report>, deviceName: String): String {
        val device = deviceName.trim().take(MAX_DEVICE_NAME)
        val out = StringBuilder(COLUMNS.joinToString(",")).append('\n')
        for (report in reports) for (cell in report.cells) {
            val p = report.position
            val lte = cell.radio == Radio.LTE || cell.radio == Radio.NR
            val row = mapOf(
                "lat" to "%.6f".format(Locale.ROOT, p.lat),
                "lon" to "%.6f".format(Locale.ROOT, p.lon),
                "mcc" to cell.mcc.toString(),
                "mnc" to cell.mnc.toString(),
                (if (lte) "tac" else "lac") to cell.area.toString(),
                "cellid" to cell.cell.toString(),
                (if (lte) "pci" else "psc") to (cell.code?.takeIf { cell.radio != Radio.GSM }?.toString().orEmpty()),
                "signal" to cell.signalDbm?.toString().orEmpty(),
                "ta" to cell.timingAdvance?.takeIf { cell.radio == Radio.GSM || cell.radio == Radio.LTE }?.toString().orEmpty(),
                "measured_at" to (report.timeMs - cell.ageMs).toString(),
                "rating" to p.accuracyM.roundToInt().coerceAtLeast(1).toString(),
                "speed" to p.speedMps?.let { "%.2f".format(Locale.ROOT, it) }.orEmpty(),
                "direction" to p.headingDeg?.let { it.roundToInt().mod(360).toString() }.orEmpty(),
                "act" to cell.radio.openCellId,
                "devn" to device,
            )
            COLUMNS.joinTo(out, ",") { escape(row[it].orEmpty()) }
            out.append('\n')
        }
        return out.toString()
    }

    /** The number of data lines [file] would write. */
    fun rows(reports: List<Report>): Int = reports.sumOf { it.cells.size }

    /** A value with a comma, a quote or a line break goes into quotes, its quotes doubled. */
    private fun escape(value: String): String =
        if (value.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) value
        else "\"" + value.replace("\"", "\"\"") + "\""

    /**
     * What an answer of the upload address means. The rules are Network Survey's
     * (`OpenCelliDUploadClient.handleOcidResponse`): only status 200 with the body `0,OK` is a
     * success; a 403 that is an HTML page comes from the proxy in front of OpenCelliD and not
     * from its token check, so it is a server problem and not a refused token.
     */
    fun outcome(status: Int, body: String): SendOutcome {
        val text = body.trim()
        return when {
            status == 200 && text.equals(OK_BODY, ignoreCase = true) -> SendOutcome.SENT
            status == 403 -> if (text.startsWith("<")) SendOutcome.SERVER_ERROR else SendOutcome.REFUSED_TOKEN
            status == 401 || text.equals(INVALID_TOKEN_BODY, ignoreCase = true) -> SendOutcome.REFUSED_TOKEN
            status in 500..599 -> SendOutcome.SERVER_ERROR
            status == 400 -> SendOutcome.REJECTED
            text.equals(TOO_LARGE_BODY, ignoreCase = true) -> SendOutcome.REJECTED
            else -> SendOutcome.FAILED
        }
    }
}

/** How one request to one of the two databases ended. */
enum class SendOutcome {
    /** The server has the data. */
    SENT,

    /** The server looked at the data and does not want it; sending it again would change nothing. */
    REJECTED,

    /** OpenCelliD does not know the access token. */
    REFUSED_TOKEN,

    /** The server has a problem of its own, or asks to slow down: try again later. */
    SERVER_ERROR,

    /** The server could not be reached. */
    NO_CONNECTION,

    /** An answer that fits nothing above. */
    FAILED;

    /** Whether the data of the request is done with for that database. */
    val settled: Boolean get() = this == SENT || this == REJECTED
}

/** What an answer of BeaconDB's `v2/geosubmit` means (Network Survey's `handleBeaconDbResponse`). */
object BeaconDbAnswer {
    fun outcome(status: Int): SendOutcome = when (status) {
        in 200..299 -> SendOutcome.SENT
        400 -> SendOutcome.REJECTED
        403, 429 -> SendOutcome.SERVER_ERROR
        in 500..599 -> SendOutcome.SERVER_ERROR
        else -> SendOutcome.FAILED
    }
}
