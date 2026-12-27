package io.github.tbo47.stillthere.core.sheet

import org.junit.Assert.assertEquals
import org.junit.Test

class PoiSheetTest {

    private fun arriving(
        stop: SheetStop,
        placing: Boolean = false,
        editing: Boolean = false,
        dirty: Boolean = false,
        selected: Boolean = true,
    ) = PoiSheet.arriving(stop, placing, editing, dirty, selected)

    @Test
    fun theSheetIsWhereTheAppIsAt() {
        assertEquals(SheetStop.HIDDEN, PoiSheet.wanted(placing = false, editing = false, selected = false))
        assertEquals(SheetStop.PREVIEW, PoiSheet.wanted(placing = false, editing = false, selected = true))
        assertEquals(SheetStop.DETAILS, PoiSheet.wanted(placing = false, editing = true, selected = true))
        // A POI that is being added is in the editor without being selected.
        assertEquals(SheetStop.DETAILS, PoiSheet.wanted(placing = false, editing = true, selected = false))
    }

    @Test
    fun choosingAPositionNeedsTheWholeMap() {
        assertEquals(SheetStop.HIDDEN, PoiSheet.wanted(placing = true, editing = true, selected = true))
        assertEquals(SheetStop.HIDDEN, PoiSheet.wanted(placing = true, editing = false, selected = false))
        // And nothing is done about a sheet that moves meanwhile.
        for (stop in SheetStop.entries) {
            assertEquals(SheetAnswer(true, SheetAction.NOTHING), arriving(stop, placing = true, editing = true, dirty = true))
        }
    }

    @Test
    fun pullingThePreviewUpOpensTheEditor() {
        assertEquals(SheetAnswer(true, SheetAction.OPEN_EDITOR), arriving(SheetStop.DETAILS))
    }

    @Test
    fun pushingThePreviewAwayDeselects() {
        assertEquals(SheetAnswer(true, SheetAction.DESELECT), arriving(SheetStop.HIDDEN))
    }

    @Test
    fun pushingTheEditorDownClosesIt() {
        assertEquals(SheetAnswer(true, SheetAction.CLOSE_EDITOR), arriving(SheetStop.PREVIEW, editing = true))
    }

    @Test
    fun anEditorPushedOutOfSightEndsAtThePreview() {
        // Sent back, and closed: without the editor the sheet belongs at the preview.
        assertEquals(SheetAnswer(false, SheetAction.CLOSE_EDITOR), arriving(SheetStop.HIDDEN, editing = true))
        assertEquals(SheetStop.PREVIEW, PoiSheet.wanted(placing = false, editing = false, selected = true))
    }

    @Test
    fun unsavedChangesAreNotLostToAGesture() {
        assertEquals(SheetAnswer(false, SheetAction.ASK_DISCARD), arriving(SheetStop.PREVIEW, editing = true, dirty = true))
        assertEquals(SheetAnswer(false, SheetAction.ASK_DISCARD), arriving(SheetStop.HIDDEN, editing = true, dirty = true))
        // A POI that is being added counts as changed from the start, and is not selected.
        assertEquals(
            SheetAnswer(false, SheetAction.ASK_DISCARD),
            arriving(SheetStop.HIDDEN, editing = true, dirty = true, selected = false),
        )
    }

    @Test
    fun whereTheAppSendsTheSheetThereIsNothingLeftToDo() {
        assertEquals(SheetAnswer(true, SheetAction.NOTHING), arriving(SheetStop.PREVIEW))
        assertEquals(SheetAnswer(true, SheetAction.NOTHING), arriving(SheetStop.DETAILS, editing = true, dirty = true))
        assertEquals(SheetAnswer(true, SheetAction.NOTHING), arriving(SheetStop.HIDDEN, selected = false))
    }

    @Test
    fun aSheetLeftSomewhereWithNothingToShowIsLetGo() {
        // Nothing is selected: there is no editor to open, and the app sends the sheet away.
        assertEquals(SheetAnswer(true, SheetAction.NOTHING), arriving(SheetStop.DETAILS, selected = false))
        assertEquals(SheetAnswer(true, SheetAction.NOTHING), arriving(SheetStop.PREVIEW, selected = false))
    }
}
