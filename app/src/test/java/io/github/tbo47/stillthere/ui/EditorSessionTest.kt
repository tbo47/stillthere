package io.github.tbo47.stillthere.ui

import io.github.tbo47.stillthere.core.cuisine.Cuisine
import io.github.tbo47.stillthere.core.nsi.NsiIndex
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.OsmType
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.types.PoiTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    // ---- cuisine from the name of a new POI ----

    private fun newPoi(tags: Map<String, String> = mapOf("amenity" to "restaurant")) =
        EditorSession(Poi(OsmElement.newNode(LatLon(48.85, 2.35)), tags))

    @Test
    fun theNameOfANewPlaceSetsItsCuisine() {
        val s = newPoi()
        s.setName("Crêperie du Port")
        assertEquals("crepe", s.tags["cuisine"])
        s.setName("Le Bistrot")
        assertEquals("french", s.tags["cuisine"])
        s.setName("Chez Lila")
        assertFalse("cuisine" in s.tags)
    }

    @Test
    fun aCuisineChosenByHandIsLeftAlone() {
        val s = newPoi()
        s.setName("Bistro")
        s.toggleCuisine("italian")
        s.setName("Chez Lila")
        assertEquals("french;italian", s.tags["cuisine"])
        val t = newPoi(mapOf("amenity" to "restaurant", "cuisine" to "pizza"))
        t.setName("Bistro")
        assertEquals("pizza", t.tags["cuisine"])
    }

    @Test
    fun onlyNewPlacesThatServeFood() {
        val existing = session(mapOf("amenity" to "restaurant"))
        existing.setName("Le Bistrot")
        assertFalse("cuisine" in existing.tags)
        val shop = newPoi(mapOf("shop" to "clothes"))
        shop.setName("Le Bistrot")
        assertFalse("cuisine" in shop.tags)
    }

    // ---- another kind of place ----

    private val supermarket = PoiTypes.find("shop=supermarket")!!.tags

    private val restaurant = mapOf(
        "addr:street" to "Rue de Rivoli", "amenity" to "restaurant", "cuisine" to "french", "name" to "Chez Lila",
        "opening_hours" to "Mo-Su 12:00-23:00", "takeaway" to "yes", "wheelchair" to "yes",
    )

    private fun brand(name: String) = index.items.first { it.displayName == name }

    @Test
    fun anotherBusinessTakesEverythingOfTheOldOneWithIt() {
        val s = session(restaurant)
        s.changeType(supermarket)
        assertEquals(ObsoleteReason.OTHER_TYPE, s.obsoleteReason)
        assertEquals(setOf("cuisine", "name", "opening_hours", "takeaway"), s.obsoleteTags.keys)
        s.removeObsolete()
        assertEquals(
            mapOf("addr:street" to "Rue de Rivoli", "shop" to "supermarket", "wheelchair" to "yes"),
            s.tags,
        )
        s.setName("Carrefour")
        assertTrue("asked once", s.obsoleteTags.isEmpty())
    }

    @Test
    fun aCorrectedTypeKeepsTheRest() {
        val s = session(restaurant)
        s.changeType(PoiTypes.find("amenity=fast_food")!!.tags)
        s.keepObsolete()
        assertEquals(restaurant + ("amenity" to "fast_food"), s.tags)
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun aNewNameAfterTheNewTypeIsUpToDate() {
        val s = session(restaurant)
        s.changeType(supermarket)
        s.setName("Carrefour")
        assertEquals(ObsoleteReason.OTHER_NAME, s.obsoleteReason)
        assertEquals(setOf("cuisine", "opening_hours", "takeaway"), s.obsoleteTags.keys)
    }

    @Test
    fun aConfirmedNameLeavesOnlyWhatDoesNotFitTheNewType() {
        val s = session(restaurant)
        s.changeType(supermarket)
        s.setName("Chez Lila Traiteur")
        assertEquals(ObsoleteReason.SAME_BUSINESS, s.obsoleteReason)
        assertEquals(setOf("cuisine", "takeaway"), s.obsoleteTags.keys)
    }

    @Test
    fun aPlaceWithoutANameIsAskedAboutToo() {
        val s = session(restaurant - "name")
        s.changeType(supermarket)
        s.setName("Carrefour")
        assertEquals(setOf("cuisine", "opening_hours", "takeaway"), s.obsoleteTags.keys)
    }

    @Test
    fun aTypeEditedByHandIsNoticedToo() {
        val s = session(restaurant)
        s.setTag("amenity", "shop", "supermarket")
        assertEquals(ObsoleteReason.OTHER_TYPE, s.obsoleteReason)
        assertTrue("cuisine" in s.obsoleteTags)
    }

    @Test
    fun aNewReasonIsAskedAboutAgain() {
        val s = session(restaurant)
        s.setName("Sushi Daily")
        s.keepObsolete()
        s.changeType(supermarket)
        assertEquals(setOf("cuisine", "opening_hours", "takeaway"), s.obsoleteTags.keys)
    }

    @Test
    fun aClosedPlaceGetsItsNextTenant() {
        val s = session(restaurant)
        s.toggleDisused()
        s.changeType(supermarket)
        assertEquals(restaurant - "amenity" + ("shop" to "supermarket"), s.tags)
        s.toggleDisused()
        assertEquals("supermarket", s.tags["disused:shop"])
        s.changeType(PoiTypes.find("shop=bakery")!!.tags)
        assertEquals("bakery", s.tags["shop"])
        assertFalse("disused:shop" in s.tags)
    }

    @Test
    fun aBrandGivesTypeAndName() {
        val s = session(restaurant - "cuisine")
        s.changeType(brand("Burger Bros"))
        assertNull(s.pendingSuggestion)
        assertEquals("Burger Bros", s.name)
        assertEquals("fast_food", s.tags["amenity"])
        assertEquals("Q200", s.tags["brand:wikidata"])
        assertEquals("burger came with the brand, takeaway fits", setOf("opening_hours"), s.obsoleteTags.keys)
    }

    @Test
    fun aBrandThatOverwritesSomethingIsConfirmedFirst() {
        val s = session(restaurant)
        s.changeType(brand("Burger Bros"))
        assertEquals(restaurant, s.tags)
        assertEquals("not the type, which was asked for", listOf("cuisine"), s.pendingSuggestion!!.replacements.map { it.key })
        s.dismissPendingSuggestion()
        assertEquals(restaurant, s.tags)
        s.changeType(brand("Burger Bros"))
        s.confirmPendingSuggestion()
        assertEquals("burger", s.tags["cuisine"])
        assertNull(s.pendingSuggestion)
    }

    @Test
    fun theBrandOfTheNameConfirmsTheBusiness() {
        val s = session(mapOf("amenity" to "cafe", "name" to "Burger Bros", "opening_hours" to "24/7"))
        s.changeType(brand("Burger Bros"))
        assertEquals("fast_food", s.tags["amenity"])
        assertTrue(s.obsoleteTags.isEmpty())
    }

    @Test
    fun aSlipInTheListLeavesNothingBehind() {
        val s = session(restaurant)
        s.changeType(brand("Burger Bros"))
        s.confirmPendingSuggestion()
        s.setTag(null, "level", "1")
        s.changeType(supermarket)
        assertEquals(restaurant - "amenity" + mapOf("shop" to "supermarket", "level" to "1"), s.tags)
        assertTrue("name" in s.obsoleteTags)
        s.changeType(PoiTypes.find("amenity=restaurant")!!.tags)
        assertEquals(restaurant + ("level" to "1"), s.tags)
        assertTrue(s.obsoleteTags.isEmpty())
        s.removeTag("level")
        assertFalse(s.isDirty)
    }

    @Test
    fun theCuisineChipsFollowTheType() {
        val s = session(mapOf("shop" to "books"))
        s.changeType(PoiTypes.find("amenity=cafe")!!.tags)
        assertEquals(Cuisine.quickPicks(mapOf("amenity" to "cafe"), null), s.cuisineChips)
    }

    @Test
    fun aNewPoiGetsAnotherTypeWithoutQuestions() {
        val s = newPoi()
        s.setName("Le Bistrot")
        assertEquals("french", s.tags["cuisine"])
        s.changeType(supermarket)
        assertEquals(mapOf("name" to "Le Bistrot", "shop" to "supermarket"), s.tags)
        assertTrue(s.obsoleteTags.isEmpty())
        s.changeType(PoiTypes.find("amenity=restaurant")!!.tags)
        assertEquals(mapOf("name" to "Le Bistrot", "amenity" to "restaurant", "cuisine" to "french"), s.tags)
    }

    @Test
    fun theBrandANewPoiStartedWithIsTakenBack() {
        val s = newPoi(brand("Burger Bros").tags)
        s.changeType(supermarket)
        assertEquals(supermarket, s.tags)
    }

    @Test
    fun aCuisineChosenForANewPoiIsAskedAbout() {
        val s = newPoi()
        s.toggleCuisine("italian")
        s.changeType(supermarket)
        assertEquals(ObsoleteReason.SAME_BUSINESS, s.obsoleteReason)
        assertEquals(setOf("cuisine"), s.obsoleteTags.keys)
    }
}
