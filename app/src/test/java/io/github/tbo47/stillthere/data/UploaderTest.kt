package io.github.tbo47.stillthere.data

import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.OsmType
import io.github.tbo47.stillthere.core.osm.Poi
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * What an upload sends and what it leaves in the local database, against a local fake server.
 * Each test queues the server's answers in the order the requests are expected.
 */
class UploaderTest {

    /** The local database, reduced to what an upload touches. */
    private class FakeStore(pois: List<Poi>) : UploadStore {
        val elements = pois.associateTo(HashMap()) { it.key to it.element }
        val edits = pois.mapTo(HashSet()) { it.key }
        val errors = HashMap<String, String?>()
        val droppedMoves = ArrayList<String>()
        val merged = HashMap<String, Poi>()

        override fun putElement(element: OsmElement, now: Long) { elements[element.key] = element }
        override fun deleteElement(key: String) { elements.remove(key) }
        override fun deleteEdit(key: String) { edits.remove(key) }
        override fun setEditError(key: String, error: String?) { errors[key] = error }
        override fun dropMove(key: String) { droppedMoves.add(key) }
        override fun putMerged(poi: Poi, now: Long) {
            elements[poi.key] = poi.element
            merged[poi.key] = poi
            if (!poi.isModified) edits.remove(poi.key)
        }
    }

