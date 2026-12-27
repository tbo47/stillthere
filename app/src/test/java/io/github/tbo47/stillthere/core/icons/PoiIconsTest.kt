package io.github.tbo47.stillthere.core.icons

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** The rules of [PoiIcons], and the asset the app ships: every icon of it must be drawable. */
class PoiIconsTest {

    /** Unit tests run in the module's folder. */
    private val asset: PoiIcons by lazy { PoiIcons.parse(File("src/main/assets/map/poi_icons.json").readText()) }

    private val small = PoiIcons.parse(
        """
        {"icons":{
          "bag":{"disc":"#be75a3","shapes":[{"d":"M 0 0 L 0.5 0 Q 0.5 0.5 0 0.5 Z","fill":"#ffffff"}]},
          "bread":{"disc":"#be75a3","shapes":[{"d":"M -0.5 -0.5 C 0 -1 0 1 0.5 0.5","stroke":"#ffffff","width":0.1,"cap":"round","alpha":0.6}]},
          "cross":{"shapes":[{"d":"M 0 0 L 1 1","fill":"#9c6136","evenodd":true}]},
          "temple":{"shapes":[]},
          "broken":{"shapes":[{"d":"M 0 0 X 1 1"}]}
        },
        "rules":[
          {"tag":"shop","icon":"bag"},
          {"tag":"shop=bakery","icon":"bread"},
          {"tag":"amenity=place_of_worship","icon":"temple"},
          {"tag":"amenity=place_of_worship","also":["religion=christian"],"icon":"cross"},
          {"tag":"amenity=recycling","also":["!recycling_type"],"icon":"bag"},
          {"tag":"amenity=parking","also":["fee"],"icon":"bread"},
          {"tag":"amenity=cafe","icon":"first"},
          {"tag":"amenity=cafe","icon":"second"}
        ]}
        """
    )

    // ---- Which icon ------------------------------------------------------------------------

    @Test
    fun theValueDecidesAndTheKeyIsTheFallback() {
        assertEquals("bread", small.nameFor(mapOf("shop" to "bakery")))
        assertEquals("bag", small.nameFor(mapOf("shop" to "something_new")))
        assertNull(small.nameFor(mapOf("amenity" to "something_new")))
        assertNull(small.nameFor(mapOf("name" to "No kind at all")))
    }

    @Test
    fun onlyTheMainTagCounts() {
        // amenity comes before shop among the main keys, and there is no rule for a pub.
        assertNull(small.nameFor(mapOf("amenity" to "pub", "shop" to "bakery")))
    }

    @Test
    fun onlyTheFirstOfSeveralValuesCounts() {
        assertEquals("bread", small.nameFor(mapOf("shop" to "bakery;cafe")))
        assertEquals("bag", small.nameFor(mapOf("shop" to "cafe;bakery")))
    }

    @Test
    fun aClosedPoiKeepsTheIconOfItsKind() {
        assertEquals("bread", small.nameFor(mapOf("disused:shop" to "bakery", "name" to "Au Bon Pain")))
        assertEquals("bag", small.nameFor(mapOf("disused:shop" to "yes")))
    }

    @Test
    fun aRuleWithFurtherTagsWinsWhereTheyAreMet() {
        assertEquals("temple", small.nameFor(mapOf("amenity" to "place_of_worship")))
        assertEquals("cross", small.nameFor(mapOf("amenity" to "place_of_worship", "religion" to "christian")))
        assertEquals("temple", small.nameFor(mapOf("amenity" to "place_of_worship", "religion" to "muslim")))
    }

    @Test
    fun aTagCanBeAskedToBeThereOrToBeMissing() {
        assertEquals("bag", small.nameFor(mapOf("amenity" to "recycling")))
        assertEquals("bag", small.nameFor(mapOf("amenity" to "recycling", "recycling_type" to "no")))
        assertNull(small.nameFor(mapOf("amenity" to "recycling", "recycling_type" to "centre")))
        assertEquals("bread", small.nameFor(mapOf("amenity" to "parking", "fee" to "yes")))
        assertEquals("bread", small.nameFor(mapOf("amenity" to "parking", "fee" to "2 €")))
        assertNull(small.nameFor(mapOf("amenity" to "parking", "fee" to "no")))
        assertNull(small.nameFor(mapOf("amenity" to "parking")))
    }

    @Test
    fun ofEqualRulesTheFirstInTheFileWins() {
        assertEquals("first", small.nameFor(mapOf("amenity" to "cafe")))
    }

    // ---- Reading an icon -------------------------------------------------------------------

