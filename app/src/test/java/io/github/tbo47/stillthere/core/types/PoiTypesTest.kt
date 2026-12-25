package io.github.tbo47.stillthere.core.types

import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoiTypesTest {

    private fun tags(query: String) = PoiTypes.search(query).map { it.tag }

    @Test
    fun everyTypeGivesAPoiTheAppLists() {
        assertTrue("the list is there", PoiTypes.ALL.size > 300)
        assertEquals("no type twice", PoiTypes.ALL.size, PoiTypes.ALL.map { it.id }.toSet().size)
        for (type in PoiTypes.ALL) {
            val tags = type.tags
            assertTrue("${type.tag} would not be listed after it was added", PoiKind.isPoi(tags))
            assertEquals("${type.tag}: its own key says what it is", type.key, PoiKind.mainKey(tags))
            assertEquals("${type.tag}: main tag first", type.key, tags.keys.first())
            assertEquals("${type.tag}: labelled like any object with that tag", PoiLabel.type(tags), type.label)
            assertTrue("${type.tag} is a POI key", type.key in PoiKind.AMENITY_MAIN_KEYS)
        }
    }

    @Test
    fun theListStartsWithTheMostUsed() {
        assertEquals("amenity=restaurant", PoiTypes.ALL.first().tag)
        assertEquals(PoiTypes.ALL, PoiTypes.search(""))
        assertEquals(PoiTypes.ALL, PoiTypes.search("  "))
    }

    @Test
    fun theCommonChoicesAreAllListed() {
        assertEquals(24, PoiTypes.COMMON.size)
        assertEquals(24, PoiTypes.COMMON.map { it.tag }.toSet().size)
        assertEquals("Restaurant", PoiTypes.COMMON.first().label)
        for (type in PoiTypes.COMMON) assertTrue(type in PoiTypes.ALL)
    }

    @Test
    fun someTypesBringATagAlong() {
        assertEquals(
            mapOf("amenity" to "pharmacy", "healthcare" to "pharmacy"),
            PoiTypes.find("amenity=pharmacy")!!.tags,
        )
        // Without the second tag these two are no POIs for the app.
        assertEquals(
            mapOf("tourism" to "information", "information" to "office"),
            PoiTypes.find("tourism=information")!!.tags,
        )
        assertEquals(
            mapOf("amenity" to "recycling", "recycling_type" to "centre"),
            PoiTypes.find("amenity=recycling")!!.tags,
        )
        assertEquals(mapOf("shop" to "bakery"), PoiTypes.find("shop=bakery")!!.tags)
        assertNull("covered by amenity=pharmacy", PoiTypes.find("healthcare=pharmacy"))
    }

    @Test
    fun placesForElderlyPeople() {
        val labels = listOf("Senior facility", "Nursing home", "Retirement home", "Assisted living")
        assertEquals(labels, PoiTypes.search("senior").map { it.label })
        assertEquals(labels, PoiTypes.search("seniors").map { it.label })
        assertEquals(labels, PoiTypes.search("Elderly").map { it.label })

        fun tagsOf(query: String) = PoiTypes.search(query).first().tags
        assertEquals(
            mapOf("amenity" to "social_facility", "social_facility:for" to "senior"),
            tagsOf("senior facility"),
        )
        assertEquals(
            mapOf("amenity" to "social_facility", "social_facility" to "nursing_home", "social_facility:for" to "senior"),
            tagsOf("nursing home"),
        )
        assertEquals(
            mapOf("amenity" to "social_facility", "social_facility" to "group_home", "social_facility:for" to "senior"),
            tagsOf("retirement home"),
        )
        assertEquals(
            mapOf("amenity" to "social_facility", "social_facility" to "assisted_living", "social_facility:for" to "senior"),
            tagsOf("assisted living"),
        )
    }

    @Test
    fun aSharedMainTagMeansTheGeneralType() {
        val general = mapOf("amenity" to "social_facility")
        assertEquals(general, PoiTypes.find("amenity=social_facility")!!.tags)
        assertEquals(general, PoiTypes.custom("amenity=social_facility")!!.tags)
        assertEquals(general, PoiTypes.search("social facility").first().tags)
    }

    @Test
    fun aNailSalonIsABeautySalonThatDoesNails() {
        val nailSalon = mapOf("shop" to "beauty", "beauty" to "nails")
        for (query in listOf("nail salon", "nails", "manicure", "Manucure", "pédicure", "onglerie")) {
            val first = PoiTypes.search(query).first()
            assertEquals(query, "Nail salon", first.label)
            assertEquals(query, nailSalon, first.tags)
        }
        // The main tag alone still means any beauty salon, also among the common choices.
        val general = mapOf("shop" to "beauty")
        assertEquals(general, PoiTypes.find("shop=beauty")!!.tags)
        assertEquals(general, PoiTypes.custom("shop=beauty")!!.tags)
        assertEquals(general, PoiTypes.COMMON.single { it.tag == "shop=beauty" }.tags)
        val beauty = PoiTypes.search("beauty").map { it.label }
        assertEquals("Beauty salon", beauty.first())
        assertTrue("by the tag value", "Nail salon" in beauty)
    }

    @Test
    fun searchFindsByLabelValueAndSynonym() {
        assertEquals("shop=bakery", tags("bak").first())
        assertEquals("shop=bakery", tags("Bakery").first())
        assertTrue("by a later word of the label", "amenity=fast_food" in tags("food"))
        assertTrue("by the tag value", "shop=doityourself" in tags("doit"))
        assertEquals("shop=hairdresser", tags("barber").first())
        assertEquals("leisure=fitness_centre", tags("gym").first())
        assertEquals("amenity=fuel", tags("petrol").first())
        assertEquals("amenity=fuel", tags("gas station").first())
        assertTrue("amenity=cafe" in tags("coffee"))
        assertTrue("amenity=doctors" in tags("gp"))
        assertTrue("by a later word of a synonym", "shop=alcohol" in tags("licence"))
        assertTrue(tags("zzzz").isEmpty())
    }

    @Test
    fun anAuctionHouseCanBeAdded() {
        assertEquals(listOf("amenity=auction_house"), tags("auction"))
        assertEquals(listOf("amenity=auction_house"), tags("auctioneer"))
        val type = PoiTypes.find("amenity=auction_house")!!
        assertEquals("Auction house", type.label)
        assertEquals(mapOf("amenity" to "auction_house"), type.tags)
    }

    @Test
    fun searchRanksTheLabelFirstThenUse() {
        // Exactly the label, before labels that only start like it, however much they are used.
        assertEquals("amenity=bar", tags("bar").first())
        assertEquals("amenity=bank", tags("ban").first())
        // A label that starts with the query, before one where a later word does.
        val food = tags("food")
        assertEquals("amenity=food_court", food.first())
        assertTrue(food.indexOf("amenity=food_court") < food.indexOf("amenity=fast_food"))
        // Among equals the more used one: pharmacies and drugstores are both "chemist".
        val both = tags("chemist")
        assertTrue(both.indexOf("amenity=pharmacy") < both.indexOf("shop=chemist"))
    }

    @Test
    fun searchIgnoresCaseAccentsAndPunctuation() {
        assertEquals("amenity=cafe", tags("CAFÉ").first())
        assertEquals("amenity=fast_food", tags("fast-food").first())
        assertEquals("amenity=ice_cream", tags("icecream").first())
        assertEquals("shop=e-cigarette", tags("e cig").first())
    }

    @Test
    fun searchResultsAreLimited() {
        assertEquals(PoiTypes.SEARCH_LIMIT, PoiTypes.search("s").size)
        assertEquals(3, PoiTypes.search("s", limit = 3).size)
    }

    @Test
    fun aTagCanBeTypedForWhatIsNotListed() {
        val vacant = PoiTypes.custom("shop=vacant")
        assertNotNull(vacant)
        assertEquals("Vacant shop", vacant!!.label)
        assertEquals(mapOf("shop" to "vacant"), vacant.tags)

        assertEquals(mapOf("craft" to "stand_builder"), PoiTypes.custom(" Craft = Stand builder ")!!.tags)
        // A listed type comes back as listed, with what goes with it.
        assertEquals(
            mapOf("amenity" to "pharmacy", "healthcare" to "pharmacy"),
            PoiTypes.custom("amenity=pharmacy")!!.tags,
        )
    }

    @Test
    fun aTypedTagMustBeAPoi() {
        assertNull("street furniture", PoiTypes.custom("amenity=bench"))
        assertNull("not a POI key", PoiTypes.custom("highway=bus_stop"))
        assertNull("building=yes is no POI", PoiTypes.custom("building=yes"))
        assertNull(PoiTypes.custom("shop="))
        assertNull(PoiTypes.custom("=bakery"))
        assertNull(PoiTypes.custom("bakery"))
        assertNull(PoiTypes.custom("shop=bakery=yes"))
        assertNull("nothing that would break a tag", PoiTypes.custom("shop=bak;ery"))
    }
}
