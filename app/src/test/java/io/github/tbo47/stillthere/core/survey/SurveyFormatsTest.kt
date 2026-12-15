package io.github.tbo47.stillthere.core.survey

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is sent to BeaconDB and to OpenCelliD, and how OpenCelliD's answers are read. */
class SurveyFormatsTest {
    private val position = Position(
        lat = 48.8579123, lon = 2.3530456, accuracyM = 4.5f,
        altitudeM = 41.2, speedMps = 1.25f, headingDeg = 92.4f, ageMs = 300,
    )
    private val lte = CellSeen(Radio.LTE, 208, 1, 3001, 12_345_678, code = 301, signalDbm = -95, timingAdvance = 4, serving = true, ageMs = 200)
    private val gsm = CellSeen(Radio.GSM, 208, 10, 120, 4_000, signalDbm = -81, timingAdvance = 2)
    private val umts = CellSeen(Radio.UMTS, 208, 20, 121, 70_000, code = 77, signalDbm = -90)
    private val nr = CellSeen(Radio.NR, 208, 15, 1_000_000, 30_000_000_000, code = 700, signalDbm = -100, serving = true)
    private val cafe = WifiSeen("a4:2b:b0:12:cd:ef", "Bistro", frequencyMhz = 5180, signalDbm = -61, ageMs = 900)

    private fun items(vararg reports: Report): List<JsonObject> =
        Json.parseToJsonElement(Geosubmit.body(reports.toList())).jsonObject.getValue("items").jsonArray.map { it.jsonObject }

    // ---- BeaconDB --------------------------------------------------------------------------

    @Test
    fun `a report carries its time and its position`() {
        val item = items(Report(timeMs = 1_797_340_000_000, position = position, cells = listOf(lte))).single()
        assertEquals(1_797_340_000_000, item.getValue("timestamp").jsonPrimitive.long)
        assertEquals(
            """{"latitude":48.8579123,"longitude":2.3530456,"accuracy":4.5,"altitude":41.2,"speed":1.25,"heading":92.4,"age":300,"source":"gps"}""",
            item.getValue("position").toString(),
        )
    }

    @Test
    fun `what a fix does not know is left out of the position`() {
        val bare = Position(48.8579, 2.353, 12f)
        val item = items(Report(timeMs = 1, position = bare, cells = listOf(lte))).single()
        assertEquals(
            """{"latitude":48.8579,"longitude":2.353,"accuracy":12.0,"age":0,"source":"gps"}""",
            item.getValue("position").toString(),
        )
    }

    @Test
    fun `the cells of one scan go into one report`() {
        val item = items(Report(timeMs = 1, position = position, cells = listOf(lte, gsm))).single()
        assertFalse("wifiAccessPoints" in item)
        val towers = item.getValue("cellTowers").jsonArray
        assertEquals(
            """{"radioType":"lte","mobileCountryCode":208,"mobileNetworkCode":1,"locationAreaCode":3001,"cellId":12345678,""" +
                """"primaryScramblingCode":301,"signalStrength":-95,"timingAdvance":4,"serving":1,"age":200}""",
            towers[0].toString(),
        )
        assertEquals(
            """{"radioType":"gsm","mobileCountryCode":208,"mobileNetworkCode":10,"locationAreaCode":120,"cellId":4000,""" +
                """"signalStrength":-81,"timingAdvance":2,"serving":0,"age":0}""",
            towers[1].toString(),
        )
    }

    @Test
    fun `radio types are written as BeaconDB reads them`() {
        val towers = items(Report(timeMs = 1, position = position, cells = listOf(gsm, umts, lte, nr))).single()
            .getValue("cellTowers").jsonArray.map { it.jsonObject.getValue("radioType").jsonPrimitive.content }
        assertEquals(listOf("gsm", "wcdma", "lte", "nr"), towers)
    }

    @Test
    fun `a 5G cell id keeps all its digits`() {
        val tower = items(Report(timeMs = 1, position = position, cells = listOf(nr))).single().getValue("cellTowers").jsonArray[0].jsonObject
        assertEquals(30_000_000_000, tower.getValue("cellId").jsonPrimitive.long)
        assertEquals(1_000_000, tower.getValue("locationAreaCode").jsonPrimitive.int)
    }

