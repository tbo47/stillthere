package io.github.tbo47.stillthere.core.nsi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recognising a brand by an object's name and completing its tags, against a small index written
 * for the purpose: the brands are invented, so the test does not depend on the data of the day.
 */
class BrandMatchTest {

    private val index = NsiIndex.load(
        sequenceOf(
            """{"format":1,"matchGroups":{"bar":["amenity/bar","amenity/pub","amenity/restaurant"]}}""",
            """{"n":"Frigo Roi","k":"shop","v":"frozen_food","t":{"brand":"Frigo Roi","brand:wikidata":"Q100","name":"Frigo Roi","shop":"frozen_food"},"i":["001"]}""",
            """{"n":"Burger Bros","k":"amenity","v":"fast_food","t":{"amenity":"fast_food","brand":"Burger Bros","brand:wikidata":"Q200","cuisine":"burger","name":"Burger Bros","name:en":"Burger Bros","takeaway":"yes"},"i":["001"],"m":["burger brothers"]}""",
            """{"n":"Au Comptoir","k":"amenity","v":"pub","t":{"amenity":"pub","brand":"Au Comptoir","brand:wikidata":"Q300","name":"Au Comptoir"},"i":["001"]}""",
            """{"n":"Banque Azur","k":"amenity","v":"bank","t":{"amenity":"bank","brand":"Banque Azur","brand:wikidata":"Q400","name":"Banque Azur"},"i":["001"]}""",
            """{"n":"Banque Azur","k":"amenity","v":"atm","t":{"amenity":"atm","brand":"Banque Azur","brand:wikidata":"Q400","name":"Banque Azur","operator":"Banque Azur","operator:wikidata":"Q400"},"i":["001"]}""",
            """{"n":"La Poste Bleue","k":"amenity","v":"post_office","t":{"amenity":"post_office","operator":"La Poste Bleue","operator:wikidata":"Q500"},"i":["001"],"o":1}""",
            """{"n":"Sol","k":"shop","v":"clothes","t":{"brand":"Sol","brand:wikidata":"Q600","name":"Sol","shop":"clothes"},"i":["001"]}""",
            """{"n":"Sol (Spain)","k":"shop","v":"clothes","t":{"brand":"Sol","brand:wikidata":"Q601","name":"Sol","shop":"clothes"},"i":["001"]}""",
            """{"n":"Chez Nous Market","k":"shop","v":"convenience","t":{"brand":"Chez Nous Market","name":"Chez Nous Market","shop":"convenience"},"i":["001"]}""",
            """{"n":"Colis Vert","k":"amenity","v":"post_office","t":{"amenity":"post_office","brand":"Colis Vert","brand:wikidata":"Q700","name":"Colis Vert","operator":"Colis Vert SA","operator:wikidata":"Q701"},"i":["001"]}""",
            """{"n":"Vert Bio","k":"shop","v":"supermarket","t":{"brand":"Vert Bio","brand:wikidata":"Q1000","name":"Vert Bio","organic":"only","shop":"supermarket"},"i":["001"]}""",
            """{"n":"Petit Bio","k":"shop","v":"convenience","t":{"brand":"Petit Bio","brand:wikidata":"Q1001","name":"Petit Bio","organic":"only","shop":"convenience"},"i":["001"]}""",
            """{"n":"Far Away Mart","k":"shop","v":"supermarket","t":{"brand":"Far Away Mart","brand:wikidata":"Q800","name":"Far Away Mart","shop":"supermarket"},"i":["us"]}""",
            """{"n":"Thé Vert","k":"shop","v":"tea","t":{"brand":"Thé Vert","brand:wikidata":"Q900","name":"Thé Vert","opening_hours":"24/7","shop":"tea"},"i":["001"],"p":["^opening_hours$","^brand$"]}""",
        ),
        codes = setOf("001", "fr"),
        lat = 48.85,
        lon = 2.35,
    )

    private fun keys(match: BrandMatch?) = match!!.changes.map { it.key }

