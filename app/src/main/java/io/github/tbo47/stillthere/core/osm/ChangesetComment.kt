package io.github.tbo47.stillthere.core.osm

/** Proposes the changeset comment for a batch of pending edits. The user can still reword it. */
object ChangesetComment {

    /** What stands for a changed position in the list of changed keys. */
    const val POSITION = "position"

    /**
     * For example: `Added 1 POI; confirmed 4 POIs; updated 2 POIs (opening_hours, name); marked
     * 1 POI as closed`.
     *
     * - *added*: the object is new ([Poi.isNew]);
     * - *removed*: the user asked for the POI to be deleted;
     * - *confirmed*: nothing changed but `check_date` (and per-tag dates like `check_date:opening_hours`);
     * - *moved*: as confirmed, but the position changed;
     * - *closed* / *reopened*: the main tag moved into or out of the `disused:` namespace;
     * - *updated*: everything else, with the most frequently changed keys named; a new position
     *   counts as the key [POSITION].
     */
    fun generate(edits: List<Poi>): String {
        var added = 0
        var confirmed = 0
        var moved = 0
        var closed = 0
        var reopened = 0
        var updated = 0
        var removed = 0
        val keyCounts = LinkedHashMap<String, Int>()

        for (poi in edits) {
            val keys = poi.changes.keys.filterNot(CheckDate::isCheckKey)
            val wasDisused = PoiKind.isDisused(poi.element.tags)
            val isDisused = PoiKind.isDisused(poi.tags)
            when {
                poi.isNew -> added++
                poi.deleted -> removed++
                keys.isEmpty() -> if (poi.moved != null) moved++ else confirmed++
                isDisused && !wasDisused -> closed++
                wasDisused && !isDisused -> reopened++
                else -> {
                    updated++
                    for (k in keys) keyCounts[k] = (keyCounts[k] ?: 0) + 1
                    if (poi.moved != null) keyCounts[POSITION] = (keyCounts[POSITION] ?: 0) + 1
                }
            }
        }

        val parts = ArrayList<String>()
        if (added > 0) parts.add("added ${pois(added)}")
        if (confirmed > 0) parts.add("confirmed ${pois(confirmed)}")
        if (updated > 0) {
            val keys = keyCounts.entries.sortedByDescending { it.value }.take(MAX_KEYS).map { it.key }
            val more = if (keyCounts.size > MAX_KEYS) ", ..." else ""
            parts.add("updated ${pois(updated)} (${keys.joinToString(", ")}$more)")
        }
        if (moved > 0) parts.add("moved ${pois(moved)}")
        if (closed > 0) parts.add("marked ${pois(closed)} as closed")
        if (reopened > 0) parts.add("marked ${pois(reopened)} as open again")
        if (removed > 0) parts.add("removed ${pois(removed)} that ${if (removed == 1) "no longer exists" else "no longer exist"}")
        return parts.joinToString("; ").replaceFirstChar { it.uppercaseChar() }
    }

    private fun pois(n: Int) = if (n == 1) "1 POI" else "$n POIs"

    private const val MAX_KEYS = 4
}
