package io.github.tbo47.stillthere.data.survey

import io.github.tbo47.stillthere.core.survey.BeaconDbAnswer
import io.github.tbo47.stillthere.core.survey.Geosubmit
import io.github.tbo47.stillthere.core.survey.OpenCellIdCsv
import io.github.tbo47.stillthere.core.survey.Report
import io.github.tbo47.stillthere.core.survey.SendOutcome
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** The two databases the survey is sent to. */
enum class Target { BEACONDB, OPENCELLID }

/** The queue of scans, reduced to what an upload needs of it. */
interface ReportStore {
    /** The oldest scans [target] does not have yet. For OpenCelliD only scans of cell towers. */
    fun waiting(target: Target, limit: Int): List<Report>

    fun markSent(target: Target, ids: List<Long>)

    /**
     * Deletes the scans every database that is to get them has: BeaconDB always, and for a scan
     * of cell towers also OpenCelliD when [openCellId] is true. Returns how many.
     */
    fun deleteDone(openCellId: Boolean): Int
}

/**
 * What one upload did. A database that was not asked (OpenCelliD without a token) or had
 * nothing waiting has no outcome.
 */
data class UploadSummary(
    val beaconDb: SendOutcome? = null,
    val openCellId: SendOutcome? = null,
    /** Scans that are done with and left the queue. */
    val finished: Int = 0,
)

/**
 * Sends the waiting scans to BeaconDB and, when there is an access token, the cell towers among
 * them to OpenCelliD. The scheme is Network Survey's (`CommunityBatchUploader`): batches of
 * [BATCH], each database on its own. What a database has taken is marked at once, so it never
 * gets it twice; a database that fails sits out the rest of the run, and the other goes on.
 *
 * No Android import: it is tested against a local fake server.
 */
class SurveyUploader(
    private val http: OkHttpClient,
    private val store: ReportStore,
    /** Who is sending, for OpenCelliD's `appId`: "StillThere 0.1". */
    private val appId: String,
    /** The phone model, for OpenCelliD's `devn` column. */
    private val deviceName: String,
    beaconDbBase: String = BEACONDB_BASE,
    openCellIdBase: String = OPENCELLID_BASE,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val geosubmitUrl = beaconDbBase.trimEnd('/') + "/v2/geosubmit"
    private val uploadCsvUrl = openCellIdBase.trimEnd('/') + "/measure/uploadCsv"

    /** Blocks until everything waiting is sent or both databases have failed. */
    fun run(token: String): UploadSummary {
        val key = token.trim()
        val beaconDb = drain(Target.BEACONDB) { sendToBeaconDb(it) }
        val openCellId = if (key.isEmpty()) null else drain(Target.OPENCELLID) { sendToOpenCellId(it, key) }
        return UploadSummary(beaconDb, openCellId, finished = store.deleteDone(openCellId = key.isNotEmpty()))
    }

    /**
     * Sends batch after batch until nothing waits for [target] or a batch fails. A batch the
     * server looked at and refused is marked like one it took: it would be refused again, and
     * would hold up everything behind it.
     */
    private fun drain(target: Target, send: (List<Report>) -> SendOutcome): SendOutcome? {
        var last: SendOutcome? = null
        repeat(MAX_BATCHES) {
            val batch = store.waiting(target, BATCH)
            if (batch.isEmpty()) return last
            val outcome = try {
                send(batch)
            } catch (_: IOException) {
                SendOutcome.NO_CONNECTION
            }
            if (!outcome.settled) return outcome
            store.markSent(target, batch.map { it.id })
            // One refused batch among accepted ones is still reported.
            if (last != SendOutcome.REJECTED) last = outcome
        }
        return last
    }

    private fun sendToBeaconDb(batch: List<Report>): SendOutcome {
        // A scan whose access points all turned out to be hidden or opted out has nothing to say.
        val reports = batch.filterNot(Geosubmit::isEmpty)
        if (reports.isEmpty()) return SendOutcome.SENT
        val request = Request.Builder()
            .url(geosubmitUrl)
            .post(Geosubmit.body(reports).toRequestBody(JSON))
            .build()
        return http.newCall(request).execute().use { BeaconDbAnswer.outcome(it.code) }
    }

    private fun sendToOpenCellId(batch: List<Report>, key: String): SendOutcome {
        if (OpenCellIdCsv.rows(batch) == 0) return SendOutcome.SENT
        val file = OpenCellIdCsv.file(batch, deviceName).toRequestBody(CSV)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("key", key)
            .addFormDataPart("appId", appId)
            .addFormDataPart("datafile", "StillThere_measurements_${now()}.csv", file)
            .build()
        val request = Request.Builder().url(uploadCsvUrl).post(body).build()
        return http.newCall(request).execute().use { response ->
            // The answer is one short line; an error page of a proxy is not read to its end.
            OpenCellIdCsv.outcome(response.code, response.peekBody(MAX_ANSWER_BYTES).string())
        }
    }

    companion object {
        const val BEACONDB_BASE = "https://api.beacondb.net"
        const val OPENCELLID_BASE = "https://opencellid.org"

        /** Scans per request, as in Network Survey. */
        const val BATCH = 100

        /** A run never sends more than this many batches to one database: a full queue, the rest waits for the next run. */
        const val MAX_BATCHES = 200

        private const val MAX_ANSWER_BYTES = 2_048L
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val CSV = "text/csv; charset=UTF-8".toMediaType()
    }
}
