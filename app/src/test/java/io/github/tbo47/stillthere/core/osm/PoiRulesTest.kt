package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PoiRulesTest {

    // ---- PoiKind ---------------------------------------------------------------------------

    @Test
    fun shopsAndMostAmenitiesArePois() {
        assertTrue(PoiKind.isPoi(mapOf("shop" to "bakery")))
        assertTrue(PoiKind.isPoi(mapOf("amenity" to "restaurant", "name" to "Chez Nous")))
        assertTrue(PoiKind.isPoi(mapOf("office" to "insurance")))
        assertTrue(PoiKind.isPoi(mapOf("tourism" to "hotel")))
        assertTrue(PoiKind.isPoi(mapOf("leisure" to "fitness_centre")))
        assertTrue(PoiKind.isPoi(mapOf("amenity" to "recycling", "recycling_type" to "centre")))
        assertTrue(PoiKind.isPoi(mapOf("amenity" to "drinking_water")))
    }

    @Test
    fun streetFurnitureAndTheLikeAreNot() {
        assertFalse(PoiKind.isPoi(mapOf("amenity" to "bench")))
        assertFalse(PoiKind.isPoi(mapOf("amenity" to "parking")))
        assertFalse(PoiKind.isPoi(mapOf("amenity" to "reception_desk")))
        assertFalse(PoiKind.isPoi(mapOf("amenity" to "vending_machine", "vending" to "drinks")))
        assertFalse(PoiKind.isPoi(mapOf("amenity" to "recycling", "recycling_type" to "container")))
        assertFalse(PoiKind.isPoi(mapOf("leisure" to "park")))
        assertFalse(PoiKind.isPoi(mapOf("tourism" to "artwork")))
        assertFalse(PoiKind.isPoi(mapOf("historic" to "memorial")))
        assertFalse(PoiKind.isPoi(mapOf("highway" to "bus_stop")))
        assertFalse(PoiKind.isPoi(mapOf("building" to "yes", "name" to "Town house")))
        assertFalse(PoiKind.isPoi(mapOf("name" to "Nothing in particular")))
    }

    @Test
    fun onlyTheFirstMainKeyDecides() {
        // amenity comes before shop, and amenity=parking is not a POI.
        assertFalse(PoiKind.isPoi(mapOf("amenity" to "parking", "shop" to "car")))
        // A key with the value "no" does not count as present.
        assertTrue(PoiKind.isPoi(mapOf("amenity" to "no", "shop" to "car")))
        assertEquals("shop", PoiKind.mainKey(mapOf("building" to "retail", "shop" to "clothes")))
    }

    @Test
    fun closedPremisesStayListedButGoneOnesDoNot() {
        val disused = mapOf("disused:shop" to "bakery", "building" to "yes")
        assertEquals("disused:shop", PoiKind.mainKey(disused))
        assertTrue(PoiKind.isPoi(disused))
        assertTrue(PoiKind.isDisused(disused))
        assertFalse(PoiKind.isPoi(mapOf("was:shop" to "bakery")))
        assertFalse(PoiKind.isPoi(mapOf("demolished:amenity" to "cafe")))
        // A live POI key beats a prefixed one.
        assertEquals("amenity", PoiKind.mainKey(mapOf("disused:shop" to "bakery", "amenity" to "cafe")))
    }

    @Test
    fun closingAndReopeningMovesThePoiKeysOnly() {
        val open = linkedMapOf("shop" to "bakery", "name" to "Dupont", "opening_hours" to "Mo-Fr 07:00-19:00")
        val closed = PoiKind.toggleDisused(open)
        assertEquals(
            mapOf("disused:shop" to "bakery", "name" to "Dupont", "opening_hours" to "Mo-Fr 07:00-19:00"),
            closed,
        )
        assertEquals(open, PoiKind.toggleDisused(closed))
    }

    @Test
    fun reopeningDropsAContradictingDisusedYes() {
        val reopened = PoiKind.toggleDisused(mapOf("disused:amenity" to "cafe", "disused" to "yes"))
        assertEquals(mapOf("amenity" to "cafe"), reopened)
    }

    @Test
    fun closingReplacesAnotherLifecyclePrefix() {
        assertEquals(mapOf("disused:shop" to "yes"), PoiKind.toggleDisused(mapOf("abandoned:shop" to "yes")))
    }

    @Test
    fun markingAsGoneTakesThePoiOffTheList() {
        val shop = mapOf("shop" to "bakery", "name" to "Dupont", "building" to "yes", "addr:housenumber" to "5")
        val gone = PoiKind.markGone(shop)
        assertEquals(
            mapOf("name" to "Dupont", "building" to "yes", "addr:housenumber" to "5", "was:shop" to "bakery"),
            gone,
        )
        assertFalse(PoiKind.isPoi(gone))

        // A closed one, and one with two POI keys: everything moves, nothing is left half open.
        assertEquals(
            mapOf("name" to "X", "was:amenity" to "restaurant"),
            PoiKind.markGone(mapOf("disused:amenity" to "restaurant", "name" to "X", "disused" to "yes")),
        )
        val both = PoiKind.markGone(mapOf("amenity" to "cafe", "shop" to "bakery"))
        assertEquals(mapOf("was:amenity" to "cafe", "was:shop" to "bakery"), both)
        assertFalse(PoiKind.isPoi(both))
    }

    @Test
    fun structuresAreSlowChangingPlaces() {
        assertTrue(PoiKind.isStructure(mapOf("amenity" to "school")))
        assertTrue(PoiKind.isStructure(mapOf("amenity" to "place_of_worship")))
        assertFalse(PoiKind.isStructure(mapOf("amenity" to "cafe")))
        assertFalse(PoiKind.isStructure(mapOf("shop" to "bakery")))
    }

    // ---- CheckDate -------------------------------------------------------------------------

    private val today = LocalDate.of(2026, 12, 14)

    /** The limit where the test is not about it. */
    private val LIMIT = FreshFor.DEFAULT

    @Test
    fun neverCheckedIsOld() {
        assertTrue(CheckDate.needsCheck(mapOf("shop" to "bakery"), today, LIMIT))
        assertTrue(CheckDate.needsCheck(mapOf("shop" to "bakery", "check_date" to "rubbish"), today, LIMIT))
    }

    @Test
    fun shopsAreDueAfterTheChosenTime() {
        fun due(date: String, freshFor: FreshFor) =
            CheckDate.needsCheck(mapOf("shop" to "bakery", "check_date" to date), today, freshFor)
        for (choice in FreshFor.entries) assertFalse(due("2026-12-14", choice))
        // The last day it counts, and the day it is due again.
        assertFalse(due("2026-10-16", FreshFor.DAYS_60)) // 59 days
        assertTrue(due("2026-10-15", FreshFor.DAYS_60)) // 60 days
        assertFalse(due("2026-06-15", FreshFor.MONTHS_6))
        assertTrue(due("2026-06-14", FreshFor.MONTHS_6))
        assertFalse(due("2025-12-15", FreshFor.MONTHS_12))
        assertTrue(due("2025-12-14", FreshFor.MONTHS_12))
        // Half a year after the last day of a long month is the last day of a short one.
        val august = mapOf("shop" to "bakery", "check_date" to "2026-08-31")
        assertFalse(CheckDate.needsCheck(august, LocalDate.of(2027, 2, 27), FreshFor.MONTHS_6))
        assertTrue(CheckDate.needsCheck(august, LocalDate.of(2027, 2, 28), FreshFor.MONTHS_6))
    }

    @Test
    fun theStoredChoiceIsReadBack() {
        assertEquals(listOf("60 days", "6 months", "12 months"), FreshFor.entries.map { it.label })
        for (choice in FreshFor.entries) assertEquals(choice, FreshFor.of(choice.id))
        assertEquals(FreshFor.DAYS_60, FreshFor.of(null))
        assertEquals(FreshFor.DAYS_60, FreshFor.of("3m")) // not offered
    }

    @Test
    fun structuresAreDueAfterAYearWhateverIsChosen() {
        fun school(date: String) = mapOf("amenity" to "school", "check_date" to date)
        for (choice in FreshFor.entries) {
            assertFalse(CheckDate.needsCheck(school("2025-12-15"), today, choice))
            assertTrue(CheckDate.needsCheck(school("2025-12-14"), today, choice))
        }
    }

    @Test
    fun otherDateKeysAndPartialDates() {
        // survey:date is somebody else's convention and does not count.
        assertTrue(CheckDate.needsCheck(mapOf("shop" to "bakery", "survey:date" to "2026-12-01"), today, LIMIT))
        assertEquals(LocalDate.of(2026, 11, 1), CheckDate.parse("2026-11"))
        assertEquals(LocalDate.of(2026, 1, 1), CheckDate.parse("2026"))
        assertNull(CheckDate.parse("14/12/2026"))
        assertNull(CheckDate.parse("2026-13-01"))
        assertNull(CheckDate.parse(null))
    }

    @Test
    fun confirmingWritesTodaysDate() {
        val tags = CheckDate.confirmed(mapOf("shop" to "bakery", "check_date" to "2024-01-01"), today)
        assertEquals("2026-12-14", tags["check_date"])
        assertFalse(CheckDate.needsCheck(tags, today, LIMIT))
    }

    @Test
    fun aPerTagDateFollowsItsTag() {
        val before = mapOf(
            "shop" to "clothes",
            "opening_hours" to "Mo-Fr 10:00-19:00",
            "check_date:opening_hours" to "2026-04-05",
            "check_date" to "2026-06-16",
        )
        // Hours untouched: only check_date moves.
        val confirmed = CheckDate.saved(before, before + ("name" to "X"), today)
        assertEquals("2026-12-14", confirmed["check_date"])
        assertEquals("2026-04-05", confirmed["check_date:opening_hours"])
        // Hours changed: their own date follows.
        val changed = CheckDate.saved(before, before + ("opening_hours" to "Mo-Sa 10:00-19:00"), today)
        assertEquals("2026-12-14", changed["check_date:opening_hours"])
        // Hours removed: so is their date.
        val removed = CheckDate.saved(before, before - "opening_hours", today)
        assertFalse("check_date:opening_hours" in removed)
        // A per-tag date is never invented.
        val plain = mapOf("shop" to "clothes", "opening_hours" to "Mo-Fr 10:00-19:00")
        val saved = CheckDate.saved(plain, plain + ("opening_hours" to "24/7"), today)
        assertEquals(setOf("shop", "opening_hours", "check_date"), saved.keys)
    }

    @Test
    fun aPerTagDateDoesNotCountAsAnUpdate() {
        val element = OsmElement(
            OsmType.NODE, 1, 1,
            mapOf("shop" to "clothes", "check_date:opening_hours" to "2026-04-05"),
            lat = 48.0, lon = 2.0,
        )
        val poi = Poi(element, mapOf("check_date" to "2026-12-14", "check_date:opening_hours" to "2026-12-14"))
        assertEquals("Confirmed 1 POI", ChangesetComment.generate(listOf(poi)))
    }

    // ---- PoiLabel --------------------------------------------------------------------------

    @Test
    fun labels() {
        assertEquals("Fast food", PoiLabel.type(mapOf("amenity" to "fast_food")))
        assertEquals("Clothes shop", PoiLabel.type(mapOf("shop" to "clothes")))
        assertEquals("Shop", PoiLabel.type(mapOf("shop" to "yes")))
        assertEquals("Insurance office", PoiLabel.type(mapOf("office" to "insurance")))
        assertEquals("Clothes shop", PoiLabel.type(mapOf("disused:shop" to "clothes")))
        assertEquals("Dupont", PoiLabel.title(mapOf("shop" to "bakery", "name" to "Dupont")))
        assertEquals("BNP Paribas", PoiLabel.title(mapOf("amenity" to "atm", "brand" to "BNP Paribas")))
        assertEquals("ATM", PoiLabel.title(mapOf("amenity" to "atm")))
    }

    @Test
    fun theMapWritesTheTitleAndCutsALongOne() {
        assertEquals("Dupont", PoiLabel.onMap(mapOf("shop" to "bakery", "name" to "Dupont")))
        assertEquals("ATM", PoiLabel.onMap(mapOf("amenity" to "atm")))
        val forty = "Boulangerie Pâtisserie du Marché Couvert"
        assertEquals(40, forty.length)
        assertEquals(forty, PoiLabel.onMap(mapOf("shop" to "bakery", "name" to forty)))
        // 39 characters and "…"; the space the cut leaves at the end goes too.
        assertEquals(
            "Boulangerie Pâtisserie du Marché Couver…",
            PoiLabel.onMap(mapOf("shop" to "bakery", "name" to forty + "te")),
        )
        assertEquals(
            "Association des Commerçants du Quartier…",
            PoiLabel.onMap(mapOf("office" to "association", "name" to "Association des Commerçants du Quartier de la Gare")),
        )
        // Counted in characters, not in the two halves some of them are stored as.
        val faces = "😀".repeat(41)
        assertEquals("😀".repeat(39) + "…", PoiLabel.onMap(mapOf("shop" to "gift", "name" to faces)))
    }

    @Test
    fun someTagsHaveTheirOwnWording() {
        // The value with the key after it would read wrong for these.
        assertEquals("Bakery", PoiLabel.type(mapOf("shop" to "bakery")))
        assertEquals("Bakery", PoiLabel.type(mapOf("disused:shop" to "bakery")))
        assertEquals("Supermarket", PoiLabel.type(mapOf("shop" to "supermarket")))
        assertEquals("Estate agent", PoiLabel.type(mapOf("office" to "estate_agent")))
        assertEquals("Town hall", PoiLabel.type(mapOf("amenity" to "townhall")))
        assertEquals("Fuel station", PoiLabel.type(mapOf("amenity" to "fuel")))
        assertEquals("Sports club", PoiLabel.type(mapOf("club" to "sport")))
        // Only the first of several values counts, as everywhere else.
        assertEquals("Bakery", PoiLabel.type(mapOf("shop" to "bakery;pastry")))
        // The same value under another key is another thing.
        assertEquals("Bakery", PoiLabel.typeOf("craft", "bakery"))
        assertEquals("Supermarket", PoiLabel.typeOf("amenity", "supermarket"))
        assertEquals("Fuel shop", PoiLabel.typeOf("shop", "fuel"))
    }

    @Test
    fun socialFacilitiesAreNamedAfterTheirKind() {
        fun label(vararg more: Pair<String, String>) = PoiLabel.type(mapOf("amenity" to "social_facility", *more))
        assertEquals("Social facility", label())
        assertEquals("Senior facility", label("social_facility:for" to "senior"))
        assertEquals("Senior facility", label("social_facility" to "day_care", "social_facility:for" to "senior"))
        assertEquals("Nursing home", label("social_facility" to "nursing_home", "social_facility:for" to "senior"))
        assertEquals("Nursing home", label("social_facility" to "nursing_home"))
        assertEquals("Assisted living", label("social_facility" to "assisted_living", "social_facility:for" to "disabled"))
        assertEquals("Retirement home", label("social_facility" to "group_home", "social_facility:for" to "disabled; senior"))
        assertEquals("Social facility", label("social_facility" to "group_home", "social_facility:for" to "juvenile"))
        assertEquals("Social facility", label("social_facility" to "food_bank"))
        // Closed, only the main key changes; and the sub-tags say nothing about another kind of place.
        assertEquals(
            "Nursing home",
            PoiLabel.type(mapOf("disused:amenity" to "social_facility", "social_facility" to "nursing_home")),
        )
        assertEquals("Clinic", PoiLabel.type(mapOf("amenity" to "clinic", "social_facility:for" to "senior")))
    }

    @Test
    fun aBeautySalonThatOnlyDoesNailsIsANailSalon() {
        fun label(vararg more: Pair<String, String>) = PoiLabel.type(mapOf("shop" to "beauty", *more))
        assertEquals("Beauty salon", label())
        assertEquals("Nail salon", label("beauty" to "nails"))
        assertEquals("Nail salon", label("beauty" to " nails ;"))
        assertEquals("Beauty salon", label("beauty" to "nails;waxing"))
        assertEquals("Beauty salon", label("beauty" to "waxing;nails"))
        assertEquals("Beauty salon", label("beauty" to "tanning"))
        // Closed, only the main key changes; and `beauty` says nothing about another kind of place.
        assertEquals("Nail salon", PoiLabel.type(mapOf("disused:shop" to "beauty", "beauty" to "nails")))
        assertEquals("Hairdresser", PoiLabel.type(mapOf("shop" to "hairdresser", "beauty" to "nails")))
    }

    // ---- TagDiff ---------------------------------------------------------------------------

    @Test
    fun diffAndApplyAreInverse() {
        val base = mapOf("shop" to "bakery", "name" to "Dupont", "phone" to "123")
        val edited = mapOf("shop" to "bakery", "name" to "Durand", "check_date" to "2026-12-14")
        val diff = TagDiff.between(base, edited)
        assertEquals(mapOf("name" to "Durand", "check_date" to "2026-12-14", "phone" to null), diff)
        assertEquals(edited, TagDiff.apply(base, diff))
        assertTrue(TagDiff.between(base, base).isEmpty())
    }

    @Test
    fun cleanTrimsAndDropsEmptyTags() {
        val cleaned = TagDiff.clean(mapOf(" name " to "  Dupont ", "phone" to "  ", "" to "x", "note" to "a".repeat(300)))
        assertEquals("Dupont", cleaned["name"])
        assertFalse("phone" in cleaned)
        assertEquals(2, cleaned.size)
        assertEquals(255, cleaned["note"]!!.length)
    }

    private fun editedOn(timestamp: String?, tags: Map<String, String> = mapOf("shop" to "bakery"), changes: Map<String, String?> = emptyMap()) =
        Poi(OsmElement(OsmType.NODE, 7, 3, tags, 0.0, 0.0, timestamp = timestamp), changes)

    @Test
    fun aPoiNobodyEditedForFiveYearsIsPointedOut() {
        // 1825 days before the day of the test is 2021-12-15.
        assertEquals(5, CheckDate.untouchedYears(editedOn("2021-12-15T08:00:00Z"), today, LIMIT))
        assertNull(CheckDate.untouchedYears(editedOn("2021-12-16T08:00:00Z"), today, LIMIT))
        assertNull(CheckDate.untouchedYears(editedOn("2026-11-30T23:59:59Z"), today, LIMIT))
        // The number of years is rounded.
        assertEquals(15, CheckDate.untouchedYears(editedOn("2011-09-12T12:11:16Z"), today, LIMIT))
        assertEquals(5, CheckDate.untouchedYears(editedOn("2021-06-17T00:00:00Z"), today, LIMIT)) // 5.496 years
        assertEquals(6, CheckDate.untouchedYears(editedOn("2021-06-12T00:00:00Z"), today, LIMIT)) // 5.510 years
    }

    @Test
    fun anOldPoiIsPointedOutWhateverItsKindOrState() {
        val church = mapOf("amenity" to "place_of_worship")
        assertEquals(8, CheckDate.untouchedYears(editedOn("2018-12-14T00:00:00Z", church), today, LIMIT))
        val closed = mapOf("disused:shop" to "bakery")
        assertEquals(8, CheckDate.untouchedYears(editedOn("2018-12-14T00:00:00Z", closed), today, LIMIT))
        // An old check date changes nothing: it cannot be younger than the last edit.
        val checkedLongAgo = mapOf("shop" to "bakery", "check_date" to "2019-05-01")
        assertEquals(8, CheckDate.untouchedYears(editedOn("2019-05-01T00:00:00Z", checkedLongAgo), today, LIMIT))
    }

    @Test
    fun onceTheUserHasConfirmedItAnOldPoiIsNoLongerPointedOut() {
        val ticked = editedOn("2015-03-01T00:00:00Z", changes = mapOf("check_date" to "2026-12-14"))
        assertNull(CheckDate.untouchedYears(ticked, today, LIMIT))
        // Taking the tick back brings it back.
        assertEquals(12, CheckDate.untouchedYears(ticked.copy(changes = emptyMap()), today, LIMIT))
    }

    @Test
    fun withoutAnEditTimeNothingIsPointedOut() {
        assertNull(CheckDate.untouchedYears(editedOn(null), today, LIMIT))
        assertNull(CheckDate.untouchedYears(editedOn("long ago"), today, LIMIT))
        assertNull(CheckDate.untouchedYears(editedOn(""), today, LIMIT))
        val added = Poi(OsmElement.newNode(LatLon(48.0, 2.0)), mapOf("shop" to "bakery", "check_date" to "2026-12-14"))
        assertNull(CheckDate.untouchedYears(added, today, LIMIT))
    }

    // ---- ChangesetComment ------------------------------------------------------------------

    private fun poi(id: Long, tags: Map<String, String>, changes: Map<String, String?>) =
        Poi(OsmElement(OsmType.NODE, id, 1, tags, 0.0, 0.0), changes)

    @Test
    fun commentSummarisesWhatWasDone() {
        val edits = listOf(
            poi(1, mapOf("shop" to "bakery"), mapOf("check_date" to "2026-12-14")),
            poi(2, mapOf("shop" to "florist"), mapOf("check_date" to "2026-12-14")),
            poi(3, mapOf("amenity" to "cafe"), mapOf("opening_hours" to "Mo-Fr 08:00-18:00", "check_date" to "2026-12-14")),
            poi(4, mapOf("shop" to "books"), mapOf("shop" to null, "disused:shop" to "books", "check_date" to "2026-12-14")),
        )
        assertEquals(
            "Confirmed 2 POIs; updated 1 POI (opening_hours); marked 1 POI as closed",
            ChangesetComment.generate(edits),
        )
    }

    @Test
    fun commentNamesRemovals() {
        val removed = poi(5, mapOf("shop" to "toys"), mapOf("check_date" to "2026-12-14")).copy(deleted = true)
        assertTrue(removed.isModified)
        assertTrue(poi(6, mapOf("shop" to "toys"), emptyMap()).copy(deleted = true).isModified)
        assertEquals("Removed 1 POI that no longer exists", ChangesetComment.generate(listOf(removed)))
        val confirmed = poi(1, mapOf("shop" to "bakery"), mapOf("check_date" to "2026-12-14"))
        assertEquals(
            "Confirmed 1 POI; removed 2 POIs that no longer exist",
            ChangesetComment.generate(listOf(removed, confirmed, removed.copy(element = removed.element.copy(id = 7)))),
        )
    }

    // ---- new and moved objects -------------------------------------------------------------

    private val here = LatLon(48.857, 2.352)

    @Test
    fun aNewObjectIsANodeWithoutAServerId() {
        val unsaved = OsmElement.newNode(here)
        assertEquals(OsmType.NODE, unsaved.type)
        assertEquals(OsmElement.UNSAVED_ID, unsaved.id)
        assertEquals(0, unsaved.version)
        assertTrue(unsaved.isNew)
        assertTrue("once stored it counts down from -1", unsaved.copy(id = -3).isNew)
        assertEquals("n-3", unsaved.copy(id = -3).key)
        assertEquals(OsmType.NODE to -3L, parseElementKey("n-3"))
        assertFalse(unsaved.copy(id = 12).isNew)

        val poi = Poi(unsaved.copy(id = -1), mapOf("shop" to "bakery", "name" to "Dupont"))
        assertTrue(poi.isNew)
        assertTrue("it is pending by being new", poi.isModified)
        assertEquals(mapOf("shop" to "bakery", "name" to "Dupont"), poi.tags)
        assertEquals(here, poi.position)
    }

    @Test
    fun onlyAFreeStandingNodeCanBeMoved() {
        val node = OsmElement(OsmType.NODE, 1, 1, mapOf("shop" to "bakery"), 48.857, 2.352)
        assertTrue(node.canBeMoved)
        assertFalse("a corner of a building would take the wall along", node.copy(isMember = true).canBeMoved)
        assertFalse(node.copy(type = OsmType.WAY).canBeMoved)
        assertFalse(node.copy(type = OsmType.RELATION).canBeMoved)
    }

    @Test
    fun aMovedPoiIsWhereTheUserPutIt() {
        val poi = poi(1, mapOf("shop" to "bakery"), emptyMap())
        assertEquals(LatLon(0.0, 0.0), poi.position)
        assertFalse(poi.isModified)
        val moved = poi.copy(moved = here)
        assertEquals(here, moved.position)
        assertTrue("a move alone is a pending edit", moved.isModified)
    }

    @Test
    fun positionsAreComparedAsTheServerStoresThem() {
        assertTrue(Geo.samePosition(here, LatLon(48.85700000004, 2.35199999996)))
        assertFalse("one step of the seventh decimal", Geo.samePosition(here, LatLon(48.8570001, 2.352)))
        assertEquals(11.1, Geo.distanceMeters(here, LatLon(48.8571, 2.352)), 0.1)
        assertEquals(LatLon(48.8578676, 2.3529333), Geo.rounded(LatLon(48.857867585645153, 2.3529333043398708)))
        assertEquals(LatLon(-0.1234568, -179.9999999), Geo.rounded(LatLon(-0.12345678, -179.99999994)))
    }

    @Test
    fun commentNamesAdditionsAndMoves() {
        val added = Poi(OsmElement.newNode(here).copy(id = -1), mapOf("shop" to "bakery", "check_date" to "2026-12-15"))
        assertEquals("Added 1 POI", ChangesetComment.generate(listOf(added)))

        val today = mapOf<String, String?>("check_date" to "2026-12-15")
        val movedOnly = poi(1, mapOf("shop" to "bakery"), today).copy(moved = here)
        assertEquals("Moved 1 POI", ChangesetComment.generate(listOf(movedOnly)))
        assertEquals("Moved 1 POI", ChangesetComment.generate(listOf(movedOnly.copy(changes = emptyMap()))))

        val movedAndRenamed = poi(2, mapOf("shop" to "florist"), today + ("name" to "Rose")).copy(moved = here)
        assertEquals("Updated 1 POI (name, position)", ChangesetComment.generate(listOf(movedAndRenamed)))

        val confirmed = poi(3, mapOf("amenity" to "cafe"), today)
        assertEquals(
            "Added 2 POIs; confirmed 1 POI; updated 1 POI (name, position); moved 1 POI",
            ChangesetComment.generate(
                listOf(movedOnly, added, confirmed, movedAndRenamed, added.copy(element = added.element.copy(id = -2)))
            ),
        )
    }

    @Test
    fun commentNamesAnotherKindOfPlace() {
        val today = mapOf<String, String?>("check_date" to "2026-12-17")
        val supermarket = poi(1, mapOf("amenity" to "restaurant"), today + mapOf("amenity" to null, "shop" to "supermarket"))
        assertEquals(
            "Changed the type of 1 POI (amenity=restaurant → shop=supermarket)",
            ChangesetComment.generate(listOf(supermarket)),
        )
        // It had closed: not the old place open again.
        val bank = poi(2, mapOf("disused:shop" to "books"), today + mapOf("disused:shop" to null, "amenity" to "bank"))
        assertEquals(
            "Changed the type of 1 POI (shop=books → amenity=bank)",
            ChangesetComment.generate(listOf(bank)),
        )
        val closed = poi(3, mapOf("shop" to "toys"), today + mapOf("shop" to null, "disused:shop" to "toys"))
        val reopened = poi(4, mapOf("disused:shop" to "toys"), today + mapOf("shop" to "toys", "disused:shop" to null))
        val exact = poi(5, mapOf("shop" to "yes"), today + ("shop" to "toys"))
        assertEquals(
            "Updated 1 POI (shop); changed the type of 2 POIs; marked 1 POI as closed; marked 1 POI as open again",
            ChangesetComment.generate(listOf(supermarket, bank, closed, reopened, exact)),
        )
    }
}
