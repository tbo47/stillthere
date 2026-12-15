package io.github.tbo47.stillthere.data

import io.github.tbo47.stillthere.core.osm.BBox
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.OsmType
import io.github.tbo47.stillthere.core.osm.PoiKind
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The HTTP side of the OSM API client, against a local fake server: which requests go out, and
 * how the answers (including the refusals) are understood.
 */
class OsmApiTest {

    private lateinit var server: MockWebServer
    private var token: String? = "secret-token"
    private lateinit var api: OsmApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("").toString().trimEnd('/')
        api = OsmApi(OkHttpClient(), OsmServer(apiBase = base, webBase = base)) { token }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val mapXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <osm version="0.6">
          <node id="1" version="3" lat="48.8570000" lon="2.3520000" timestamp="2026-01-02T03:04:05Z">
            <tag k="shop" v="bakery"/><tag k="name" v="Au Bon Pain"/>
          </node>
          <node id="2" version="1" lat="48.8571000" lon="2.3521000"><tag k="amenity" v="bench"/></node>
        </osm>
    """.trimIndent()

    @Test
    fun downloadingAsksForTheBoxAnonymously() {
        server.enqueue(MockResponse().setBody(mapXml))

        val pois = api.downloadMap(BBox(2.35, 48.85, 2.36, 48.86), PoiKind::isPoi)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/0.6/map?bbox=2.3500000,48.8500000,2.3600000,48.8600000", request.path)
        assertNull("reading must work without an account", request.getHeader("Authorization"))
        assertEquals(listOf("n1"), pois.map { it.key }) // the bench is not a POI
        assertEquals(3, pois[0].version)
        assertEquals("Au Bon Pain", pois[0].tags["name"])
    }

    @Test
    fun aBoxWithTooManyNodesIsFetchedInQuarters() {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("You requested too many nodes (limit is 50000). Either request a smaller area, or use planet.osm")
        )
        repeat(4) { server.enqueue(MockResponse().setBody(mapXml)) }

        val pois = api.downloadMap(BBox(2.0, 48.0, 3.0, 49.0), PoiKind::isPoi)

        assertEquals(5, server.requestCount)
        server.takeRequest() // the refused one
        val quarters = (1..4).map { server.takeRequest().path }
        assertEquals(
            listOf(
                "/api/0.6/map?bbox=2.0000000,48.0000000,2.5000000,48.5000000",
                "/api/0.6/map?bbox=2.5000000,48.0000000,3.0000000,48.5000000",
                "/api/0.6/map?bbox=2.0000000,48.5000000,2.5000000,49.0000000",
                "/api/0.6/map?bbox=2.5000000,48.5000000,3.0000000,49.0000000",
            ),
            quarters,
        )
        assertEquals("the same object seen in several quarters counts once", 1, pois.size)
    }

    @Test
    fun anUploadIsThreeAuthenticatedPuts() {
        server.enqueue(MockResponse().setBody("4711\n"))
        server.enqueue(MockResponse().setBody("4"))
        server.enqueue(MockResponse())

        val changeset = api.createChangeset(mapOf("comment" to "Confirmed 1 POI", "created_by" to "StillThere 0.1"))
        val node = OsmElement(
            OsmType.NODE, id = 1, version = 3,
            tags = mapOf("shop" to "bakery", "name" to "Dupont & Fils", "check_date" to "2026-12-14"),
            lat = 48.857, lon = 2.352,
        )
        val newVersion = api.updateElement(node, changeset)
        api.closeChangeset(changeset)

        assertEquals(4711L, changeset)
        assertEquals(4, newVersion)

        val create = server.takeRequest()
        assertEquals("PUT /api/0.6/changeset/create", "${create.method} ${create.path}")
        assertEquals("Bearer secret-token", create.getHeader("Authorization"))
        assertTrue(create.getHeader("Content-Type").orEmpty().startsWith("text/xml"))
        assertEquals(
            """<osm><changeset><tag k="comment" v="Confirmed 1 POI"/><tag k="created_by" v="StillThere 0.1"/></changeset></osm>""",
            create.body.readUtf8(),
        )

        val update = server.takeRequest()
        assertEquals("PUT /api/0.6/node/1", "${update.method} ${update.path}")
        assertEquals("Bearer secret-token", update.getHeader("Authorization"))
        assertEquals(
            """<osm><node changeset="4711" id="1" version="3" lat="48.8570000" lon="2.3520000">""" +
                """<tag k="shop" v="bakery"/><tag k="name" v="Dupont &amp; Fils"/>""" +
                """<tag k="check_date" v="2026-12-14"/></node></osm>""",
            update.body.readUtf8(),
        )

        val close = server.takeRequest()
        assertEquals("PUT /api/0.6/changeset/4711/close", "${close.method} ${close.path}")
        assertEquals("Bearer secret-token", close.getHeader("Authorization"))
    }

    @Test
    fun aWayIsSentBackWithItsNodes() {
        server.enqueue(MockResponse().setBody("8"))
        val way = OsmElement(
            OsmType.WAY, id = 20, version = 7, tags = mapOf("shop" to "supermarket"),
            lat = 48.0, lon = 2.0, nodeRefs = listOf(5, 6, 7, 5),
        )

        assertEquals(8, api.updateElement(way, 99))

        val request = server.takeRequest()
        assertEquals("/api/0.6/way/20", request.path)
        assertEquals(
            """<osm><way changeset="99" id="20" version="7"><nd ref="5"/><nd ref="6"/><nd ref="7"/><nd ref="5"/>""" +
                """<tag k="shop" v="supermarket"/></way></osm>""",
            request.body.readUtf8(),
        )
    }

    @Test
    fun deletingSendsTheVersionThatWasSeen() {
        server.enqueue(MockResponse().setBody("4"))
        val node = OsmElement(OsmType.NODE, 1, 3, mapOf("shop" to "bakery", "name" to "Dupont"), 48.857, 2.352)

        assertEquals(4, api.deleteElement(node, 4711))

        val request = server.takeRequest()
        assertEquals("DELETE /api/0.6/node/1", "${request.method} ${request.path}")
        assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        assertEquals(
            """<osm><node changeset="4711" id="1" version="3" lat="48.8570000" lon="2.3520000"></node></osm>""",
            request.body.readUtf8(),
        )

        server.enqueue(MockResponse().setResponseCode(412).setBody("Node 1 is still used by ways 10."))
        try {
            api.deleteElement(node, 4711)
            fail("expected a refusal")
        } catch (e: OsmApiException) {
            assertTrue(e.isInUse)
        }
    }

    @Test
    fun refusalsKeepTheirMeaning() {
        val node = OsmElement(OsmType.NODE, 1, 3, mapOf("shop" to "bakery"), 48.0, 2.0)

        server.enqueue(MockResponse().setResponseCode(409).setBody("Version mismatch: Provided 3, server had: 4 of Node 1"))
        try {
            api.updateElement(node, 1)
            fail("expected a conflict")
        } catch (e: OsmApiException) {
            assertTrue(e.isConflict)
            assertTrue(e.message.orEmpty().contains("Version mismatch"))
        }

        server.enqueue(MockResponse().setResponseCode(410))
        try {
            api.updateElement(node, 1)
            fail("expected gone")
        } catch (e: OsmApiException) {
            assertTrue(e.isGone)
        }

        server.enqueue(MockResponse().setResponseCode(401).setBody("Couldn't authenticate you"))
        try {
            api.createChangeset(mapOf("comment" to "x"))
            fail("expected unauthorized")
        } catch (e: OsmApiException) {
            assertTrue(e.isUnauthorized)
        }
    }

    @Test
    fun writingWithoutALoginNeverReachesTheServer() {
        token = null
        try {
            api.createChangeset(mapOf("comment" to "x"))
            fail("expected unauthorized")
        } catch (e: OsmApiException) {
            assertTrue(e.isUnauthorized)
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun refetchingAfterAConflict() {
        server.enqueue(MockResponse().setBody(mapXml))
        val node = api.fetchElement(OsmType.NODE, 1)
        assertEquals("/api/0.6/node/1", server.takeRequest().path)
        assertEquals(3, node?.version)

        server.enqueue(
            MockResponse().setBody(
                """
                <osm version="0.6">
                  <node id="5" version="1" lat="48.0" lon="2.0"/>
                  <node id="6" version="1" lat="48.0" lon="2.002"/>
                  <node id="7" version="1" lat="48.002" lon="2.002"/>
                  <way id="20" version="8"><nd ref="5"/><nd ref="6"/><nd ref="7"/><nd ref="5"/><tag k="shop" v="supermarket"/></way>
                </osm>
                """.trimIndent()
            )
        )
        val way = api.fetchElement(OsmType.WAY, 20)
        assertEquals("ways come with their nodes, to get a position", "/api/0.6/way/20/full", server.takeRequest().path)
        assertEquals(8, way?.version)
        assertEquals(listOf(5L, 6L, 7L, 5L), way?.nodeRefs)
        assertEquals(48.001, way!!.lat, 1e-9)
        assertEquals(2.001, way.lon, 1e-9)

        server.enqueue(MockResponse().setResponseCode(410))
        assertNull("a deleted object is null, not an error", api.fetchElement(OsmType.NODE, 9))
    }

    @Test
    fun creatingSendsThePositionAndNoId() {
        server.enqueue(MockResponse().setBody("5001"))
        val node = OsmElement(OsmType.NODE, -2, 0, mapOf("shop" to "bakery"), 48.857, 2.352)

        val id = api.createElement(node, 77)

        val request = server.takeRequest()
        assertEquals("PUT /api/0.6/node/create", "${request.method} ${request.path}")
        assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        assertEquals(
            """<osm><node changeset="77" lat="48.8570000" lon="2.3520000"><tag k="shop" v="bakery"/></node></osm>""",
            request.body.readUtf8(),
        )
        assertEquals(5001L, id)
    }

    @Test
    fun askingWhetherAWayUsesANode() {
        server.enqueue(MockResponse().setBody("""<?xml version="1.0"?><osm version="0.6"></osm>"""))
        server.enqueue(
            MockResponse().setBody(
                """<osm version="0.6"><way id="9" version="2"><nd ref="1"/><nd ref="2"/><nd ref="1"/></way></osm>"""
            )
        )
        server.enqueue(MockResponse().setResponseCode(410))

        assertEquals(false, api.nodeIsInWay(1))
        val request = server.takeRequest()
        assertEquals("GET /api/0.6/node/1/ways", "${request.method} ${request.path}")
        assertNull("reading must work without an account", request.getHeader("Authorization"))

        assertEquals("a way without tags counts too", true, api.nodeIsInWay(1))
        try {
            api.nodeIsInWay(1)
            fail("a deleted node is an error here")
        } catch (e: OsmApiException) {
            assertTrue(e.isGone)
        }
    }

    @Test
    fun theLoggedInUser() {
        server.enqueue(MockResponse().setBody("""{"version":"0.6","user":{"id":42,"display_name":"Mapper Example"}}"""))

        val user = api.userDetails()

        val request = server.takeRequest()
        assertEquals("/api/0.6/user/details.json", request.path)
        assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        assertEquals(OsmUser(42, "Mapper Example"), user)
    }
}
