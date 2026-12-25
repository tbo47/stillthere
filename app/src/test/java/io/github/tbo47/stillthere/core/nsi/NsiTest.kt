package io.github.tbo47.stillthere.core.nsi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * Runs against the real bundled assets, so it also guards the output of tools/build_nsi.py.
 *
 * Those assets are made by the build from the name-suggestion-index of the day, so the brands
 * named here (Carrefour City, Crédit Agricole, Picard, Au Bureau, H-E-B) are large ones that
 * have been in it for years. If one of them is renamed there, the test has to follow.
 */
class NsiTest {

    companion object {
        // Where the Gradle task generateNsi wrote them: set in app/build.gradle.kts.
        private val assets = File(
            System.getProperty("nsi.assets") ?: error("Run the tests with Gradle: it generates the brand files and sets nsi.assets"),
        )
        private lateinit var regions: RegionIndex
        private lateinit var paris: NsiIndex
        private lateinit var austin: NsiIndex

        private const val PARIS_LAT = 48.8566
        private const val PARIS_LON = 2.3522
        private const val AUSTIN_LAT = 30.2672
        private const val AUSTIN_LON = -97.7431

        private fun index(lat: Double, lon: Double): NsiIndex =
            File(assets, "nsi.jsonl").useLines { NsiIndex.load(it, regions.codesAt(lat, lon), lat, lon) }

        @BeforeClass
        @JvmStatic
        fun load() {
            regions = File(assets, "regions.jsonl").useLines { RegionIndex.load(it) }
            paris = index(PARIS_LAT, PARIS_LON)
            austin = index(AUSTIN_LAT, AUSTIN_LON)
        }
    }

    // ---- regions ---------------------------------------------------------------------------

    @Test
    fun codesInParis() {
        val codes = regions.codesAt(PARIS_LAT, PARIS_LON)
        assertTrue(codes.containsAll(listOf("001", "fr", "150", "fr-idf.geojson")))
        assertFalse("de" in codes)
        assertFalse("us" in codes)
        assertEquals("fr", regions.countryAt(PARIS_LAT, PARIS_LON))
    }

    @Test
    fun codesInTexas() {
        val codes = regions.codesAt(AUSTIN_LAT, AUSTIN_LON)
        assertTrue(codes.containsAll(listOf("001", "us", "us-tx.geojson")))
        assertFalse("us-ca.geojson" in codes)
        assertFalse("fr" in codes)
    }

    @Test
    fun overseasTerritoriesBelongToTheirCountry() {
        // Pointe-à-Pitre, Guadeloupe: French, and in the Caribbean rather than in Europe.
        val codes = regions.codesAt(16.2411, -61.5331)
        assertTrue(codes.containsAll(listOf("fr", "gp", "029")))
        assertFalse("150" in codes)
        assertEquals("fr", regions.countryAt(16.2411, -61.5331))
    }

    @Test
    fun atSeaOnlyTheWorldApplies() {
        // The middle of the North Atlantic. (Borders reach far out around islands, so not every
        // patch of ocean is nobody's.)
        assertEquals(setOf("001"), regions.codesAt(30.0, -40.0))
        assertNull(regions.countryAt(30.0, -40.0))
    }

    // ---- text ------------------------------------------------------------------------------

    @Test
    fun simplify() {
        assertEquals("creditagricole", NsiText.simplify("Crédit Agricole"))
        assertEquals("creditagricole", NsiText.simplify("CREDIT-AGRICOLE"))
        assertEquals("mcdonalds", NsiText.simplify("McDonald's"))
        assertEquals("handm", NsiText.simplify("H&M"))
        assertEquals("strasse", NsiText.simplify("Straße"))
        assertEquals("7up", NsiText.simplify("7 Up"))
        assertEquals(listOf("agricole"), NsiText.wordTails("Crédit Agricole"))
        assertEquals(listOf("repairedebacchus", "debacchus", "bacchus"), NsiText.wordTails("Le Repaire de Bacchus"))
    }

    // ---- index -----------------------------------------------------------------------------