    @Test
    fun `the access points of one scan go into one report`() {
        val bare = WifiSeen("a4:2b:b0:12:cd:f0", "Livebox-4F2A")
        val item = items(Report(timeMs = 1, position = position, wifi = listOf(cafe, bare))).single()
        assertFalse("cellTowers" in item)
        assertEquals(
            """[{"macAddress":"a4:2b:b0:12:cd:ef","ssid":"Bistro","frequency":5180,"signalStrength":-61,"age":900},""" +
                """{"macAddress":"a4:2b:b0:12:cd:f0","ssid":"Livebox-4F2A","age":0}]""",
            item.getValue("wifiAccessPoints").toString(),
        )
    }

    @Test
    fun `a name with quotes and accents is valid JSON`() {
        val odd = cafe.copy(ssid = "Café \"Léa\"\\ 2e")
        val item = items(Report(timeMs = 1, position = position, wifi = listOf(odd))).single()
        assertEquals("Café \"Léa\"\\ 2e", item.getValue("wifiAccessPoints").jsonArray[0].jsonObject.getValue("ssid").jsonPrimitive.content)
    }

    @Test
    fun `an opted-out network never leaves even if it got into the queue`() {
        val optedOut = WifiSeen("a4:2b:b0:12:cd:f1", "Dupont_nomap")
        val mixed = Report(timeMs = 1, position = position, wifi = listOf(optedOut, cafe))
        val macs = items(mixed).single().getValue("wifiAccessPoints").jsonArray.map { it.jsonObject.getValue("macAddress").jsonPrimitive.content }
        assertEquals(listOf("a4:2b:b0:12:cd:ef"), macs)
        assertFalse(Geosubmit.isEmpty(mixed))
        assertTrue(Geosubmit.isEmpty(Report(timeMs = 1, position = position, wifi = listOf(optedOut))))
        assertFalse(Geosubmit.isEmpty(Report(timeMs = 1, position = position, cells = listOf(lte))))
    }

    @Test
    fun `several reports make several items`() {
        val two = items(
            Report(timeMs = 1, position = position, cells = listOf(lte)),
            Report(timeMs = 2, position = position, wifi = listOf(cafe)),
        )
        assertEquals(listOf(1L, 2L), two.map { it.getValue("timestamp").jsonPrimitive.long })
        assertEquals("""{"items":[]}""", Geosubmit.body(emptyList()))
    }

    @Test
    fun `BeaconDB's answers`() {
        assertEquals(SendOutcome.SENT, BeaconDbAnswer.outcome(200))
        assertEquals(SendOutcome.SENT, BeaconDbAnswer.outcome(204))
        assertEquals(SendOutcome.REJECTED, BeaconDbAnswer.outcome(400))
        assertEquals(SendOutcome.SERVER_ERROR, BeaconDbAnswer.outcome(403))
        assertEquals(SendOutcome.SERVER_ERROR, BeaconDbAnswer.outcome(429))
        assertEquals(SendOutcome.SERVER_ERROR, BeaconDbAnswer.outcome(503))
        assertEquals(SendOutcome.FAILED, BeaconDbAnswer.outcome(404))
    }

    // ---- OpenCelliD ------------------------------------------------------------------------

    private val header = "lat,lon,mcc,mnc,sid,lac,tac,nid,cellid,bid,psc,pci,signal,ta,measured_at,rating,speed,direction,act,devn"

    private fun lines(vararg cells: CellSeen, device: String = "Google Pixel 10", at: Position = position): List<String> =
        OpenCellIdCsv.file(listOf(Report(timeMs = 1_797_340_000_000, position = at, cells = cells.toList())), device).trimEnd('\n').split('\n')

    @Test
    fun `the file starts with the header`() {
        assertEquals(header, lines().single())
        assertEquals(20, OpenCellIdCsv.COLUMNS.size)
    }

    @Test
    fun `an LTE cell has a tracking area and a physical cell id`() {
        assertEquals(
            "48.857912,2.353046,208,1,,,3001,,12345678,,,301,-95,4,1797339999800,5,1.25,92,LTE,Google Pixel 10",
            lines(lte)[1],
        )
    }

