package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A pending edit meets another version of its object. */
class EditMergeTest {

    private val downloaded = mapOf("shop" to "bakery", "name" to "Dupont", "opening_hours" to "Mo-Fr 07:00-19:00")

    private fun element(
        tags: Map<String, String> = downloaded,
        version: Int = 3,
        lat: Double = 48.857,
        isMember: Boolean = false,
    ) = OsmElement(OsmType.NODE, 1, version, tags, lat, 2.352, isMember = isMember)

    /** What the user made of the downloaded object. */
    private fun edit(vararg changes: Pair<String, String?>) = Poi(element(), mapOf(*changes))

    private fun server(vararg changes: Pair<String, String?>) =
        element(TagDiff.apply(downloaded, mapOf(*changes)), version = 4)

    private val newHours = "opening_hours" to "Mo-Sa 08:00-20:00"
    private val theirHours = "opening_hours" to "Mo-Su 06:00-13:00"

    // ---- no conflict -----------------------------------------------------------------------

    @Test
    fun changesToDifferentTagsAreBothKept() {
        val merged = EditMerge.onto(edit(newHours), server("phone" to "+33 1 23"))
        assertTrue(merged.conflicts.isEmpty())
        assertEquals(mapOf(newHours), merged.changes)
        assertEquals("+33 1 23", merged.tags["phone"])
        assertEquals(4, merged.element.version)
        assertEquals("the next comparison starts from here", merged.element.tags, merged.base)
        assertNull(EditMerge.note(edit(newHours), merged))
    }

    @Test
    fun whatTheServerAlreadyHasIsNoChangeAnyMore() {
        val merged = EditMerge.onto(edit("name" to "Durand", "phone" to null, "check_date" to "2026-12-14"), server("name" to "Durand"))
        assertEquals(mapOf("check_date" to "2026-12-14"), merged.changes)
        assertTrue(merged.conflicts.isEmpty())

        assertFalse("nothing is left to upload", EditMerge.onto(edit("name" to "Durand"), server("name" to "Durand")).isModified)
    }

    @Test
    fun theSameVersionChangesNothing() {
        val poi = edit(newHours, "check_date" to "2026-12-14")
        assertEquals(poi, EditMerge.onto(poi, poi.element))
    }

    // ---- check dates -----------------------------------------------------------------------

    @Test
    fun theLaterCheckDateWinsWithoutAQuestion() {
        val mine = edit("check_date" to "2026-12-14")
        val older = EditMerge.onto(mine, server("check_date" to "2026-12-12"))
        assertTrue(older.conflicts.isEmpty())
        assertEquals("2026-12-14", older.tags["check_date"])

        val later = EditMerge.onto(mine, server("check_date" to "2026-12-15"))
        assertTrue(later.conflicts.isEmpty())
        assertEquals("2026-12-15", later.tags["check_date"])
        assertFalse(later.isModified)
    }

    @Test
    fun theDateOfASingleTagFollowsItsTag() {
        val mine = edit(newHours, "check_date:opening_hours" to "2026-12-14")
        val disputed = EditMerge.onto(mine, server(theirHours, "check_date:opening_hours" to "2026-12-15"))
        assertEquals("it is not asked about", listOf("opening_hours"), disputed.conflicts.map { it.key })
        assertEquals("2026-12-14", EditMerge.keepMine(disputed).tags["check_date:opening_hours"])
        assertEquals("2026-12-15", EditMerge.takeTheirs(disputed).tags["check_date:opening_hours"])
    }

    // ---- conflicts -------------------------------------------------------------------------

    @Test
    fun theSameTagChangedToSomethingElseIsAConflict() {
        val before = edit(newHours, "phone" to "+33 1 23")
        val merged = EditMerge.onto(before, server(theirHours))
        assertEquals(
            listOf(TagConflict("opening_hours", mine = newHours.second, theirs = theirHours.second)),
            merged.conflicts,
        )
        assertEquals("the user goes on seeing their own", newHours.second, merged.tags["opening_hours"])
        assertEquals(EditNote.Conflict("n1", "Dupont"), EditMerge.note(before, merged))
    }

