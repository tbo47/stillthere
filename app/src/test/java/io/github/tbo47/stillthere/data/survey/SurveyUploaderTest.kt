package io.github.tbo47.stillthere.data.survey

import io.github.tbo47.stillthere.core.survey.CellSeen
import io.github.tbo47.stillthere.core.survey.Position
import io.github.tbo47.stillthere.core.survey.Radio
import io.github.tbo47.stillthere.core.survey.Report
import io.github.tbo47.stillthere.core.survey.SendOutcome
import io.github.tbo47.stillthere.core.survey.WifiSeen
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What an upload of the survey sends and what it leaves in the queue, against a local fake
 * server that plays both databases: `/v2/geosubmit` is BeaconDB, `/measure/uploadCsv` OpenCelliD.
 */
class SurveyUploaderTest {

    /** The queue as the uploader sees it; it behaves like the database table. */
    private class FakeStore(reports: List<Report>) : ReportStore {
        private class Row(val report: Report, var beaconDb: Boolean = false, var openCellId: Boolean = false)

        private val rows = reports.mapTo(ArrayList()) { Row(it) }
        val ids: List<Long> get() = rows.map { it.report.id }

        override fun waiting(target: Target, limit: Int): List<Report> = rows
            .filter { if (target == Target.BEACONDB) !it.beaconDb else !it.openCellId && it.report.isCells }
            .take(limit).map { it.report }

        override fun markSent(target: Target, ids: List<Long>) {
            for (row in rows) if (row.report.id in ids) {
                if (target == Target.BEACONDB) row.beaconDb = true else row.openCellId = true
            }
        }

        override fun deleteDone(openCellId: Boolean): Int {
            val before = rows.size
            rows.removeAll { it.beaconDb && (!it.report.isCells || it.openCellId || !openCellId) }
            return before - rows.size
        }
    }

