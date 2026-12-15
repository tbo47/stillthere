package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a name counts as a completely different one, and which tags are then suspected. */
class ObsoleteTagsTest {

    private fun another(before: String?, after: String?) = NameChange.isAnotherName(before, after)

    @Test
    fun anUnrelatedNameIsAnotherName() {
        assertTrue(another("Chez Paul", "Sushi Daily"))
        assertTrue(another("APC", "Sandro"))
        assertTrue(another("H&M", "C&A"))
        assertTrue(another("Fnac", "Zara"))
        assertTrue(another("喜茶", "星巴克"))
    }

    @Test
    fun theKindOfPlaceAndArticlesAreNotWhatTellsNamesApart() {
        assertTrue(another("Boulangerie Martin", "Boulangerie Dupont"))
        assertTrue(another("Crédit Agricole", "Crédit Mutuel"))
        assertTrue(another("Le Petit Marcel", "Le Dauphin"))
        assertTrue(another("L'Atelier de Julie", "L’Atelier des Fleurs"))
        assertTrue(another("Studio 28", "Studio 54"))
        assertTrue(another("Café Bar", "Café Martin"))
        assertTrue(another("Pharmacie", "Boulangerie"))
    }

    @Test
    fun aCorrectedNameIsTheSameName() {
        assertFalse(another("APC", "A.P.C."))
        assertFalse(another("cafe de la gare", "Café de la Gare"))
        assertFalse(another("Alain Aflelou", "Alain Afflelou"))
        assertFalse(another("Boulangerie Dupond", "Boulangerie Dupont"))
        assertFalse(another("Mc Donald's", "McDonald’s"))
    }

    @Test
    fun aShortenedOrExtendedNameIsTheSameName() {
        assertFalse(another("Restaurant Chez Paul", "Paul"))
        assertFalse(another("Carrefour", "Carrefour City"))
        assertFalse(another("Boulangerie", "Boulangerie Martin"))
        assertFalse(another("Le Café", "Café Martin"))
        assertFalse(another("Boulangerie Martin", "Boulangerie"))
        assertFalse(another("Café Restaurant", "Restaurant Café"))
    }

    @Test
    fun aFirstNameOrNoNameIsNoChange() {
        assertFalse(another(null, "Sandro"))
        assertFalse(another(" ", "Sandro"))
        assertFalse(another("APC", ""))
        assertFalse(another("APC", null))
    }

    private val shop = mapOf(
        "addr:street" to "Rue de Rivoli",
        "brand" to "Alpha",
        "brand:wikidata" to "Q1",
        "check_date" to "2024-01-01",
        "contact:phone" to "+33 1 23 45 67 89",
        "contact:street" to "Rue de Rivoli",
        "level" to "0",
        "name" to "Alpha",
        "name:ja" to "アルファ",
        "opening_hours" to "Mo-Sa 10:00-19:00",
        "opening_hours:signed" to "yes",
        "payment:cash" to "yes",
        "shop" to "clothes",
        "website" to "https://alpha.example",
        "wheelchair" to "yes",
        "wikidata" to "Q2",
    )

    @Test
    fun theBusinessIsSuspectedAndThePremisesAreNot() {
        assertEquals(
            listOf(
                "brand", "brand:wikidata", "contact:phone", "name:ja", "opening_hours",
                "opening_hours:signed", "website", "wikidata",
            ),
            ObsoleteTags.find(shop, shop + ("name" to "Beta")).keys.toList(),
        )
    }

    @Test
    fun whatTheUserHasChangedOrAddedIsNotSuspected() {
        val edited = shop + mapOf(
            "name" to "Beta",
            "opening_hours" to "Mo-Fr 08:00-18:00",
            "contact:instagram" to "https://www.instagram.com/beta",
        ) - "website"
        val found = ObsoleteTags.find(shop, edited).keys
        assertFalse("opening_hours" in found)
        assertFalse("contact:instagram" in found)
        assertFalse("website" in found)
        assertTrue("wikidata" in found)
    }

    @Test
    fun whatTheNewBrandSaysTooIsNotSuspected() {
        val before = mapOf("amenity" to "fast_food", "name" to "Alpha", "cuisine" to "burger", "operator" to "X")
        val after = before + ("name" to "Beta")
        assertEquals(setOf("cuisine", "operator"), ObsoleteTags.find(before, after).keys)
        assertEquals(setOf("operator"), ObsoleteTags.find(before, after, mapOf("cuisine" to "burger")).keys)
    }

    @Test
    fun theStartDateOfABuildingStays() {
        val tags = mapOf("shop" to "clothes", "start_date" to "1890")
        assertEquals(setOf("start_date"), ObsoleteTags.find(tags, tags).keys)
        assertTrue(ObsoleteTags.find(tags + ("building" to "yes"), tags + ("building" to "yes")).isEmpty())
    }

    @Test
    fun keysThatOnlyBeginAlikeAreLeftAlone() {
        val tags = mapOf("phone_booth" to "yes", "contactless" to "yes", "old_name" to "Omega", "not:addr" to "x")
        assertTrue(ObsoleteTags.find(tags, tags).isEmpty())
    }
}