    @Test
    fun aRemovedTagCountsAsAChange() {
        assertEquals(
            listOf(TagConflict("opening_hours", mine = null, theirs = theirHours.second)),
            EditMerge.onto(edit("opening_hours" to null), server(theirHours)).conflicts,
        )
        assertEquals(
            listOf(TagConflict("opening_hours", mine = newHours.second, theirs = null)),
            EditMerge.onto(edit(newHours), server("opening_hours" to null)).conflicts,
        )
    }

    @Test
    fun anAnswerSettlesTheConflictAndKeepsTheRest() {
        val merged = EditMerge.onto(edit(newHours, "phone" to "+33 1 23"), server(theirHours, "website" to "https://d.example"))

        val mine = EditMerge.keepMine(merged)
        assertTrue(mine.conflicts.isEmpty())
        assertEquals(mapOf("phone" to "+33 1 23", newHours), mine.changes)

        val theirs = EditMerge.takeTheirs(merged)
        assertTrue(theirs.conflicts.isEmpty())
        assertEquals(mapOf<String, String?>("phone" to "+33 1 23"), theirs.changes)
        assertEquals(theirHours.second, theirs.tags["opening_hours"])
        assertEquals("https://d.example", theirs.tags["website"])
    }

    @Test
    fun aSettledConflictComesBackOnlyWhenTheyChangeItAgain() {
        val settled = EditMerge.keepMine(EditMerge.onto(edit(newHours), server(theirHours)))
        assertTrue(EditMerge.onto(settled, server(theirHours, "phone" to "1").copy(version = 5)).conflicts.isEmpty())
        assertEquals(1, EditMerge.onto(settled, server("opening_hours" to "24/7").copy(version = 5)).conflicts.size)
    }

    @Test
    fun anOpenConflictSurvivesAnotherVersionAndGoesWhenTheyGiveWay() {
        val open = EditMerge.onto(edit(newHours), server(theirHours))
        val still = EditMerge.onto(open, server(theirHours, "phone" to "1").copy(version = 5))
        assertEquals(open.conflicts, still.conflicts)
        assertNull("the user has been told already", EditMerge.note(open, still))

        // They put it back to what it was when the user changed it.
        val reverted = EditMerge.onto(still, server().copy(version = 6))
        assertTrue(reverted.conflicts.isEmpty())
        assertEquals(mapOf<String, String?>(newHours), reverted.changes)
        // Or they came to the same result.
        assertFalse(EditMerge.onto(still, server(newHours).copy(version = 6)).isModified)
    }

    // ---- tags that belong together ---------------------------------------------------------

    @Test
    fun closedAndOpenAreTheSameTag() {
        val closed = edit("shop" to null, "disused:shop" to "bakery")
        val merged = EditMerge.onto(closed, server("shop" to "pastry"))
        assertEquals(
            setOf(TagConflict("shop", null, "pastry"), TagConflict("disused:shop", "bakery", null)),
            merged.conflicts.toSet(),
        )
        val theirs = EditMerge.takeTheirs(merged)
        assertFalse("not open and closed at once", "disused:shop" in theirs.tags)
        assertEquals("pastry", theirs.tags["shop"])
        val mine = EditMerge.keepMine(merged)
        assertFalse("shop" in mine.tags)
        assertEquals("bakery", mine.tags["disused:shop"])
    }

    @Test
    fun closedByBothInDifferentWaysIsStillAConflict() {
        // Theirs already lacks "shop", as the user's does. That alone must not hide the rest.
        val merged = EditMerge.onto(edit("shop" to null, "disused:shop" to "bakery"), server("shop" to null))
        assertEquals(listOf(TagConflict("disused:shop", "bakery", null)), merged.conflicts)
        assertEquals(merged.conflicts, EditMerge.onto(merged, merged.element.copy(version = 5)).conflicts)
    }