    @Test
    fun aNameReadInCapitalsIsWrittenLikeTheBrand() {
        val brands = NsiIndex.load(
            sequenceOf(
                """{"format":1,"matchGroups":{}}""",
                """{"n":"KBO","k":"shop","v":"furniture","t":{"brand":"KBO","brand:wikidata":"Q1","name":"KBO","shop":"furniture"},"i":["001"]}""",
                """{"n":"Frigo Roi","k":"shop","v":"frozen_food","t":{"brand":"Frigo Roi","brand:wikidata":"Q2","name":"Frigo Roi","shop":"frozen_food"},"i":["001"]}""",
                """{"n":"Crédit Fermier","k":"amenity","v":"bank","t":{"amenity":"bank","brand":"Crédit Fermier","brand:wikidata":"Q3","name":"Crédit Fermier"},"i":["001"]}""",
                """{"n":"Crédit Fermier","k":"amenity","v":"atm","t":{"amenity":"atm","brand":"Crédit Fermier","brand:wikidata":"Q3"},"i":["001"]}""",
                """{"n":"Chez Lulu’s","k":"amenity","v":"cafe","t":{"amenity":"cafe","brand":"Chez Lulu’s","brand:wikidata":"Q4","name":"Chez Lulu’s"},"i":["001"]}""",
                """{"n":"La Poste Bleue","k":"amenity","v":"post_office","t":{"amenity":"post_office","operator":"La Poste Bleue","operator:wikidata":"Q5"},"i":["001"],"o":1}""",
                """{"n":"T.O.C.","k":"shop","v":"clothes","t":{"brand":"T.O.C.","brand:wikidata":"Q6","name":"T.O.C.","shop":"clothes"},"i":["001"]}""",
                """{"n":"Burger Bros","k":"amenity","v":"fast_food","t":{"amenity":"fast_food","brand":"Burger Bros","brand:wikidata":"Q7","name":"Burger Bros"},"i":["001"],"m":["burger brothers"]}""",
                """{"n":"Aldo","k":"shop","v":"shoes","t":{"brand":"Aldo","brand:wikidata":"Q8","name":"Aldo","shop":"shoes"},"i":["001"]}""",
                """{"n":"ALDO","k":"shop","v":"supermarket","t":{"brand":"ALDO","brand:wikidata":"Q9","name":"ALDO","shop":"supermarket"},"i":["001"]}""",
                """{"n":"Far Away Mart","k":"shop","v":"supermarket","t":{"brand":"Far Away Mart","brand:wikidata":"Q10","name":"Far Away Mart","shop":"supermarket"},"i":["us"]}""",
            ),
            codes = setOf("001", "fr"),
            lat = 48.85,
            lon = 2.35,
        )
        // Only the capitals differ, and what goes with them: accents, the form of the apostrophe.
        assertEquals("KBO", brands.spelling("KBO"))
        assertEquals("Frigo Roi", brands.spelling("FRIGO ROI"))
        assertEquals("Crédit Fermier", brands.spelling("CREDIT FERMIER"))
        assertEquals("Crédit Fermier", brands.spelling("CRÉDIT FERMIER"))
        assertEquals("Chez Lulu’s", brands.spelling("CHEZ LULU'S"))
        assertEquals("by its operator", "La Poste Bleue", brands.spelling("LA POSTE BLEUE"))
        // In capitals in the index too, though not letter for letter: it stays as it was read.
        assertEquals("TOC", brands.spelling("TOC"))
        assertEquals("two brands, two spellings", "ALDO", brands.spelling("ALDO"))
        // Written with other punctuation, or another name of the brand: nothing to go by.
        assertNull(brands.spelling("FRIGO-ROI"))
        assertNull(brands.spelling("BURGER BROTHERS"))
        // Not a name of the index, or not here.
        assertNull(brands.spelling("BOULANGERIE MARTIN"))
        assertNull(brands.spelling("FRIGO"))
        assertNull(brands.spelling("FAR AWAY MART"))
        assertNull(brands.spelling(""))
    }