    private lateinit var server: MockWebServer
    private val seen = CopyOnWriteArrayList<RecordedRequest>()
    private var beaconDb: () -> MockResponse = { MockResponse().setResponseCode(200) }
    private var openCellId: () -> MockResponse = { MockResponse().setResponseCode(200).setBody("0,OK") }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                return when (request.path) {
                    "/v2/geosubmit" -> beaconDb()
                    "/measure/uploadCsv" -> openCellId()
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val position = Position(48.8579, 2.353, 5f)
    private fun cells(id: Long) = Report(
        id = id, timeMs = 1_797_340_000_000 + id, position = position,
        cells = listOf(CellSeen(Radio.LTE, 208, 1, 3001, 1000 + id, code = 30, signalDbm = -95, serving = true)),
    )
    private fun wifi(id: Long, name: String = "Bistro") = Report(
        id = id, timeMs = 1_797_340_000_000 + id, position = position,
        wifi = listOf(WifiSeen("a4:2b:b0:12:cd:ef", name, 5180, -61)),
    )

    private fun upload(store: FakeStore, token: String = ""): UploadSummary {
        val base = server.url("").toString()
        return SurveyUploader(OkHttpClient(), store, "StillThere test", "Test Phone", base, base) { 42L }.run(token)
    }

    private fun paths() = seen.map { "${it.method} ${it.path}" }
    private fun itemCount(request: RecordedRequest): Int =
        Json.parseToJsonElement(request.body.clone().readUtf8()).jsonObject.getValue("items").jsonArray.size

    @Test
    fun `without a token everything goes to BeaconDB and nothing to OpenCelliD`() {
        val store = FakeStore(listOf(cells(1), wifi(2)))
        val summary = upload(store)

        assertEquals(UploadSummary(beaconDb = SendOutcome.SENT, openCellId = null, finished = 2), summary)
        assertEquals(listOf("POST /v2/geosubmit"), paths())
        assertEquals(2, itemCount(seen[0]))
        assertTrue(seen[0].getHeader("Content-Type")!!.startsWith("application/json"))
        assertTrue(store.ids.isEmpty())
    }

    @Test
    fun `with a token the cells also go to OpenCelliD`() {
        val store = FakeStore(listOf(cells(1), wifi(2), cells(3)))
        val summary = upload(store, token = " pk.0123456789abcdef \n")

        assertEquals(UploadSummary(SendOutcome.SENT, SendOutcome.SENT, finished = 3), summary)
        assertEquals(listOf("POST /v2/geosubmit", "POST /measure/uploadCsv"), paths())
        val form = seen[1].body.readUtf8()
        assertTrue(seen[1].getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        assertTrue("the token, trimmed", "name=\"key\"\r\nContent-Length: 19\r\n\r\npk.0123456789abcdef\r\n" in form)
        assertTrue("name=\"appId\"\r\nContent-Length: 15\r\n\r\nStillThere test\r\n" in form)
        assertTrue("name=\"datafile\"; filename=\"StillThere_measurements_42.csv\"" in form)
        assertTrue("Content-Type: text/csv; charset=UTF-8" in form)
        assertTrue("\nlat,lon,mcc,mnc," in form)
        assertEquals("two cells, no access point", 2, form.split("\n").count { it.endsWith(",LTE,Test Phone") })
        assertTrue(store.ids.isEmpty())
    }

    @Test
    fun `a long queue is sent a hundred scans at a time`() {
        val store = FakeStore((1L..250L).map(::wifi))
        val summary = upload(store)

        assertEquals(250, summary.finished)
        assertEquals(listOf(100, 100, 50), seen.map(::itemCount))
    }

    @Test
    fun `when BeaconDB is down OpenCelliD still gets its cells and they stay for BeaconDB`() {
        beaconDb = { MockResponse().setResponseCode(503) }
        val store = FakeStore(listOf(cells(1), wifi(2)))
        val summary = upload(store, token = "pk.x")

        assertEquals(UploadSummary(SendOutcome.SERVER_ERROR, SendOutcome.SENT, finished = 0), summary)
        assertEquals(listOf("POST /v2/geosubmit", "POST /measure/uploadCsv"), paths())
        assertEquals(listOf(1L, 2L), store.ids)

        // The next run sends to BeaconDB only: OpenCelliD has the cells.
        seen.clear()
        beaconDb = { MockResponse().setResponseCode(200) }
        assertEquals(UploadSummary(SendOutcome.SENT, null, finished = 2), upload(store, token = "pk.x"))
        assertEquals(listOf("POST /v2/geosubmit"), paths())
    }

    @Test
    fun `a refused token keeps the cells waiting and lets the rest go`() {
        openCellId = { MockResponse().setResponseCode(200).setBody("Err: Invalid token") }
        val store = FakeStore(listOf(cells(1), wifi(2)))
        val summary = upload(store, token = "wrong")

        assertEquals(UploadSummary(SendOutcome.SENT, SendOutcome.REFUSED_TOKEN, finished = 1), summary)
        assertEquals("the access points are done, the cells wait for a token that works", listOf(1L), store.ids)

        // Corrected: only OpenCelliD is asked, BeaconDB has it.
        seen.clear()
        openCellId = { MockResponse().setResponseCode(200).setBody("0,OK") }
        assertEquals(UploadSummary(null, SendOutcome.SENT, finished = 1), upload(store, token = "right"))
        assertEquals(listOf("POST /measure/uploadCsv"), paths())
    }

    @Test
    fun `cells that waited for a token go when the token is removed`() {
        openCellId = { MockResponse().setResponseCode(401) }
        val store = FakeStore(listOf(cells(1)))
        upload(store, token = "wrong")
        assertEquals(listOf(1L), store.ids)

        seen.clear()
        assertEquals(UploadSummary(null, null, finished = 1), upload(store, token = ""))
        assertTrue("nothing is sent twice", seen.isEmpty())
    }

    @Test
    fun `a batch the server turns down does not block the queue`() {
        var first = true
        beaconDb = { MockResponse().setResponseCode(if (first) 400 else 200).also { first = false } }
        val store = FakeStore((1L..150L).map(::wifi))
        val summary = upload(store)

        assertEquals("the refusal is still reported", SendOutcome.REJECTED, summary.beaconDb)
        assertEquals(150, summary.finished)
        assertEquals(2, seen.size)
    }

    @Test
    fun `a server that cannot be reached leaves everything waiting`() {
        val store = FakeStore(listOf(cells(1), wifi(2)))
        server.shutdown()
        val summary = upload(store, token = "pk.x")

        assertEquals(UploadSummary(SendOutcome.NO_CONNECTION, SendOutcome.NO_CONNECTION, finished = 0), summary)
        assertEquals(listOf(1L, 2L), store.ids)
    }

    @Test
    fun `a failing database is not asked a second time in the same run`() {
        beaconDb = { MockResponse().setResponseCode(500) }
        val store = FakeStore((1L..250L).map(::wifi))
        upload(store)
        assertEquals(1, seen.size)
    }

    @Test
    fun `scans that hold nothing sendable are dropped without a request`() {
        val store = FakeStore(listOf(wifi(1, name = "Dupont_nomap")))
        val summary = upload(store, token = "pk.x")

        assertEquals(1, summary.finished)
        assertTrue(seen.isEmpty())
    }

    @Test
    fun `nothing waiting means nothing sent`() {
        val summary = upload(FakeStore(emptyList()), token = "pk.x")
        assertEquals(UploadSummary(null, null, 0), summary)
        assertNull(summary.beaconDb)
        assertTrue(seen.isEmpty())
    }
}