    @Test
    fun theIndexOnlyHoldsWhatIsValidHere() {
        assertTrue("Paris index has ${paris.size} entries", paris.size in 1_500..9_000)
        assertTrue(paris.items.any { it.displayName == "Carrefour City" })
        assertFalse(paris.items.any { it.displayName == "H-E-B" })
        assertTrue(austin.items.any { it.displayName == "H-E-B" })
        assertFalse(austin.items.any { it.displayName == "Carrefour City" })
    }

    @Test
    fun onlyPoiEntriesAreLoaded() {
        // amenity=post_box and amenity=bicycle_parking are not POIs for this app.
        assertFalse(paris.items.any { it.category == "amenity/post_box" })
        assertFalse(paris.items.any { it.category == "amenity/bicycle_parking" })
    }

    @Test
    fun typingFindsBrandsByPrefix() {
        val names = paris.suggest("carref", mapOf("shop" to "supermarket")).map { it.item.displayName }
        assertTrue(names.toString(), names.first().startsWith("Carrefour"))
        assertTrue(names.all { it.contains("Carrefour", ignoreCase = true) })
    }

    @Test
    fun accentsCaseAndPunctuationDoNotMatter() {
        fun first(query: String) = paris.suggest(query, mapOf("amenity" to "bank")).first().item.displayName
        assertEquals("Crédit Agricole", first("credit agri"))
        assertEquals("Crédit Agricole", first("CRÉDIT-AGRI"))
    }

    @Test
    fun aLaterWordAlsoMatches() {
        val names = paris.suggest("agricole", mapOf("amenity" to "bank")).map { it.item.displayName }
        assertTrue(names.toString(), "Crédit Agricole" in names)
    }

    @Test
    fun tooShortAQueryGivesNothing() {
        assertTrue(paris.suggest("c", emptyMap()).isEmpty())
        assertTrue(paris.suggest("  ", emptyMap()).isEmpty())
    }

    @Test
    fun entriesOfTheObjectsOwnTypeComeFirst() {
        val forBank = paris.suggest("credit", mapOf("amenity" to "bank"))
        assertTrue(forBank.first().sameType)
        assertEquals("bank", forBank.first().item.value)
        // The same search on an ATM puts the ATM entries first.
        val forAtm = paris.suggest("credit", mapOf("amenity" to "atm"))
        assertEquals("atm", forAtm.first().item.value)
        // Same-type entries are never listed after other ones.
        val flags = forBank.map { it.sameType }
        assertEquals(flags.sortedDescending(), flags)
    }

    @Test
    fun relatedCategoriesCountAsTheSameType() {
        // NSI treats pubs, bars and restaurants as interchangeable when matching.
        val hit = paris.suggest("au bureau", mapOf("amenity" to "bar")).first()
        assertEquals("Au Bureau", hit.item.displayName)
        assertTrue(hit.sameType)
    }

    @Test
    fun withoutATypeEverythingIsOffered() {
        val names = paris.suggest("picard", emptyMap()).map { it.item.displayName }
        assertTrue(names.toString(), "Picard" in names)
    }

    @Test
    fun closedPremisesAreMatchedByTheirFormerType() {
        val hit = paris.suggest("picard", mapOf("disused:shop" to "frozen_food")).first()
        assertTrue(hit.sameType)
    }

    // ---- recognising a brand (the rules are tested in BrandMatchTest) ----------------------

    @Test
    fun aRealBrandIsRecognisedByItsName() {
        val match = paris.match(mapOf("shop" to "frozen_food", "name" to "picard"))
        assertEquals("Picard", match!!.item.displayName)
        assertEquals("Picard", match.spelling)
        assertTrue(match.changes.any { it.key == "brand:wikidata" && it.after!!.startsWith("Q") })
        assertNull(austin.match(mapOf("shop" to "frozen_food", "name" to "picard")))
    }

    @Test
    fun aRealBrandReadInCapitalsGetsItsSpelling() {
        assertEquals("Picard", paris.spelling("PICARD"))
        assertEquals("Carrefour City", paris.spelling("CARREFOUR CITY"))
        assertEquals("Crédit Agricole", paris.spelling("CREDIT AGRICOLE"))
        assertNull(paris.spelling("PHARMACIE DE L'EGLISE"))
        assertNull(austin.spelling("PICARD"))
    }