    @Test
    fun theDeprecatedShopOrganicFitsAnyOrganicShopAndIsReplaced() {
        val tags = mapOf("shop" to "organic", "name" to "Vert Bio")
        val match = index.match(tags)!!
        assertEquals("Vert Bio", match.item.displayName)
        assertEquals(TagChange("shop", "organic", "supermarket"), match.changes.first())
        val after = NsiApply.complete(tags, match, withSpelling = false)
        assertEquals("supermarket", after["shop"])
        assertEquals("only", after["organic"])
        assertEquals("Q1000", after["brand:wikidata"])

        assertEquals("convenience", index.match(mapOf("shop" to "organic", "name" to "Petit Bio"))!!.changes.first().after)
        // Not organic in the index: a shop=organic is no frozen food chain.
        assertNull(index.match(mapOf("shop" to "organic", "name" to "Frigo Roi")))
        // Outside the deprecated tag, the kinds stay apart.
        assertNull(index.match(mapOf("shop" to "health_food", "name" to "Vert Bio")))
        assertNull(index.match(mapOf("shop" to "convenience", "name" to "Vert Bio")))
    }

    @Test
    fun aNameThatIsABrandIsRecognised() {
        val tags = mapOf("shop" to "frozen_food", "name" to "Frigo Roi", "opening_hours" to "Mo-Sa 09:00-19:00")
        val match = index.match(tags)
        assertEquals("Frigo Roi", match!!.item.displayName)
        assertEquals(
            listOf(TagChange("brand", null, "Frigo Roi"), TagChange("brand:wikidata", null, "Q100")),
            match.changes,
        )
        assertNull(match.spelling)
        assertEquals(
            tags + mapOf("brand" to "Frigo Roi", "brand:wikidata" to "Q100"),
            NsiApply.complete(tags, match, withSpelling = false),
        )
    }

    @Test
    fun theNameMustBeTheWholeNameButSpellingDoesNotMatter() {
        fun shop(name: String) = index.match(mapOf("shop" to "frozen_food", "name" to name))
        assertNotNull(shop("frigo-roi"))
        assertNotNull(shop(" FRIGO  ROI "))
        assertNull(shop("Frigo"))
        assertNull(shop("Frigo Roi Express"))
        assertNull(shop("Frigo Rol")) // one letter off is another name
    }

    @Test
    fun theSpellingOfTheIndexIsASeparateChoice() {
        val tags = mapOf("shop" to "frozen_food", "name" to "frigo-roi")
        val match = index.match(tags)!!
        assertEquals("Frigo Roi", match.spelling)
        assertFalse(match.changes.any { it.key == "name" })
        assertEquals("frigo-roi", NsiApply.complete(tags, match, withSpelling = false)["name"])
        assertEquals("Frigo Roi", NsiApply.complete(tags, match, withSpelling = true)["name"])
        // A name the index knows the brand by as well (matchNames) is offered the same way.
        val other = index.match(mapOf("amenity" to "fast_food", "name" to "Burger Brothers"))!!
        assertEquals("Burger Bros", other.spelling)
    }

    @Test
    fun whatTheObjectAlreadySaysIsKept() {
        val tags = mapOf(
            "amenity" to "fast_food", "name" to "Burger Bros",
            "cuisine" to "burger;chicken", "takeaway" to "no", "brand" to "burger bros",
        )
        val match = index.match(tags)!!
        // The brand's own tags are brought in line, the rest is only completed.
        assertEquals(
            listOf(
                TagChange("brand", "burger bros", "Burger Bros"),
                TagChange("brand:wikidata", null, "Q200"),
                TagChange("name:en", null, "Burger Bros"),
            ),
            match.changes,
        )
        val after = NsiApply.complete(tags, match, withSpelling = false)
        assertEquals("burger;chicken", after["cuisine"])
        assertEquals("no", after["takeaway"])
        // Without them, the entry's values are added.
        assertEquals(
            listOf("brand", "brand:wikidata", "cuisine", "name:en", "takeaway"),
            keys(index.match(mapOf("amenity" to "fast_food", "name" to "Burger Bros"))),
        )
    }

    @Test
    fun tagsTheEntryAsksToPreserveAreNotReplaced() {
        val match = index.match(mapOf("shop" to "tea", "name" to "Thé Vert", "brand" to "TV", "opening_hours" to "Mo-Fr 10:00-18:00"))
        assertEquals(listOf("brand:wikidata"), keys(match))
    }

