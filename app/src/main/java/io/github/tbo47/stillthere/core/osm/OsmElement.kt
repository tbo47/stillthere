package io.github.tbo47.stillthere.core.osm

enum class OsmType(val apiName: String, val letter: Char) {
    NODE("node", 'n'),
    WAY("way", 'w'),
    RELATION("relation", 'r');

    companion object {
        fun fromApiName(name: String): OsmType? = entries.firstOrNull { it.apiName == name }
        fun fromLetter(letter: Char): OsmType? = entries.firstOrNull { it.letter == letter }
    }
}

data class OsmMember(val type: OsmType, val ref: Long, val role: String)

/**
 * One OSM object as the server knows it, reduced to what the app needs: its tags, a single
 * position, and (for ways and relations) the references that must be sent back unchanged when
 * the tags are uploaded.
 *
 * For a node, [lat]/[lon] is the node itself. For a way it is the centre of the bounding box of
 * its nodes; for a relation, of whichever members were part of the download.
 */
data class OsmElement(
    val type: OsmType,
    val id: Long,
    val version: Int,
    val tags: Map<String, String>,
    val lat: Double,
    val lon: Double,
    val nodeRefs: List<Long> = emptyList(),
    val members: List<OsmMember> = emptyList(),
    /** ISO-8601 time of the last edit on the server, e.g. `2024-05-01T10:00:00Z`. */
    val timestamp: String? = null,
    /**
     * True when a way or a relation refers to this object (a node on a building outline, the
     * outer way of a multipolygon...). Known from the download the object came with; a single
     * object fetched on its own carries no such information and keeps what was known before.
     */
    val isMember: Boolean = false,
) {
    /** `n123`, `w123` or `r123`: unique across types, used as the local primary key. */
    val key: String get() = elementKey(type, id)

    /**
     * Only a node that nothing else refers to can be deleted outright. Deleting a way would take
     * a building or a plot with it, and the server refuses to delete a node that is in use.
     */
    val canBeDeleted: Boolean get() = type == OsmType.NODE && !isMember

    /**
     * The same goes for moving: a way or relation has no single point to move, and a node on a
     * building outline would drag the wall along. Nothing on the server stops that, so the app
     * has to.
     */
    val canBeMoved: Boolean get() = type == OsmType.NODE && !isMember

    /**
     * True for an object the user added that the server does not know yet. Its id is not a
     * server id: [UNSAVED_ID] while it only exists in the editor, and once it is stored a number
     * below zero, counted down from -1 on this device. Its version is 0. The upload creates it
     * and stores it again under the id the server gave it.
     */
    val isNew: Boolean get() = id <= 0

    /**
     * This object, fetched on its own, completed from the copy the app already had ([known]): it
     * may come without a position (a relation) and never says whether something refers to it.
     */
    fun keepingWhatAFetchLacks(known: OsmElement): OsmElement = copy(
        lat = if (lat.isNaN()) known.lat else lat,
        lon = if (lon.isNaN()) known.lon else lon,
        isMember = isMember || known.isMember,
    )

    companion object {
        /** The id of a new object that has not been stored yet. */
        const val UNSAVED_ID = 0L

        /** A node the user is about to add at this position, without tags yet. */
        fun newNode(position: LatLon): OsmElement =
            OsmElement(OsmType.NODE, UNSAVED_ID, version = 0, tags = emptyMap(), lat = position.lat, lon = position.lon)
    }
}

fun elementKey(type: OsmType, id: Long): String = "${type.letter}$id"

fun parseElementKey(key: String): Pair<OsmType, Long>? {
    if (key.length < 2) return null
    val type = OsmType.fromLetter(key[0]) ?: return null
    val id = key.substring(1).toLongOrNull() ?: return null
    return type to id
}
