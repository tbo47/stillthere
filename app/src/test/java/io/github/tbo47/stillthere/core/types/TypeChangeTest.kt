package io.github.tbo47.stillthere.core.types

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exchanging the tags that say what an object is, and nothing else. */
class TypeChangeTest {

    private val supermarket = PoiTypes.find("shop=supermarket")!!.tags

    @Test
    fun onlyTheKindOfPlaceIsExchanged() {
        val restaurant = mapOf(
            "addr:street" to "Rue de Rivoli", "amenity" to "restaurant", "building" to "yes",
            "cuisine" to "french", "name" to "Chez Lila",
        )
        val after = TypeChange.apply(restaurant, supermarket)
        assertEquals(restaurant - "amenity" + ("shop" to "supermarket"), after)
        assertEquals("in the old one's place", listOf("addr:street", "shop", "building", "cuisine", "name"), after.keys.toList())
    }

    @Test
    fun whatOnlyCompletesTheOldTypeGoesWithIt() {
        val pharmacy = mapOf("amenity" to "pharmacy", "healthcare" to "pharmacy", "level" to "0")
        assertEquals(mapOf("level" to "0", "shop" to "supermarket"), TypeChange.apply(pharmacy, supermarket))
        val dentist = PoiTypes.find("amenity=dentist")!!.tags
        assertEquals(dentist + ("level" to "0"), TypeChange.apply(pharmacy, dentist))

        val nursingHome = PoiTypes.ALL.first { it.label == "Nursing home" }.tags
        val general = PoiTypes.find("amenity=social_facility")!!.tags
        assertEquals(general, TypeChange.apply(nursingHome, general))
        assertEquals(nursingHome, TypeChange.apply(general, nursingHome))

        val nailSalon = PoiTypes.ALL.first { it.label == "Nail salon" }.tags
        val beautySalon = PoiTypes.find("shop=beauty")!!.tags
        assertEquals(nailSalon, TypeChange.apply(beautySalon + ("beauty" to "waxing"), nailSalon))
        assertEquals(beautySalon, TypeChange.apply(nailSalon, beautySalon))
        assertEquals(supermarket + ("level" to "0"), TypeChange.apply(nailSalon + ("level" to "0"), supermarket))
        assertFalse("still a beauty salon", TypeChange.isAnotherType(beautySalon, nailSalon))
    }

    @Test
    fun aClosedPlaceIsOpenAgainAsSomethingElse() {
        val closed = mapOf("disused:amenity" to "cafe", "disused:shop" to "books", "disused" to "yes", "level" to "0")
        assertEquals(supermarket + ("level" to "0"), TypeChange.apply(closed, supermarket))
    }

    @Test
    fun aSecondKindOfPlaceStaysUnlessItWouldHideTheNewOne() {
        val bank = PoiTypes.find("amenity=bank")!!.tags
        val bookCafe = mapOf("amenity" to "cafe", "shop" to "books")
        assertEquals(mapOf("amenity" to "bank", "shop" to "books"), TypeChange.apply(bookCafe, bank))
        // A shop comes before an office: the object would go on being shown as a bookshop.
        assertEquals(mapOf("office" to "insurance"), TypeChange.apply(bookCafe, mapOf("office" to "insurance")))
        // No kind of place to visit, so nothing of the old business either.
        val listed = mapOf("historic" to "building", "shop" to "gift")
        assertEquals(
            mapOf("historic" to "building", "office" to "insurance"),
            TypeChange.apply(listed, mapOf("office" to "insurance")),
        )
    }

    @Test
    fun theOldTypeAgainGivesTheOldTags() {
        val tags = mapOf("amenity" to "restaurant", "name" to "Chez Lila", "cuisine" to "french")
        assertEquals(tags, TypeChange.apply(tags, PoiTypes.find("amenity=restaurant")!!.tags))
    }

    @Test
    fun anotherType() {
        fun another(before: Map<String, String>, after: Map<String, String>) = TypeChange.isAnotherType(before, after)
        val cafe = mapOf("amenity" to "cafe")
        assertTrue(another(cafe, supermarket))
        assertTrue(another(cafe, mapOf("amenity" to "bar")))
        assertTrue(another(mapOf("disused:amenity" to "cafe"), supermarket))
        assertTrue("a closed shop beside what is there now", another(mapOf("shop" to "books"), cafe + ("disused:shop" to "books")))

        assertFalse(another(cafe, cafe + ("name" to "Lila")))
        assertFalse("closed", another(cafe, mapOf("disused:amenity" to "cafe")))
        assertFalse("open again", another(mapOf("disused:amenity" to "cafe"), cafe))
        assertFalse("more exact", another(mapOf("shop" to "yes"), mapOf("shop" to "clothes")))
        assertFalse("one more", another(mapOf("shop" to "bakery"), mapOf("shop" to "pastry;bakery")))
        assertFalse("a second kind", another(mapOf("shop" to "books"), cafe + ("shop" to "books")))
        assertFalse("nothing is known of a POI without a type", another(cafe, mapOf("name" to "Lila")))
    }

    @Test
    fun theMainTag() {
        assertEquals("shop=books", TypeChange.mainTag(mapOf("disused:shop" to "books", "name" to "x")))
        assertNull(TypeChange.mainTag(mapOf("name" to "x")))
    }
}