    @Test
    fun anObjectThatNamesTheBrandIsLeftAlone() {
        val shop = mapOf("shop" to "frozen_food", "name" to "Frigo Roi")
        assertNull(index.match(shop + ("brand:wikidata" to "Q100")))
        assertNull(index.match(shop + ("brand:wikidata" to "Q7; Q100")))
        // Two brands share the name "Sol": naming either of them settles it.
        assertNull(index.match(mapOf("shop" to "clothes", "name" to "Sol", "brand:wikidata" to "Q601")))
    }

    @Test
    fun anObjectThatNamesAnotherBrandIsMatchedAsAReplacement() {
        val tags = mapOf(
            "shop" to "frozen_food", "name" to "Frigo Roi", "opening_hours" to "Mo-Sa 09:00-19:00",
            "brand" to "Glace Reine", "brand:wikidata" to "Q42", "brand:wikipedia" to "fr:Glace Reine",
        )
        val match = index.match(tags)!!
        assertEquals("Q42", match.replacedId)
        assertNull(match.replacedName) // the index has no brand with this id
        assertEquals(
            listOf(
                TagChange("brand", "Glace Reine", "Frigo Roi"),
                TagChange("brand:wikidata", "Q42", "Q100"),
                // What else is said about the old brand would now describe the wrong one.
                TagChange("brand:wikipedia", "fr:Glace Reine", null),
            ),
            match.changes,
        )
        assertEquals(
            mapOf(
                "shop" to "frozen_food", "name" to "Frigo Roi", "opening_hours" to "Mo-Sa 09:00-19:00",
                "brand" to "Frigo Roi", "brand:wikidata" to "Q100",
            ),
            NsiApply.complete(tags, match, withSpelling = false),
        )
        // Refusing keeps the brand the object names, and stops the question.
        val refused = NsiApply.rejected(tags, match.item)
        assertEquals("Q42", refused["brand:wikidata"])
        assertNull(index.match(refused))
    }

    @Test
    fun theBrandThatWouldBeReplacedIsNamedWhenTheIndexKnowsIt() {
        // A shop called like one chain and tagged as another one.
        val match = index.match(mapOf("amenity" to "bank", "name" to "Banque Azur", "brand:wikidata" to "Q100"))!!
        assertEquals("Q100", match.replacedId)
        assertEquals("Frigo Roi", match.replacedName)
        // Without an id nothing is replaced, and nobody needs asking twice.
        assertNull(index.match(mapOf("amenity" to "bank", "name" to "Banque Azur"))!!.replacedId)
    }

    @Test
    fun anOperatorIdCanBeReplacedTheSameWay() {
        val tags = mapOf("amenity" to "post_office", "operator" to "La Poste Bleue", "operator:wikidata" to "Q9", "operator:wikipedia" to "fr:Autre")
        val match = index.match(tags)!!
        assertEquals("Q9", match.replacedId)
        assertEquals(
            listOf(TagChange("operator:wikidata", "Q9", "Q500"), TagChange("operator:wikipedia", "fr:Autre", null)),
            match.changes,
        )
    }

    @Test
    fun whatTheEntryAsksToPreserveStaysWhenTheIdIsReplaced() {
        // Thé Vert preserves ^brand$: the id is replaced, the brand text somebody wrote stays.
        val tags = mapOf("shop" to "tea", "name" to "Thé Vert", "brand" to "TV", "brand:wikidata" to "Q1", "opening_hours" to "Mo-Fr 10:00-18:00")
        assertEquals(listOf(TagChange("brand:wikidata", "Q1", "Q900")), index.match(tags)!!.changes)
    }

    @Test
    fun aRuledOutBrandIsNotSuggestedAgain() {
        val shop = mapOf("shop" to "frozen_food", "name" to "Frigo Roi")
        val item = index.match(shop)!!.item
        val rejected = NsiApply.rejected(shop, item)
        assertEquals(shop + ("not:brand:wikidata" to "Q100"), rejected)
        assertNull(index.match(rejected))
        assertEquals(rejected, NsiApply.rejected(rejected, item))
        // Other ruled-out brands stay listed.
        assertEquals("Q7;Q100", NsiApply.rejected(shop + ("not:brand:wikidata" to "Q7"), item)["not:brand:wikidata"])
        assertNull(index.match(shop + ("not:brand:wikidata" to "Q7; Q100")))
        assertNotNull(index.match(shop + ("not:brand:wikidata" to "Q7")))
    }