    @Test
    fun whichBusinessItIsIsDecidedAsAWhole() {
        val mine = edit("name" to "Chic", "shop" to "clothes", newHours)
        val merged = EditMerge.onto(
            mine,
            server("name" to "Zara", "brand" to "Zara", "brand:wikidata" to "Q147662", "addr:street" to "Rue X"),
        )
        assertEquals(setOf("name", "shop", "brand", "brand:wikidata"), merged.conflicts.map { it.key }.toSet())

        val kept = EditMerge.keepMine(merged).tags
        assertEquals("Chic", kept["name"])
        assertFalse("no Chic of the brand Zara", "brand" in kept || "brand:wikidata" in kept)
        assertEquals("not part of the question", "Rue X", kept["addr:street"])

        val given = EditMerge.takeTheirs(merged).tags
        assertEquals("Zara", given["name"])
        assertEquals("bakery", given["shop"])
        assertEquals("their brand, the user's hours", newHours.second, given["opening_hours"])
    }

    @Test
    fun aBrandAddedToTheNameTheUserDidNotTouchIsNoConflict() {
        val merged = EditMerge.onto(edit("shop" to "pastry"), server("brand" to "Dupont", "brand:wikidata" to "Q1"))
        assertTrue(merged.conflicts.isEmpty())
        assertEquals(mapOf<String, String?>("shop" to "pastry"), merged.changes)
    }

    // ---- saving ----------------------------------------------------------------------------

    @Test
    fun savingOnAnOldCopyDoesNotUndoWhatOthersDid() {
        // The editor was opened on version 3; version 4 arrived while it was open.
        val seen = Poi(element())
        val saved = EditMerge.saved(seen, downloaded + newHours)
        val merged = EditMerge.onto(saved, server("phone" to "+33 1 23"))
        assertEquals(mapOf<String, String?>(newHours), merged.changes)
        assertEquals("+33 1 23", merged.tags["phone"])
    }

    @Test
    fun aTickLeavesAConflictOpenAndAnotherValueSettlesIt() {
        val open = EditMerge.onto(edit(newHours), server(theirHours))
        val ticked = EditMerge.saved(open, open.tags + ("check_date" to "2026-12-15"))
        assertEquals(open.conflicts, ticked.conflicts)

        val retyped = EditMerge.saved(open, open.tags + ("opening_hours" to "Mo-Su 08:00-20:00"))
        assertTrue(retyped.conflicts.isEmpty())
        assertEquals("Mo-Su 08:00-20:00", retyped.tags["opening_hours"])
    }

    @Test
    fun savingWithoutAChangeLeavesNothing() {
        assertFalse(EditMerge.saved(edit(newHours), downloaded).isModified)
    }

    // ---- removals and moves ----------------------------------------------------------------

    @Test
    fun aRemovalIsOnlyForTheVersionTheUserSaw() {
        val removal = Poi(element(), mapOf("check_date" to "2026-12-14"), deleted = true)
        assertTrue(EditMerge.onto(removal, element()).deleted)

        val dropped = EditMerge.onto(removal, server("name" to "Chic"))
        assertFalse(dropped.isModified)
        assertEquals("Chic", dropped.tags["name"])
        assertEquals(EditNote.NotRemoved("Dupont"), EditMerge.note(removal, dropped))
    }

    @Test
    fun aMoveStaysUnlessItIsDoneOrBecomesImpossible() {
        val target = LatLon(48.8571, 2.352)
        val moved = Poi(element(), moved = target)
        assertSame(target, EditMerge.onto(moved, server("phone" to "1")).moved)
        assertNull("already there", EditMerge.onto(moved, element(version = 4, lat = 48.8571)).moved)
        assertNull("part of a way", EditMerge.onto(moved, element(version = 4, isMember = true)).moved)
    }
}
