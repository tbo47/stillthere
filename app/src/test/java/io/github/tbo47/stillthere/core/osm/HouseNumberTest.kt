package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseNumberTest {

    @Test
    fun aNumberIsWrittenAsItIs() {
        assertEquals("55", HouseNumbers.text("55"))
        assertEquals("67 bis", HouseNumbers.text("67 bis"))
        assertEquals("14b", HouseNumbers.text(" 14b "))
        assertEquals("1234/5", HouseNumbers.text("1234/5"))
    }

    @Test
    fun aListIsWrittenAsItsFirstAndLast() {
        assertEquals("1–5", HouseNumbers.text("1;3;5"))
        assertEquals("12–14", HouseNumbers.text("12, 14"))
        assertEquals("7", HouseNumbers.text("7;"))
    }

    @Test
    fun nothingIsWrittenForNothing() {
        assertNull(HouseNumbers.text(null))
        assertNull(HouseNumbers.text(""))
        assertNull(HouseNumbers.text("  "))
        assertNull(HouseNumbers.text(";"))
    }

    @Test
    fun aLongTextIsCut() {
        assertEquals("1234567890", HouseNumbers.text("1234567890"))
        assertEquals("123456789…", HouseNumbers.text("12345678901"))
        assertEquals("Bâtiment…", HouseNumbers.text("Bâtiment principal"))
    }

    @Test
    fun onlyTheTagCounts() {
        assertTrue(HouseNumbers.has(mapOf("addr:housenumber" to "5")))
        assertFalse(HouseNumbers.has(mapOf("addr:street" to "Rue de Rivoli", "addr:housename" to "Villa")))
    }

    /**
     * What a download of a street in Paris looks like: the numbers are nodes without a street
     * (an `associatedStreet` relation names it), which is what the tiles of the street map drop.
     */
    private val mapXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <osm version="0.6">
          <node id="1" version="1" lat="48.8573390" lon="2.3008680">
            <tag k="addr:housenumber" v="55"/>
            <tag k="source" v="cadastre-dgi-fr"/>
          </node>
          <node id="2" version="1" lat="48.8573990" lon="2.3007750"><tag k="addr:housenumber" v="53"/></node>
          <node id="3" version="2" lat="48.8573657" lon="2.3008946">
            <tag k="amenity" v="cafe"/><tag k="name" v="Il Angelo"/><tag k="addr:housenumber" v="55"/>
          </node>
          <node id="4" version="1" lat="48.8510000" lon="2.3410000"/>
          <node id="5" version="1" lat="48.8520000" lon="2.3430000"/>
          <node id="6" version="1" lat="48.8510000" lon="2.3430000"/>
          <node id="7" version="1" lat="48.8574000" lon="2.3009000"><tag k="addr:street" v="Avenue Bosquet"/></node>
          <way id="10" version="1">
            <nd ref="4"/><nd ref="5"/><nd ref="6"/><nd ref="4"/>
            <tag k="building" v="yes"/><tag k="addr:housenumber" v="2;4"/>
          </way>
          <way id="11" version="1">
            <nd ref="4"/><nd ref="999"/>
            <tag k="addr:interpolation" v="odd"/>
          </way>
          <way id="12" version="1">
            <nd ref="998"/><nd ref="999"/>
            <tag k="building" v="yes"/><tag k="addr:housenumber" v="8"/>
          </way>
        </osm>
    """.trimIndent()

    private fun download(): List<OsmElement> =
        OsmXmlParser.parse(mapXml.byteInputStream()) { PoiKind.isPoi(it) || HouseNumbers.has(it) }

    @Test
    fun aDownloadKeepsThePoisAndTheObjectsWithANumber() {
        assertEquals(listOf("n1", "n2", "n3", "w10", "w12"), download().map { it.key })
    }

    @Test
    fun theNumbersOfADownloadStandWhereTheirObjectsAre() {
        val numbers = HouseNumbers.of(download(), PoiKind::isPoi)

        assertEquals(listOf("n1" to "55", "n2" to "53", "w10" to "2–4"), numbers.map { it.key to it.text })
        assertEquals(48.857339, numbers[0].lat, 1e-9)
        assertEquals(2.300868, numbers[0].lon, 1e-9)
        // The middle of the building.
        assertEquals(48.8515, numbers[2].lat, 1e-9)
        assertEquals(2.342, numbers[2].lon, 1e-9)
    }

    @Test
    fun aPoiDoesNotGiveItsNumber() {
        assertFalse(HouseNumbers.of(download(), PoiKind::isPoi).any { it.key == "n3" })
    }

    @Test
    fun anObjectWithoutAPositionGivesNone() {
        // Way 12: none of its nodes came with the download.
        assertFalse(HouseNumbers.of(download(), PoiKind::isPoi).any { it.key == "w12" })
    }

    private fun node(id: Long, lat: Double, lon: Double, vararg tags: Pair<String, String>) =
        OsmElement(OsmType.NODE, id, 1, mapOf(*tags), lat, lon)

    private fun way(id: Long, lat: Double, lon: Double, vararg tags: Pair<String, String>) =
        OsmElement(OsmType.WAY, id, 1, mapOf(*tags), lat, lon)

    private fun keys(vararg elements: OsmElement) = HouseNumbers.of(elements.toList(), PoiKind::isPoi).map { it.key }

    private val gips = "addr:street" to "Gipsstraße"

    /** 0.0001 degrees of latitude are 11 m. */
    @Test
    fun anAddressOnSeveralObjectsIsWrittenOnce() {
        assertEquals(
            listOf("n2"),
            keys(
                way(1, 52.5262, 13.4030, "building" to "yes", "addr:housenumber" to "18", gips),
                // The door, 22 m from the middle of the building.
                node(2, 52.5264, 13.4030, "addr:housenumber" to "18", gips, "entrance" to "yes"),
                // A ticket machine in front of it.
                node(3, 52.5265, 13.4030, "addr:housenumber" to "18", gips, "amenity" to "vending_machine",
                    "vending" to "parking_tickets", "operator" to "Bezirksamt Mitte"),
            ),
        )
    }

    @Test
    fun ofTwoAlikeTheNodeIsTakenAndThenTheLowerId() {
        assertEquals(
            listOf("n7"),
            keys(
                way(5, 52.5262, 13.4030, "addr:housenumber" to "18", gips),
                node(9, 52.5263, 13.4030, "addr:housenumber" to "18", gips),
                node(7, 52.5264, 13.4030, "addr:housenumber" to "18", gips),
            ),
        )
    }

    @Test
    fun anotherNumberOrAnotherStreetIsAnotherAddress() {
        assertEquals(
            listOf("n1", "n2", "n3"),
            keys(
                node(1, 52.5262, 13.4030, "addr:housenumber" to "18", gips),
                node(2, 52.5263, 13.4030, "addr:housenumber" to "18A", gips),
                node(3, 52.5264, 13.4030, "addr:housenumber" to "18", "addr:street" to "Rosenthaler Straße"),
            ),
        )
    }

    @Test
    fun withoutAStreetNothingIsTakenForTheSameAddress() {
        // A corner in Paris: number 18 of two streets, a few metres apart, neither naming its street.
        assertEquals(
            listOf("n1", "n2", "n3"),
            keys(
                node(1, 48.8573, 2.3008, "addr:housenumber" to "18"),
                node(2, 48.8574, 2.3008, "addr:housenumber" to "18"),
                node(3, 48.8575, 2.3008, "addr:housenumber" to "18", "addr:street" to "Avenue Bosquet"),
            ),
        )
    }

    @Test
    fun theSameAddressFarAwayIsWrittenAgain() {
        // 0.001 degrees of latitude are 111 m.
        assertEquals(
            listOf("n1", "n2"),
            keys(
                node(1, 52.5262, 13.4030, "addr:housenumber" to "18", gips),
                node(2, 52.5272, 13.4030, "addr:housenumber" to "18", gips),
            ),
        )
    }

    @Test
    fun aPlaceCountsAsAStreet() {
        assertEquals(
            listOf("n1"),
            keys(
                node(1, 52.5262, 13.4030, "addr:housenumber" to "3", "addr:place" to "Am Hof"),
                node(2, 52.5263, 13.4030, "addr:housenumber" to "3", "addr:place" to "Am Hof", "barrier" to "gate"),
            ),
        )
    }
}
