package io.github.tbo47.stillthere.ui

import io.github.tbo47.stillthere.core.nsi.NsiIndex
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.OsmType
import io.github.tbo47.stillthere.core.osm.Poi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The question about leftover tags as the editor asks it, from typing the name to the answer. */
class EditorSessionTest {

    private val downloaded = mapOf(
        "amenity" to "fast_food",
        "brand" to "McDonald's",
        "brand:wikidata" to "Q38076",
        "cuisine" to "burger",
        "name" to "McDo",
        "opening_hours" to "Mo-Su 10:00-23:00",
        "website" to "https://old.example",
    )

    private val index = NsiIndex.load(
        sequenceOf(
            """{"format":1,"matchGroups":{}}""",
            """{"n":"McDonald's","k":"amenity","v":"fast_food","t":{"amenity":"fast_food","brand":"McDonald's","brand:wikidata":"Q38076","cuisine":"burger","name":"McDonald's"},"i":["001"]}""",
            """{"n":"Burger Bros","k":"amenity","v":"fast_food","t":{"amenity":"fast_food","brand":"Burger Bros","brand:wikidata":"Q200","cuisine":"burger","name":"Burger Bros"},"i":["001"],"m":["bibi"]}""",
        ),
        codes = setOf("001"),
        lat = 48.85,
        lon = 2.35,
    )

    private fun session(tags: Map<String, String> = downloaded, changes: Map<String, String?> = emptyMap()) =
        EditorSession(Poi(element(tags), changes)).also { it.nsi = index }

    private fun element(tags: Map<String, String>) =
        OsmElement(type = OsmType.NODE, id = 1, version = 1, lat = 48.85, lon = 2.35, tags = tags)

    @Test
    fun nothingIsAskedBeforeTheNameChanges() {
        assertTrue(session().obsoleteTags.isEmpty())
    }

    @Test
    fun removingTakesTheTickedTagsOnlyAndAsksOnce() {
        val s = session()
        s.setName("Chez Lila")
        assertEquals(
            setOf("brand", "brand:wikidata", "cuisine", "opening_hours", "website"),
            s.obsoleteTags.keys,
        )
        s.toggleKept("cuisine")
        s.removeObsolete()
        assertEquals(mapOf("amenity" to "fast_food", "cuisine" to "burger", "name" to "Chez Lila"), s.tags)
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun keepingChangesNothingAndIsNotAskedAgain() {
        val s = session()
        s.setName("Chez Lila")
        s.keepObsolete()
        assertEquals(downloaded + ("name" to "Chez Lila"), s.tags)
        s.setName("Chez Lola")
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun typingTheOldNameBackTakesTheQuestionAway() {
        val s = session()
        s.setName("Chez Lila")
        assertFalse(s.obsoleteTags.isEmpty())
        s.setName("McDo")
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun anotherNameOfTheSameBrandIsTheSameBusiness() {
        val s = session()
        s.setName("McDonald's")
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun theSameBrandIsAlsoKnownByTwoOfItsNames() {
        val s = session(downloaded - "brand" - "brand:wikidata" + ("name" to "Bibi"))
        s.setName("Burger Bros")
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun aPickedBrandVouchesForItsOwnTags() {
        val s = session()
        s.setName("burger br")
        s.pick(s.suggestions.single())
        s.confirmPendingSuggestion()
        assertEquals("Burger Bros", s.name)
        assertEquals(setOf("opening_hours", "website"), s.obsoleteTags.keys)
    }

    @Test
    fun aNewNameSavedEarlierIsNotAskedAboutAgain() {
        assertTrue(session(changes = mapOf("name" to "Chez Lila")).obsoleteTags.isEmpty())
    }
}
