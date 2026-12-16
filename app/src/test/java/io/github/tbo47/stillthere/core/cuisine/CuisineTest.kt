package io.github.tbo47.stillthere.core.cuisine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CuisineTest {

    @Test
    fun offeredForPlacesThatServeFood() {
        assertTrue(Cuisine.appliesTo(mapOf("amenity" to "restaurant")))
        assertTrue(Cuisine.appliesTo(mapOf("amenity" to "fast_food", "name" to "Chez Nous")))
        assertTrue(Cuisine.appliesTo(mapOf("amenity" to "cafe")))
        assertTrue(Cuisine.appliesTo(mapOf("amenity" to "food_court")))
        assertTrue("a closed restaurant is still a restaurant", Cuisine.appliesTo(mapOf("disused:amenity" to "restaurant")))
        assertFalse(Cuisine.appliesTo(mapOf("amenity" to "bank")))
        assertFalse(Cuisine.appliesTo(mapOf("shop" to "bakery")))
        assertFalse(Cuisine.appliesTo(mapOf("name" to "Nothing")))
    }

    @Test
    fun valuesAreSeparatedBySemicolons() {
        assertEquals(listOf("italian", "pizza"), Cuisine.parse("italian;pizza"))
        assertEquals(listOf("italian", "pizza"), Cuisine.parse(" italian ; pizza;;italian"))
        assertEquals(emptyList<String>(), Cuisine.parse(null))
        assertEquals(emptyList<String>(), Cuisine.parse(" ; "))
        assertEquals("italian;pizza", Cuisine.format(listOf("italian", "pizza")))
    }

    @Test
    fun togglingAddsAtTheEndAndRemoves() {
        val plain = mapOf("amenity" to "restaurant")
        val pizza = Cuisine.toggle(plain, "pizza")
        assertEquals("pizza", pizza["cuisine"])
        val both = Cuisine.toggle(pizza, "italian")
        assertEquals("pizza;italian", both["cuisine"])
        assertEquals("italian", Cuisine.toggle(both, "pizza")["cuisine"])
        // The last one out takes the tag with it.
        assertEquals(plain, Cuisine.toggle(pizza, "pizza"))
        // A value the list does not know is handled like any other.
        assertEquals("savoyard;pizza", Cuisine.toggle(mapOf("cuisine" to "savoyard"), "pizza")["cuisine"])
    }

    @Test
    fun labelsAreReadable() {
        assertEquals("Burger", Cuisine.label("burger"))
        assertEquals("Fish and chips", Cuisine.label("fish_and_chips"))
        assertEquals("Tex-Mex", Cuisine.label("tex-mex"))
        assertEquals("Crêpe", Cuisine.label("crepe"))
        assertEquals("Savoyard", Cuisine.label("savoyard")) // not in the list
    }

    @Test
    fun typedValuesBecomeTagValues() {
        assertEquals("savoyard", Cuisine.normalize("  Savoyard "))
        assertEquals("sri_lankan", Cuisine.normalize("Sri  Lankan"))
        assertEquals("a_b", Cuisine.normalize("a;b"))
        assertNull(Cuisine.normalize("  ;  "))
    }

    @Test
    fun theListHasNoRepeatsAndOnlyTagLikeValues() {
        val values = Cuisine.OPTIONS.map { it.value }
        assertEquals(values.size, values.toSet().size)
        assertTrue(values.all { Regex("[a-z][a-z_-]*").matches(it) })
        assertEquals("pizza", values.first())
        assertEquals(CuisineGroup.FOOD, Cuisine.OPTIONS.first { it.value == "burger" }.group)
        assertEquals(CuisineGroup.REGION, Cuisine.OPTIONS.first { it.value == "french" }.group)
    }

    @Test
    fun everySuggestionIsInTheList() {
        val known = Cuisine.OPTIONS.map { it.value }.toSet()
        for (amenity in Cuisine.AMENITIES) {
            val picks = Cuisine.quickPicks(mapOf("amenity" to amenity), countryCode = null, limit = 100)
            assertTrue("$amenity: ${picks - known}", known.containsAll(picks))
            assertEquals(picks.size, picks.toSet().size)
        }
        for ((code, value) in Cuisine.LOCAL) {
            assertTrue("$code: $value", value in known)
            assertEquals(value, Cuisine.localCuisine(code))
        }
    }

    @Test
    fun aRestaurantGetsItsCountrysCuisineFirst() {
        val restaurant = mapOf("amenity" to "restaurant")
        assertEquals(listOf("french", "regional", "pizza"), Cuisine.quickPicks(restaurant, "fr").take(3))
        assertEquals(listOf("italian", "regional", "pizza"), Cuisine.quickPicks(restaurant, "IT").take(3))
        assertEquals(1, Cuisine.quickPicks(restaurant, "it", limit = 100).count { it == "italian" })
        // Unknown country or none: the general list.
        assertEquals("regional", Cuisine.quickPicks(restaurant, "xx").first())
        assertEquals("regional", Cuisine.quickPicks(restaurant, null).first())
        assertEquals(Cuisine.RESTAURANT_QUICK_PICK_COUNT, Cuisine.quickPicks(restaurant, "fr").size)
        assertEquals(Cuisine.QUICK_PICK_COUNT, Cuisine.quickPicks(mapOf("amenity" to "fast_food"), "fr").size)
    }

    @Test
    fun aRestaurantIsOfferedLebaneseAndMoroccan() {
        val restaurant = mapOf("amenity" to "restaurant")
        for (country in listOf("fr", "it", "lb", "ma", null)) {
            val picks = Cuisine.quickPicks(restaurant, country)
            assertTrue("$country: $picks", picks.containsAll(listOf("lebanese", "moroccan")))
        }
        assertEquals("lebanese", Cuisine.toggle(restaurant, "lebanese")["cuisine"])
    }

    @Test
    fun suggestionsDependOnTheKindOfPlace() {
        assertEquals("burger", Cuisine.quickPicks(mapOf("amenity" to "fast_food"), "fr").first())
        assertEquals("coffee_shop", Cuisine.quickPicks(mapOf("amenity" to "cafe"), "fr").first())
        // What the place already has is not suggested again.
        val picks = Cuisine.quickPicks(mapOf("amenity" to "fast_food", "cuisine" to "burger;kebab"), "fr")
        assertFalse("burger" in picks)
        assertFalse("kebab" in picks)
        assertEquals("pizza", picks.first())
    }

    @Test
    fun searchIgnoresCaseAccentsAndKnowsOtherWords() {
        fun found(query: String) = Cuisine.search(query).map { it.value }

        assertEquals("burger", found("Burg").first())
        assertEquals(listOf("crepe"), found("crêp"))
        assertEquals(listOf("crepe"), found("crep"))
        // A later word of the label, the value itself, a synonym.
        assertTrue("fish_and_chips" in found("chips"))
        assertTrue("steak_house" in found("house"))
        assertEquals(listOf("barbecue"), found("bbq"))
        assertEquals(listOf("kebab"), found("döner"))
        assertEquals(listOf("tex-mex"), found("texmex"))
        // The exact label first, then labels that start with what was typed, then the rest.
        assertEquals(listOf("fish", "fish_and_chips"), found("fish"))
        assertEquals(listOf("french", "french_tacos"), found("french"))
        assertEquals(listOf("chicken", "chinese", "fish_and_chips", "friture", "fried_chicken"), found("chi"))
        // Nothing typed: everything; nonsense: nothing.
        assertEquals(Cuisine.OPTIONS.size, found("").size)
        assertEquals(emptyList<String>(), found("zzz"))
    }

    @Test
    fun aNameCanSayWhatIsServed() {
        assertEquals(listOf("crepe"), Cuisine.fromName("Crêperie du Port"))
        assertEquals(listOf("crepe"), Cuisine.fromName("LA CREPERIE"))
        assertEquals(listOf("crepe"), Cuisine.fromName("Crêperie-Grill"))
        assertEquals(listOf("french"), Cuisine.fromName("Le Bistrot d'Antoine"))
        assertEquals(listOf("french"), Cuisine.fromName("Bistro 21"))
        assertEquals(listOf("crepe", "french"), Cuisine.fromName("Crêperie Bistrot Le Bistro"))
        assertEquals(emptyList<String>(), Cuisine.fromName("Bistronomie"))
        assertEquals(emptyList<String>(), Cuisine.fromName("Chez Lila"))
        assertEquals(emptyList<String>(), Cuisine.fromName(null))
    }
}
