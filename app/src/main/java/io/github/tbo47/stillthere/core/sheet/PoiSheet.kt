package io.github.tbo47.stillthere.core.sheet

/** Where the sheet at the foot of the map can rest. */
enum class SheetStop {
    /** Out of sight, below the screen. */
    HIDDEN,

    /** A few lines about the selected POI, the map above them. */
    PREVIEW,

    /** All the way up: the editor of the POI. */
    DETAILS,
}

/** What the app does about the sheet arriving at a stop, see [PoiSheet.arriving]. */
enum class SheetAction {
    NOTHING,

    /** Opens the editor of the selected POI. */
    OPEN_EDITOR,

    /** Closes the editor; nothing in it would be lost. */
    CLOSE_EDITOR,

    /** Asks whether to throw away what was changed in the editor. */
    ASK_DISCARD,

    /** No POI is selected any more. */
    DESELECT,
}

/**
 * The answer to the sheet heading for a stop.
 * @param allowed false sends it back to where it was
 */
data class SheetAnswer(val allowed: Boolean, val action: SheetAction)

/**
 * The rules of the sheet at the foot of the map. It shows what the app is at, so its place
 * follows from that ([wanted]). The user can also move it by hand, and then the app follows the
 * sheet ([arriving]): pulling the preview up opens the editor, pushing the editor down closes it.
 */
object PoiSheet {
    /**
     * Where the sheet belongs.
     * @param placing  a position is being chosen on the map, which needs all of the screen
     * @param editing  the editor is open
     * @param selected a POI is selected
     */
    fun wanted(placing: Boolean, editing: Boolean, selected: Boolean): SheetStop = when {
        placing -> SheetStop.HIDDEN
        editing -> SheetStop.DETAILS
        selected -> SheetStop.PREVIEW
        else -> SheetStop.HIDDEN
    }

    /**
     * The sheet is about to come to rest at [stop]: the user let go of it on its way there, or
     * tapped its handle, or the app itself sent it. Where it is the app's own doing (the stop is
     * the [wanted] one) there is nothing left to do.
     *
     * Unsaved changes are never lost to a gesture: the sheet goes back up and the user is asked.
     * An editor pushed all the way down ends at the preview, not out of sight: the POI stays
     * selected until the preview itself is pushed away.
     *
     * @param dirty the open editor holds something that closing it would lose
     */
    fun arriving(
        stop: SheetStop,
        placing: Boolean,
        editing: Boolean,
        dirty: Boolean,
        selected: Boolean,
    ): SheetAnswer {
        if (placing || stop == wanted(placing, editing, selected)) return SheetAnswer(true, SheetAction.NOTHING)
        return when (stop) {
            SheetStop.DETAILS -> SheetAnswer(true, if (selected) SheetAction.OPEN_EDITOR else SheetAction.NOTHING)
            SheetStop.PREVIEW -> when {
                !editing -> SheetAnswer(true, SheetAction.NOTHING)
                dirty -> SheetAnswer(false, SheetAction.ASK_DISCARD)
                else -> SheetAnswer(true, SheetAction.CLOSE_EDITOR)
            }
            SheetStop.HIDDEN -> when {
                !editing -> SheetAnswer(true, SheetAction.DESELECT)
                dirty -> SheetAnswer(false, SheetAction.ASK_DISCARD)
                // Not allowed, yet the editor closes: the sheet is then sent to the preview.
                else -> SheetAnswer(false, SheetAction.CLOSE_EDITOR)
            }
        }
    }
}