    @Test
    fun anIconIsReadWithItsDefaults() {
        val bag = small.icon("bag")!!
        assertEquals(0xFFBE75A3.toInt(), bag.disc)
        val shape = bag.shapes.single()
        assertEquals(0xFFFFFFFF.toInt(), shape.fill)
        assertNull(shape.stroke)
        assertEquals(1f, shape.alpha, 0f)
        assertEquals(false, shape.evenOdd)
        assertEquals("MLQZ", shape.steps.map { it.command }.joinToString(""))
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 0f, 0.5f), shape.steps[2].points, 0f)

        val bread = small.icon("bread")!!.shapes.single()
        assertNull(bread.fill)
        assertEquals(0xFFFFFFFF.toInt(), bread.stroke)
        assertEquals(0.1f, bread.width, 0f)
        assertEquals("round", bread.cap)
        assertEquals("miter", bread.join)
        assertEquals(0.6f, bread.alpha, 0f)
        assertEquals(6, bread.steps[1].points.size)

        val cross = small.icon("cross")!!
        assertNull(cross.disc)
        assertTrue(cross.shapes.single().evenOdd)
    }

    @Test
    fun aMissingOrUnreadableIconIsNull() {
        assertNull(small.icon("first"))
        assertNull(small.icon("broken"))
    }

    @Test
    fun aPathThatEndsEarlyIsRefused() {
        try {
            PoiIcons.parsePath("M 0 0 L 1")
            fail("no exception")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    // ---- The asset -------------------------------------------------------------------------

    @Test
    fun theAssetGivesCommonPoisTheIconCoMapsGivesThem() {
        fun icon(vararg tags: Pair<String, String>) = asset.nameFor(mapOf(*tags))
        assertEquals("restaurant-m", icon("amenity" to "restaurant", "cuisine" to "french"))
        assertEquals("cafe-m", icon("amenity" to "cafe"))
        assertEquals("bar-m", icon("amenity" to "bar"))
        assertEquals("fastfood-m", icon("amenity" to "fast_food"))
        assertEquals("bakery-m", icon("shop" to "bakery"))
        assertEquals("supermarket-m", icon("shop" to "supermarket"))
        assertEquals("hairdresser-m", icon("shop" to "hairdresser"))
        assertEquals("pharmacy-m", icon("amenity" to "pharmacy"))
        assertEquals("bank-m", icon("amenity" to "bank"))
        assertEquals("hotel-m", icon("tourism" to "hotel"))
        assertEquals("christian-m", icon("amenity" to "place_of_worship", "religion" to "christian"))
        assertEquals("place-of-worship-m", icon("amenity" to "place_of_worship"))
        assertEquals("recycling-centre-m", icon("amenity" to "recycling", "recycling_type" to "centre"))
        assertEquals("information-office-m", icon("tourism" to "information", "information" to "office"))
        // Any shop, office or craft has the icon of its key at least.
        assertEquals("shop-m", icon("shop" to "a_value_nobody_uses"))
        assertEquals("office-m", icon("office" to "a_value_nobody_uses"))
        assertEquals("craft-m", icon("craft" to "a_value_nobody_uses"))
        // Closed down.
        assertEquals("restaurant-m", icon("disused:amenity" to "restaurant"))
    }

    @Test
    fun theAssetKnowsTheOtherWaysOfTaggingCoMapsKnows() {
        fun icon(vararg tags: Pair<String, String>) = asset.nameFor(mapOf(*tags))
        // A second tagging of the same type.
        assertEquals(icon("amenity" to "doctors"), icon("healthcare" to "doctor"))
        assertEquals(icon("shop" to "clothes"), icon("shop" to "fashion"))
        assertEquals(icon("shop" to "travel_agency"), icon("office" to "travel_agent"))
        // A tag CoMaps replaces by another.
        assertEquals(icon("amenity" to "ice_cream"), icon("shop" to "ice_cream"))
        assertEquals(icon("office" to "lawyer"), icon("office" to "notary"))
        assertNotNull(icon("healthcare" to "doctor"))
        assertNotNull(icon("shop" to "ice_cream"))
    }

    @Test
    fun everyIconOfTheAssetCanBeDrawn() {
        assertTrue("only ${asset.names.size} icons", asset.names.size > 250)
        for (name in asset.names) {
            val icon = asset.icon(name) ?: throw AssertionError("$name cannot be read")
            assertTrue("$name is empty", icon.shapes.isNotEmpty())
            for (shape in icon.shapes) {
                assertTrue("$name: a shape that is neither filled nor stroked", shape.fill != null || shape.stroke != null)
                assertTrue("$name: an outline has to start with M", shape.steps.first().command == 'M')
                assertTrue("$name: alpha ${shape.alpha}", shape.alpha > 0f && shape.alpha <= 1f)
                if (shape.stroke != null) assertTrue("$name: a stroke without a width", shape.width > 0f)
                assertTrue("$name: cap ${shape.cap}", shape.cap in setOf("butt", "round", "square"))
                assertTrue("$name: join ${shape.join}", shape.join in setOf("miter", "round", "bevel"))
                // The disc is the circle of radius 1: a drawing on it stays near it.
                for (step in shape.steps) for (v in step.points) assertTrue("$name: coordinate $v", v > -1.5f && v < 1.5f)
            }
        }
    }

    @Test
    fun everyRuleOfTheAssetNamesAnIconItHas() {
        val missing = asset.used - asset.names
        assertTrue("rules name icons that are not there: $missing", missing.isEmpty())
    }
}