    private lateinit var server: MockWebServer
    private lateinit var api: OsmApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("").toString().trimEnd('/')
        api = OsmApi(OkHttpClient(), OsmServer(apiBase = base, webBase = base)) { "token" }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun answer(body: String = "", code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private fun upload(vararg pois: Poi): Pair<UploadResult, FakeStore> {
        val store = FakeStore(pois.toList())
        val result = Uploader(api, store) { 1_000L }.upload(pois.toList(), "A comment", "StillThere test")
        return result to store
    }

    /** The requests the server got, as "METHOD path", and their bodies. */
    private fun requests(): List<RecordedRequest> = List(server.requestCount) { server.takeRequest() }
    private fun List<RecordedRequest>.lines() = map { "${it.method} ${it.path}" }

    private val bakeryTags = mapOf("shop" to "bakery", "name" to "Dupont")
    private fun bakery(isMember: Boolean = false) =
        OsmElement(OsmType.NODE, 1, 3, bakeryTags, 48.857, 2.352, isMember = isMember)
    private val today = mapOf<String, String?>("check_date" to "2026-12-14")

    private fun nodeXml(version: Int, tags: Map<String, String>, lat: String = "48.857", lon: String = "2.352") =
        """<osm version="0.6"><node id="1" version="$version" lat="$lat" lon="$lon">""" +
            tags.entries.joinToString("") { """<tag k="${it.key}" v="${it.value}"/>""" } + "</node></osm>"

    // ---- tag edits -------------------------------------------------------------------------

    @Test
    fun aTagEditIsSentAndTheNewVersionStored() {
        answer("77")   // changeset
        answer("4")    // new version
        answer()       // close

        val (result, store) = upload(Poi(bakery(), today))

        val sent = requests()
        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            sent.lines(),
        )
        assertEquals(
            """<osm><changeset><tag k="comment" v="A comment"/><tag k="created_by" v="StillThere test"/>""" +
                """<tag k="source" v="survey"/></changeset></osm>""",
            sent[0].body.readUtf8(),
        )
        assertTrue(sent[1].body.readUtf8().contains("""<tag k="check_date" v="2026-12-14"/>"""))
        assertEquals(UploadResult(77, 1, emptyList()), result)
        assertEquals(4, store.elements.getValue("n1").version)
        assertEquals("2026-12-14", store.elements.getValue("n1").tags["check_date"])
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aConflictingTagEditIsRedoneOnTheFreshVersion() {
        answer("77")
        answer("Version mismatch: Provided 3, server had: 4 of Node 1", code = 409)
        // Somebody added opening hours in the meantime.
        answer(nodeXml(4, bakeryTags + ("opening_hours" to "Mo-Sa 07:00-19:00")))
        answer("5")
        answer()

        val (result, store) = upload(Poi(bakery(), today))

        val sent = requests()
        assertEquals(
            listOf(
                "PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "GET /api/0.6/node/1",
                "PUT /api/0.6/node/1", "PUT /api/0.6/changeset/77/close",
            ),
            sent.lines(),
        )
        val second = sent[3].body.readUtf8()
        assertTrue("built on the fresh version", second.contains("""version="4""""))
        assertTrue("their change is kept", second.contains("""<tag k="opening_hours" v="Mo-Sa 07:00-19:00"/>"""))
        assertTrue("and so is ours", second.contains("""<tag k="check_date" v="2026-12-14"/>"""))
        assertEquals(1, result.uploaded)
        assertTrue(result.problems.isEmpty())
        assertEquals(5, store.elements.getValue("n1").version)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aTagBothHaveChangedIsNotOverwritten() {
        answer("77")
        answer("conflict", code = 409)
        answer(nodeXml(4, bakeryTags + ("opening_hours" to "Mo-Su 06:00-13:00")))
        answer()

        val (result, store) = upload(Poi(bakery(), today + ("opening_hours" to "Mo-Sa 08:00-20:00")))

        assertEquals(
            "asked for, and then not sent again",
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "GET /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            requests().lines(),
        )
        assertEquals(0, result.uploaded)
        assertEquals(listOf("n1"), result.undecided)
        assertTrue(result.problems.single().startsWith("Dupont was changed by someone else too"))
        assertEquals("the edit waits", setOf("n1"), store.edits)
        val waiting = store.merged.getValue("n1")
        assertEquals(4, waiting.element.version)
        assertEquals(listOf("opening_hours"), waiting.conflicts.map { it.key })
    }

    @Test
    fun anEditThatWaitsForAnAnswerIsNotSentAndDoesNotHoldBackTheOthers() {
        val waiting = Poi(
            bakery().copy(tags = bakeryTags + ("opening_hours" to "24/7")),
            mapOf("opening_hours" to "Mo-Sa 08:00-20:00"),
            base = bakeryTags,
        )
        val florist = OsmElement(OsmType.NODE, 2, 1, mapOf("shop" to "florist"), 48.858, 2.353)
        answer("77")
        answer("2")
        answer()

        val (result, store) = upload(waiting, Poi(florist, today))

        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/2", "PUT /api/0.6/changeset/77/close"),
            requests().lines(),
        )
        assertEquals(1, result.uploaded)
        assertEquals(listOf("n1"), result.undecided)
        assertEquals(setOf("n1"), store.edits)
    }

    @Test
    fun withOnlyWaitingEditsNoChangesetIsOpened() {
        val waiting = Poi(bakery(), mapOf("name" to "Durand"), base = bakeryTags + ("name" to "Du Pont"))
        val (result, _) = upload(waiting)
        assertEquals(0, server.requestCount)
        assertNull(result.changesetId)
        assertEquals(listOf("n1"), result.undecided)
    }

    @Test
    fun anEditTheServerAlreadyHasIsDroppedSilently() {
        answer("77")
        answer("conflict", code = 409)
        answer(nodeXml(4, bakeryTags + ("check_date" to "2026-12-14")))
        answer()

        val (result, store) = upload(Poi(bakery(), today))

        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "GET /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            requests().lines(),
        )
        assertEquals(UploadResult(77, 0, emptyList()), result)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun oneBadObjectDoesNotHoldBackTheOthers() {
        val florist = OsmElement(OsmType.NODE, 2, 1, mapOf("shop" to "florist"), 48.858, 2.353)
        answer("77")
        answer("Something is wrong with this one", code = 400)
        answer("2")
        answer()

        val (result, store) = upload(Poi(bakery(), today), Poi(florist, today))

        assertEquals(1, result.uploaded)
        assertEquals(1, result.problems.size)
        assertTrue(result.problems[0].startsWith("Dupont: "))
        assertEquals(setOf("n1"), store.edits) // stays pending, with the reason
        assertTrue(store.errors.getValue("n1").orEmpty().contains("Something is wrong"))
        assertEquals("PUT /api/0.6/changeset/77/close", requests().lines().last())
    }

    @Test
    fun aRefusedLoginStopsEverythingButStillClosesTheChangeset() {
        answer("77")
        answer("Couldn't authenticate you", code = 401)
        answer()

        try {
            upload(Poi(bakery(), today), Poi(bakery().copy(id = 2), today))
            fail("expected the login to be refused")
        } catch (e: OsmApiException) {
            assertTrue(e.isUnauthorized)
        }
        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            requests().lines(),
        )
    }

    // ---- removals --------------------------------------------------------------------------

    @Test
    fun aStandaloneNodeIsDeleted() {
        answer("77")
        answer("4")
        answer()

        val (result, store) = upload(Poi(bakery(), today, deleted = true))

        val sent = requests()
        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "DELETE /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            sent.lines(),
        )
        assertEquals(
            """<osm><node changeset="77" id="1" version="3" lat="48.8570000" lon="2.3520000"></node></osm>""",
            sent[1].body.readUtf8(),
        )
        assertEquals(UploadResult(77, 1, emptyList()), result)
        assertTrue(store.elements.isEmpty())
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aNodeThatIsPartOfSomethingIsMarkedAsGoneInstead() {
        answer("77")
        answer("4")
        answer()

        val (result, store) = upload(Poi(bakery(isMember = true), today, deleted = true))

        val sent = requests()
        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            sent.lines(),
        )
        assertEquals(
            """<osm><node changeset="77" id="1" version="3" lat="48.8570000" lon="2.3520000">""" +
                """<tag k="name" v="Dupont"/><tag k="check_date" v="2026-12-14"/><tag k="was:shop" v="bakery"/></node></osm>""",
            sent[1].body.readUtf8(),
        )
        assertEquals(1, result.uploaded)
        assertTrue("no longer a POI, so no longer stored", store.elements.isEmpty())
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun anAreaKeepsItsShape() {
        val supermarket = OsmElement(
            OsmType.WAY, 20, 7, mapOf("building" to "retail", "shop" to "supermarket", "name" to "Super U"),
            48.0, 2.0, nodeRefs = listOf(5, 6, 7, 5),
        )
        answer("77")
        answer("8")
        answer()

        upload(Poi(supermarket, today, deleted = true))

        val sent = requests()
        assertEquals("never a DELETE for a way", "PUT /api/0.6/way/20", sent.lines()[1])
        assertEquals(
            """<osm><way changeset="77" id="20" version="7"><nd ref="5"/><nd ref="6"/><nd ref="7"/><nd ref="5"/>""" +
                """<tag k="building" v="retail"/><tag k="name" v="Super U"/><tag k="check_date" v="2026-12-14"/>""" +
                """<tag k="was:shop" v="supermarket"/></way></osm>""",
            sent[1].body.readUtf8(),
        )
    }

    @Test
    fun aDeletionTheServerRefusesBecauseTheNodeIsInUseFallsBackToMarkingAsGone() {
        answer("77")
        answer("Node 1 is still used by ways 10.", code = 412)
        answer("4")
        answer()

        val (result, store) = upload(Poi(bakery(), today, deleted = true))

        val sent = requests()
        assertEquals(
            listOf(
                "PUT /api/0.6/changeset/create", "DELETE /api/0.6/node/1", "PUT /api/0.6/node/1",
                "PUT /api/0.6/changeset/77/close",
            ),
            sent.lines(),
        )
        assertTrue(sent[2].body.readUtf8().contains("""<tag k="was:shop" v="bakery"/>"""))
        assertEquals(UploadResult(77, 1, emptyList()), result)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aVersionTheUserHasNotSeenIsNeverRemoved() {
        answer("77")
        answer("Version mismatch: Provided 3, server had: 4 of Node 1", code = 409)
        // The bakery has meanwhile been mapped as the clothes shop that replaced it.
        answer(nodeXml(4, mapOf("shop" to "clothes", "name" to "Chic")))
        answer()

        val (result, store) = upload(Poi(bakery(), today, deleted = true))

        assertEquals(
            listOf(
                "PUT /api/0.6/changeset/create", "DELETE /api/0.6/node/1", "GET /api/0.6/node/1",
                "PUT /api/0.6/changeset/77/close",
            ),
            requests().lines(),
        )
        assertEquals(0, result.uploaded)
        assertEquals(1, result.problems.size)
        assertTrue(result.problems[0].contains("was changed by someone else"))
        // The fresh object is back in the list, without the removal.
        assertEquals("Chic", store.elements.getValue("n1").tags["name"])
        assertEquals(4, store.elements.getValue("n1").version)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun theSameHoldsWhenMarkingAsGone() {
        answer("77")
        answer("Version mismatch", code = 409)
        answer(nodeXml(4, mapOf("shop" to "clothes", "name" to "Chic")))
        answer()

        val (result, store) = upload(Poi(bakery(isMember = true), today, deleted = true))

        assertEquals(
            listOf(
                "PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "GET /api/0.6/node/1",
                "PUT /api/0.6/changeset/77/close",
            ),
            requests().lines(),
        )
        assertEquals(0, result.uploaded)
        assertEquals(1, result.problems.size)
        assertTrue("what is known about the node is not lost", store.elements.getValue("n1").isMember)
        assertFalse("was:shop" in store.elements.getValue("n1").tags)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun somethingAlreadyDeletedIsSimplyForgotten() {
        answer("77")
        answer("The node with the id 1 has already been deleted", code = 410)
        answer()

        val (result, store) = upload(Poi(bakery(), today, deleted = true))

        assertEquals(UploadResult(77, 0, emptyList()), result)
        assertTrue(store.elements.isEmpty())
        assertTrue(store.edits.isEmpty())
    }

    // ---- new objects -----------------------------------------------------------------------

    private fun newBakery() = Poi(
        OsmElement(OsmType.NODE, -1, 0, emptyMap(), 48.857, 2.352),
        mapOf("shop" to "bakery", "name" to "Dupont", "check_date" to "2026-12-15"),
    )

    @Test
    fun aNewPoiIsCreatedAndStoredUnderTheIdTheServerGave() {
        answer("77")
        answer("5001")
        answer()

        val (result, store) = upload(newBakery())

        val sent = requests()
        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/create", "PUT /api/0.6/changeset/77/close"),
            sent.lines(),
        )
        assertEquals(
            """<osm><node changeset="77" lat="48.8570000" lon="2.3520000"><tag k="shop" v="bakery"/>""" +
                """<tag k="name" v="Dupont"/><tag k="check_date" v="2026-12-15"/></node></osm>""",
            sent[1].body.readUtf8(),
        )
        assertEquals(UploadResult(77, 1, emptyList()), result)
        assertEquals("the local id is gone", setOf("n5001"), store.elements.keys)
        val stored = store.elements.getValue("n5001")
        assertEquals(1, stored.version)
        assertEquals("Dupont", stored.tags["name"])
        assertEquals(48.857, stored.lat, 0.0)
        assertEquals("1970-01-01T00:00:01Z", stored.timestamp)
        assertFalse(stored.isNew)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aRefusedCreationStaysPendingWithItsReason() {
        answer("77")
        answer("Element node/ has a tag with too long a value", code = 400)
        answer()

        val (result, store) = upload(newBakery())

        assertEquals(0, result.uploaded)
        assertEquals(1, result.problems.size)
        assertTrue(result.problems[0].startsWith("Dupont: "))
        assertEquals("still there to be corrected", setOf("n-1"), store.elements.keys)
        assertEquals(setOf("n-1"), store.edits)
        assertTrue(store.errors.getValue("n-1")!!.contains("too long"))
    }

    @Test
    fun aCreationThatAnswersNotFoundIsNotMistakenForADeletedObject() {
        answer("77")
        answer("not found", code = 404)
        answer()

        val (result, store) = upload(newBakery())

        assertEquals(1, result.problems.size)
        assertEquals("the new POI is not thrown away", setOf("n-1"), store.elements.keys)
        assertEquals(setOf("n-1"), store.edits)
    }

    // ---- moves -----------------------------------------------------------------------------

    private val newPlace = LatLon(48.8571, 2.353)
    private val noWays = """<?xml version="1.0"?><osm version="0.6"></osm>"""
    private val oneWay = """<osm version="0.6"><way id="9" version="2"><nd ref="1"/><nd ref="2"/></way></osm>"""

    @Test
    fun aMoveGoesOutWithTheTagsAfterAskingAboutWays() {
        answer("77")
        answer(noWays)
        answer("4")
        answer()

        val (result, store) = upload(Poi(bakery(), today, moved = newPlace))

        val sent = requests()
        assertEquals(
            listOf(
                "PUT /api/0.6/changeset/create", "GET /api/0.6/node/1/ways", "PUT /api/0.6/node/1",
                "PUT /api/0.6/changeset/77/close",
            ),
            sent.lines(),
        )
        val body = sent[2].body.readUtf8()
        assertTrue(body, body.contains("""id="1" version="3" lat="48.8571000" lon="2.3530000""""))
        assertTrue(body.contains("""<tag k="check_date" v="2026-12-14"/>"""))
        assertEquals(UploadResult(77, 1, emptyList()), result)
        val stored = store.elements.getValue("n1")
        assertEquals(4, stored.version)
        assertEquals(48.8571, stored.lat, 0.0)
        assertEquals(2.353, stored.lon, 0.0)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aMoveWithoutAnyTagChangeIsAnUploadToo() {
        answer("77")
        answer(noWays)
        answer("4")
        answer()

        val (result, store) = upload(Poi(bakery(), emptyMap(), moved = newPlace))

        assertEquals(1, result.uploaded)
        assertEquals(2.353, store.elements.getValue("n1").lon, 0.0)
        assertEquals(bakeryTags, store.elements.getValue("n1").tags)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aNodeThatTurnsOutToBePartOfAWayStaysWhereItIs() {
        answer("77")
        answer(oneWay)
        answer("4")
        answer()

        val (result, store) = upload(Poi(bakery(), today, moved = newPlace))

        val sent = requests()
        val body = sent[2].body.readUtf8()
        assertTrue("the old position is sent back", body.contains("""lat="48.8570000" lon="2.3520000""""))
        assertTrue("the tags still go out", body.contains("""<tag k="check_date" v="2026-12-14"/>"""))
        assertEquals(1, result.uploaded)
        assertEquals(1, result.problems.size)
        assertTrue(result.problems[0], result.problems[0].startsWith("Dupont is part of a way"))
        assertEquals(listOf("n1"), store.droppedMoves)
        val stored = store.elements.getValue("n1")
        assertTrue("remembered, so that it is not offered again", stored.isMember)
        assertEquals(48.857, stored.lat, 0.0)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aMoveAloneOfANodeInAWayUploadsNothing() {
        answer("77")
        answer(oneWay)
        answer()

        val (result, store) = upload(Poi(bakery(), emptyMap(), moved = newPlace))

        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "GET /api/0.6/node/1/ways", "PUT /api/0.6/changeset/77/close"),
            requests().lines(),
        )
        assertEquals(0, result.uploaded)
        assertEquals(1, result.problems.size)
        assertEquals(3, store.elements.getValue("n1").version)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aNodeKnownToBePartOfSomethingIsNotEvenAskedAbout() {
        answer("77")
        answer("4")
        answer()

        val (result, _) = upload(Poi(bakery(isMember = true), today, moved = newPlace))

        val sent = requests()
        assertEquals(
            listOf("PUT /api/0.6/changeset/create", "PUT /api/0.6/node/1", "PUT /api/0.6/changeset/77/close"),
            sent.lines(),
        )
        assertTrue(sent[1].body.readUtf8().contains("""lat="48.8570000" lon="2.3520000""""))
        assertEquals(1, result.problems.size)
    }

    @Test
    fun aConflictingMoveIsRedoneOnTheFreshVersion() {
        answer("77")
        answer(noWays)
        answer("Version mismatch: Provided 3, server had: 4 of Node 1", code = 409)
        // Somebody renamed it in the meantime and left it where it was.
        answer(nodeXml(4, bakeryTags + ("name" to "Dupont et fils")))
        answer("5")
        answer()

        val (result, store) = upload(Poi(bakery(), today, moved = newPlace))

        val sent = requests()
        assertEquals(
            listOf(
                "PUT /api/0.6/changeset/create", "GET /api/0.6/node/1/ways", "PUT /api/0.6/node/1",
                "GET /api/0.6/node/1", "PUT /api/0.6/node/1", "PUT /api/0.6/changeset/77/close",
            ),
            sent.lines(),
        )
        val second = sent[4].body.readUtf8()
        assertTrue(second, second.contains("""version="4" lat="48.8571000" lon="2.3530000""""))
        assertTrue("their change is kept", second.contains("""<tag k="name" v="Dupont et fils"/>"""))
        assertEquals(1, result.uploaded)
        assertEquals(5, store.elements.getValue("n1").version)
        assertEquals(2.353, store.elements.getValue("n1").lon, 0.0)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aMoveTheServerAlreadyHasIsDroppedSilently() {
        answer("77")
        answer(noWays)
        answer("conflict", code = 409)
        // Somebody else put it in the very same place.
        answer(nodeXml(4, bakeryTags, lat = "48.8571", lon = "2.353"))
        answer()

        val (result, store) = upload(Poi(bakery(), emptyMap(), moved = newPlace))

        assertEquals(UploadResult(77, 0, emptyList()), result)
        assertEquals(4, store.elements.getValue("n1").version)
        assertEquals(48.8571, store.elements.getValue("n1").lat, 0.0)
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun aMovedNodeThatIsGoneIsForgotten() {
        answer("77")
        answer("gone", code = 410)
        answer()

        val (result, store) = upload(Poi(bakery(), today, moved = newPlace))

        assertEquals(0, result.uploaded)
        assertEquals(1, result.problems.size)
        assertTrue(store.elements.isEmpty())
        assertTrue(store.edits.isEmpty())
    }

    @Test
    fun nothingPendingMeansNoRequestAtAll() {
        val (result, _) = upload()
        assertEquals(UploadResult(null, 0, emptyList()), result)
        assertEquals(0, server.requestCount)
    }
}