    @Test
    fun `a GSM cell has a location area and no code`() {
        assertEquals(
            "48.857912,2.353046,208,10,,120,,,4000,,,,-81,2,1797340000000,5,1.25,92,GSM,Google Pixel 10",
            lines(gsm)[1],
        )
    }

    @Test
    fun `a UMTS cell has a scrambling code and no timing advance`() {
        assertEquals(
            "48.857912,2.353046,208,20,,121,,,70000,,77,,-90,,1797340000000,5,1.25,92,UMTS,Google Pixel 10",
            lines(umts)[1],
        )
    }

    @Test
    fun `a 5G cell is written like an LTE cell, without timing advance`() {
        assertEquals(
            "48.857912,2.353046,208,15,,,1000000,,30000000000,,,700,-100,,1797340000000,5,1.25,92,NR,Google Pixel 10",
            lines(nr)[1],
        )
    }

    @Test
    fun `every line has as many fields as the header`() {
        for (line in lines(gsm, umts, lte, nr)) assertEquals(line, 20, line.split(',').size)
    }

    @Test
    fun `what the fix does not know stays empty`() {
        val bare = Position(-33.9, 151.2, 0.4f)
        assertEquals(
            "-33.900000,151.200000,208,1,,,3001,,12345678,,,301,-95,4,1797339999800,1,,,LTE,Google Pixel 10",
            lines(lte, at = bare)[1],
        )
    }

    @Test
    fun `the device name is cut and quoted where needed`() {
        val long = "A".repeat(60)
        assertTrue(lines(lte, device = long)[1].endsWith(",LTE," + "A".repeat(50)))
        assertTrue(lines(lte, device = "Acme Phone, 5\" screen")[1].endsWith(",LTE,\"Acme Phone, 5\"\" screen\""))
    }

    @Test
    fun `reports of access points add no lines`() {
        val reports = listOf(
            Report(timeMs = 1, position = position, wifi = listOf(cafe)),
            Report(timeMs = 2, position = position, cells = listOf(lte, gsm)),
        )
        assertEquals(2, OpenCellIdCsv.rows(reports))
        assertEquals(3, OpenCellIdCsv.file(reports, "x").trimEnd('\n').split('\n').size)
    }

    @Test
    fun `only 0,OK with status 200 is a success`() {
        assertEquals(SendOutcome.SENT, OpenCellIdCsv.outcome(200, "0,OK"))
        assertEquals(SendOutcome.SENT, OpenCellIdCsv.outcome(200, " 0,ok\n"))
        assertEquals(SendOutcome.FAILED, OpenCellIdCsv.outcome(200, ""))
        assertEquals(SendOutcome.FAILED, OpenCellIdCsv.outcome(200, "<html>Welcome</html>"))
    }

    @Test
    fun `a refused token is told from a refusing proxy`() {
        assertEquals("an error can come with status 200", SendOutcome.REFUSED_TOKEN, OpenCellIdCsv.outcome(200, "Err: Invalid token"))
        assertEquals(SendOutcome.REFUSED_TOKEN, OpenCellIdCsv.outcome(401, ""))
        assertEquals(SendOutcome.REFUSED_TOKEN, OpenCellIdCsv.outcome(403, "Forbidden"))
        assertEquals(SendOutcome.SERVER_ERROR, OpenCellIdCsv.outcome(403, "  <!DOCTYPE html><title>Access denied</title>"))
    }

    @Test
    fun `other answers of OpenCelliD`() {
        assertEquals(SendOutcome.SERVER_ERROR, OpenCellIdCsv.outcome(502, "Bad gateway"))
        assertEquals(SendOutcome.REJECTED, OpenCellIdCsv.outcome(400, "bad file"))
        assertEquals(SendOutcome.REJECTED, OpenCellIdCsv.outcome(200, "Exceeded filesize limit"))
        assertEquals(SendOutcome.FAILED, OpenCellIdCsv.outcome(404, "not here"))
    }

    @Test
    fun `which outcomes are done with`() {
        assertEquals(setOf(SendOutcome.SENT, SendOutcome.REJECTED), SendOutcome.entries.filter { it.settled }.toSet())
    }
}