    @Test
    fun aShopTaggedWithTheDeprecatedShopOrganicIsRecognised() {
        val match = paris.match(mapOf("shop" to "organic", "name" to "Bio c' Bon"))
        assertEquals("Bio C' Bon", match!!.item.displayName)
        val after = NsiApply.complete(mapOf("shop" to "organic", "name" to "Bio c' Bon"), match, withSpelling = false)
        assertEquals("supermarket", after["shop"])
        assertEquals("only", after["organic"])
        assertEquals("Q54312551", after["brand:wikidata"])
        // A health food store sells supplements: another kind of place than an organic grocer.
        assertNull(paris.match(mapOf("shop" to "health_food", "name" to "Bio c' Bon")))
    }

    // ---- applying a suggestion -------------------------------------------------------------

    private fun item(name: String, category: String): NsiItem =
        paris.items.first { it.displayName == name && it.category == category }

    @Test
    fun aBrandFillsInItsTags() {
        val picard = item("Picard", "shop/frozen_food")
        val before = mapOf("shop" to "frozen_food", "name" to "pica", "addr:housenumber" to "12")
        val after = NsiApply.apply(before, originalName = null, picard)
        assertEquals("Picard", after["name"])
        assertEquals("Picard", after["brand"])
        assertTrue(after["brand:wikidata"]!!.startsWith("Q"))
        assertEquals("12", after["addr:housenumber"])
        assertTrue(NsiApply.replacements(before, after).isEmpty())
    }

    @Test
    fun aChangeOfTypeIsReportedAndTheOldTypeRemoved() {
        val picard = item("Picard", "shop/frozen_food")
        val before = mapOf("amenity" to "cafe", "name" to "pic", "brand" to "Old", "brand:wikidata" to "Q1", "cuisine" to "coffee_shop")
        val after = NsiApply.apply(before, originalName = "Le Vieux Café", picard)
        assertFalse("amenity" in after)
        assertEquals("frozen_food", after["shop"])
        assertEquals("Picard", after["name"])
        val replaced = NsiApply.replacements(before, after).associate { it.key to it.after }
        assertNull(replaced.getValue("amenity"))
        assertEquals("Picard", replaced["brand"])
        assertFalse("name" in replaced)
        assertFalse("cuisine" in replaced)
    }

    @Test
    fun staleBrandTagsOfAPreviousTenantAreRemoved() {
        val picard = item("Picard", "shop/frozen_food")
        val before = mapOf("shop" to "frozen_food", "brand" to "Thiriet", "brand:wikidata" to "Q3524695", "brand:website" to "x")
        val after = NsiApply.apply(before, null, picard)
        assertFalse("brand:website" in after)
        assertEquals("Picard", after["brand"])
    }

    @Test
    fun cashMachinesGetTheBrandButNoName() {
        val atm = item("Crédit Agricole", "amenity/atm")
        assertFalse("name" in atm.tags)
        val after = NsiApply.apply(mapOf("amenity" to "atm", "name" to "credit a"), originalName = null, atm)
        assertFalse("name" in after)
        assertEquals("Crédit Agricole", after["brand"])
        // An object that did have a name keeps it instead of the typed search text.
        val named = NsiApply.apply(mapOf("amenity" to "atm", "name" to "credit a"), originalName = "DAB Mairie", atm)
        assertEquals("DAB Mairie", named["name"])
    }

    @Test
    fun aSecondaryPoiKeyIsNotMistakenForATypeChange() {
        // A petrol station with a shop: picking the shop's brand must not remove amenity=fuel.
        val picard = item("Picard", "shop/frozen_food")
        val after = NsiApply.apply(mapOf("amenity" to "fuel", "shop" to "frozen_food"), null, picard)
        assertEquals("fuel", after["amenity"])
    }

    @Test
    fun whatOnlyCompletesTheOldTypeGoesWithIt() {
        val pharmacy = mapOf("amenity" to "pharmacy", "healthcare" to "pharmacy", "name" to "pic")
        val after = NsiApply.apply(pharmacy, "Pharmacie du Port", item("Picard", "shop/frozen_food"))
        assertFalse("amenity" in after)
        assertFalse("healthcare" in after)
        val bank = NsiApply.apply(pharmacy, "Pharmacie du Port", item("Crédit Agricole", "amenity/bank"))
        assertEquals("bank", bank["amenity"])
        assertFalse("healthcare" in bank)
    }
}