    @Test
    fun onlyTheSameKindOfPlaceCounts() {
        assertNull(index.match(mapOf("shop" to "bakery", "name" to "Frigo Roi")))
        assertNull(index.match(mapOf("amenity" to "cafe", "name" to "Burger Bros")))
        assertNull(index.match(mapOf("name" to "Frigo Roi")))
    }

    @Test
    fun aRelatedKindOfPlaceKeepsItsType() {
        val tags = mapOf("amenity" to "bar", "name" to "Au Comptoir")
        val match = index.match(tags)!!
        assertEquals(listOf("brand", "brand:wikidata"), keys(match))
        assertEquals("bar", NsiApply.complete(tags, match, withSpelling = true)["amenity"])
    }

    @Test
    fun closedPremisesGetNoBrand() {
        assertNull(index.match(mapOf("disused:shop" to "frozen_food", "name" to "Frigo Roi")))
    }

    @Test
    fun twoBrandsOfTheSameNameAreNotGuessedBetween() {
        assertNull(index.match(mapOf("shop" to "clothes", "name" to "Sol")))
    }

    @Test
    fun anEntryWithoutAnIdIsNotSuggested() {
        assertNull(index.match(mapOf("shop" to "convenience", "name" to "Chez Nous Market")))
    }

    @Test
    fun aBrandThatIsNotPresentHereIsNotSuggested() {
        assertNull(index.match(mapOf("shop" to "supermarket", "name" to "Far Away Mart")))
    }

    @Test
    fun withoutANameTheBrandTagCanGiveItAway() {
        val tags = mapOf("shop" to "frozen_food", "brand" to "frigo roi")
        val match = index.match(tags)!!
        assertEquals(listOf("brand", "brand:wikidata", "name"), keys(match))
        assertNull(match.spelling)
    }

    @Test
    fun aCashMachineGetsTheBrandButNoName() {
        val byOperator = index.match(mapOf("amenity" to "atm", "operator" to "Banque Azur"))!!
        assertEquals(listOf("brand", "brand:wikidata", "operator:wikidata"), keys(byOperator))
        // One that somebody did give the bank's name keeps it, and is not offered another spelling.
        val named = mapOf("amenity" to "atm", "name" to "banque azur")
        val match = index.match(named)!!
        assertNull(match.spelling)
        assertEquals("banque azur", NsiApply.complete(named, match, withSpelling = true)["name"])
        assertFalse(match.changes.any { it.key.startsWith("name") })
    }

    @Test
    fun anOperatorIsRecognisedByTheOperatorTag() {
        val tags = mapOf("amenity" to "post_office", "name" to "Bureau de poste du Marais", "operator" to "la poste bleue")
        val match = index.match(tags)!!
        assertEquals(
            listOf(TagChange("operator", "la poste bleue", "La Poste Bleue"), TagChange("operator:wikidata", null, "Q500")),
            match.changes,
        )
        // The office's own name did not take part: it is not up for respelling.
        assertNull(match.spelling)
        assertEquals("Q500", NsiApply.rejected(tags, match.item)["not:operator:wikidata"])
        assertNull(index.match(tags + ("operator:wikidata" to "Q500")))
    }

    @Test
    fun theOperatorOfABrandIsAddedWholeOrNotAtAll() {
        val office = mapOf("amenity" to "post_office", "name" to "Colis Vert")
        assertEquals(listOf("brand", "brand:wikidata", "operator", "operator:wikidata"), keys(index.match(office)))
        // A franchise run by somebody else: the id of one company beside the name of another
        // would be wrong.
        assertEquals(listOf("brand", "brand:wikidata"), keys(index.match(office + ("operator" to "Dupont SARL"))))
        assertEquals(listOf("brand", "brand:wikidata"), keys(index.match(office + ("operator:wikidata" to "Q9"))))
        assertTrue(keys(index.match(office + ("operator" to "Colis Vert SA"))).contains("operator:wikidata"))
    }
}
