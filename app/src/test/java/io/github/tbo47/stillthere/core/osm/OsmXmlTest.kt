package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsmXmlTest {

    private val mapXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <osm version="0.6" generator="test">
          <bounds minlat="48.85" minlon="2.34" maxlat="48.86" maxlon="2.35"/>
          <node id="1" visible="true" version="3" timestamp="2024-05-01T10:00:00Z" lat="48.8500000" lon="2.3400000">
            <tag k="shop" v="bakery"/>
            <tag k="name" v="Dupont &amp; Fils"/>
          </node>
          <node id="2" version="1" lat="48.8510000" lon="2.3410000"/>
          <node id="3" version="1" lat="48.8520000" lon="2.3430000"/>
          <node id="4" version="1" lat="48.8510000" lon="2.3430000"/>
          <node id="5" version="2" lat="48.8600000" lon="2.3500000">
            <tag k="amenity" v="bench"/>
          </node>
          <way id="10" version="7" timestamp="2023-01-01T00:00:00Z">
            <nd ref="2"/><nd ref="3"/><nd ref="4"/><nd ref="2"/>
            <tag k="building" v="yes"/>
            <tag k="amenity" v="restaurant"/>
          </way>
          <way id="11" version="1">
            <nd ref="2"/><nd ref="4"/>
          </way>
          <relation id="20" version="2">
            <member type="way" ref="10" role="outer"/>
            <member type="node" ref="5" role=""/>
            <member type="way" ref="999" role="inner"/>
            <tag k="type" v="multipolygon"/>
            <tag k="tourism" v="hotel"/>
          </relation>
        </osm>
    """.trimIndent()

    private fun parse(keep: (Map<String, String>) -> Boolean = { true }) =
        OsmXmlParser.parse(mapXml.byteInputStream(), keep)

    @Test
    fun untaggedElementsAreNotReturned() {
        assertEquals(listOf("n1", "n5", "w10", "r20"), parse().map { it.key })
    }

    @Test
    fun theFilterDecidesWhatIsKept() {
        assertEquals(listOf("n1", "w10", "r20"), parse(PoiKind::isPoi).map { it.key })
    }

    @Test
    fun nodesKeepTheirAttributesAndTags() {
        val node = parse().first { it.key == "n1" }
        assertEquals(3, node.version)
        assertEquals("2024-05-01T10:00:00Z", node.timestamp)
        assertEquals(48.85, node.lat, 1e-9)
        assertEquals(2.34, node.lon, 1e-9)
        assertEquals(mapOf("shop" to "bakery", "name" to "Dupont & Fils"), node.tags)
    }

    @Test
    fun waysSitAtTheCentreOfTheirNodesAndKeepTheirRefs() {
        val way = parse().first { it.key == "w10" }
        assertEquals(listOf(2L, 3L, 4L, 2L), way.nodeRefs)
        assertEquals(48.8515, way.lat, 1e-9)
        assertEquals(2.342, way.lon, 1e-9)
    }

    @Test
    fun relationsUseTheMembersThatWereDownloaded() {
        val relation = parse().first { it.key == "r20" }
        assertEquals(3, relation.members.size)
        assertEquals(OsmMember(OsmType.WAY, 999, "inner"), relation.members[2])
        // Way 10's centre and node 5; the missing way 999 is ignored.
        assertEquals((48.8515 + 48.86) / 2, relation.lat, 1e-9)
        assertEquals((2.342 + 2.35) / 2, relation.lon, 1e-9)
    }

    @Test
    fun whatAWayOrRelationRefersToIsMarked() {
        val byKey = parse().associateBy { it.key }
        // The bakery node stands alone: it can be deleted.
        assertFalse(byKey.getValue("n1").isMember)
        assertTrue(byKey.getValue("n1").canBeDeleted)
        // The bench is a relation member, the restaurant building its outer way.
        assertTrue(byKey.getValue("n5").isMember)
        assertFalse(byKey.getValue("n5").canBeDeleted)
        assertTrue(byKey.getValue("w10").isMember)
        // Nothing refers to the relation, but only nodes are ever deleted.
        assertFalse(byKey.getValue("r20").isMember)
        assertFalse(byKey.getValue("r20").canBeDeleted)
        assertFalse(byKey.getValue("w10").copy(isMember = false).canBeDeleted)
    }

    @Test
    fun aNodeOnAWayIsMarkedEvenThoughItComesFirst() {
        val xml = """
            <osm version="0.6">
              <node id="1" version="1" lat="48.85" lon="2.34"><tag k="shop" v="bakery"/><tag k="entrance" v="main"/></node>
              <node id="2" version="1" lat="48.851" lon="2.341"/>
              <way id="10" version="1"><nd ref="1"/><nd ref="2"/><tag k="building" v="yes"/></way>
            </osm>
        """.trimIndent()
        val bakery = OsmXmlParser.parse(xml.byteInputStream()).first { it.key == "n1" }
        assertTrue(bakery.isMember)
    }

    @Test
    fun aWayFetchedWithoutItsNodesHasNoPosition() {
        val xml = """<osm><way id="10" version="8"><nd ref="2"/><tag k="shop" v="yes"/></way></osm>"""
        val way = OsmXmlParser.parse(xml.byteInputStream()).single()
        assertTrue(way.lat.isNaN())
    }

    @Test
    fun writesANodeUpdate() {
        val node = OsmElement(OsmType.NODE, 1, 3, linkedMapOf("shop" to "bakery", "name" to "A \"B\" <C> & D"), 48.85, 2.34)
        assertEquals(
            """<osm><node changeset="77" id="1" version="3" lat="48.8500000" lon="2.3400000">""" +
                """<tag k="shop" v="bakery"/><tag k="name" v="A &quot;B&quot; &lt;C&gt; &amp; D"/></node></osm>""",
            OsmXmlWriter.element(node, 77),
        )
    }

    @Test
    fun writesWaysAndRelationsWithTheirReferences() {
        val way = OsmElement(OsmType.WAY, 10, 7, mapOf("amenity" to "cafe"), 0.0, 0.0, nodeRefs = listOf(2, 3, 2))
        assertEquals(
            """<osm><way changeset="5" id="10" version="7"><nd ref="2"/><nd ref="3"/><nd ref="2"/>""" +
                """<tag k="amenity" v="cafe"/></way></osm>""",
            OsmXmlWriter.element(way, 5),
        )
        val relation = OsmElement(
            OsmType.RELATION, 20, 2, mapOf("type" to "multipolygon"), 0.0, 0.0,
            members = listOf(OsmMember(OsmType.WAY, 10, "outer")),
        )
        assertEquals(
            """<osm><relation changeset="5" id="20" version="2"><member type="way" ref="10" role="outer"/>""" +
                """<tag k="type" v="multipolygon"/></relation></osm>""",
            OsmXmlWriter.element(relation, 5),
        )
    }

    @Test
    fun whatIsWrittenCanBeReadBack() {
        val node = OsmElement(OsmType.NODE, 1, 3, linkedMapOf("name" to "Tab\there & \"quotes\"\nline"), 48.8566141, 2.3522219)
        val back = OsmXmlParser.parse(OsmXmlWriter.element(node, 1).byteInputStream()).single()
        assertEquals(node.tags, back.tags)
        assertEquals(node.lat, back.lat, 1e-9)
        assertEquals(node.lon, back.lon, 1e-9)
    }

    @Test
    fun writesAChangeset() {
        assertEquals(
            """<osm><changeset><tag k="comment" v="Confirmed 2 POIs"/><tag k="source" v="survey"/></changeset></osm>""",
            OsmXmlWriter.changeset(linkedMapOf("comment" to "Confirmed 2 POIs", "source" to "survey")),
        )
    }

    @Test
    fun boxAroundAPoint() {
        val box = Geo.boxAround(48.85, 2.35, 500.0)
        assertEquals(1000.0, Geo.distanceMeters(box.south, 2.35, box.north, 2.35), 5.0)
        assertEquals(1000.0, Geo.distanceMeters(48.85, box.west, 48.85, box.east), 5.0)
        assertTrue(box.contains(Geo.boxAround(48.85, 2.35, 100.0)))
        assertEquals("2.3431743,48.8455084,2.3568257,48.8544916", box.toApiString())
    }

    @Test
    fun aBoxGrowsAroundItsMiddle() {
        val box = BBox(west = 2.0, south = 48.0, east = 2.4, north = 48.2)
        val grown = box.grown(0.5)
        assertEquals(1.8, grown.west, 1e-9)
        assertEquals(2.6, grown.east, 1e-9)
        assertEquals(47.9, grown.south, 1e-9)
        assertEquals(48.3, grown.north, 1e-9)
        assertEquals(48.1, box.center.lat, 1e-9)
        assertEquals(2.2, box.center.lon, 1e-9)
        assertEquals(box.center.lat, grown.center.lat, 1e-9)
        assertEquals(box.center.lon, grown.center.lon, 1e-9)
        assertTrue(grown.contains(box))
        // Not beyond the ends of the world.
        val whole = BBox(-180.0, -90.0, 180.0, 90.0)
        assertEquals(whole, whole.grown(0.5))
    }

    @Test
    fun aListCutOffBeyondTheCornersOfTheViewHoldsAllOfTheView() {
        val view = BBox(west = 2.0, south = 48.0, east = 2.2, north = 48.1)
        val middle = view.center
        val corner = Geo.nearness(middle, view.north, view.east)
        assertTrue(Geo.reaches(view, corner))
        assertTrue(Geo.reaches(view, corner * 1.01))
        assertFalse(Geo.reaches(view, corner * 0.99))
        assertFalse("nothing found: nothing is known to be complete", Geo.reaches(view, 0.0))
        // East to west counts for less than north to south, as it does on the ground.
        assertTrue(Geo.nearness(middle, middle.lat, middle.lon + 0.1) < Geo.nearness(middle, middle.lat + 0.1, middle.lon))
        assertEquals(0.0, Geo.nearness(middle, middle.lat, middle.lon), 0.0)
    }
}
