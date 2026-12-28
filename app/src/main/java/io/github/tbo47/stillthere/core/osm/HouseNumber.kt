package io.github.tbo47.stillthere.core.osm

/**
 * A house number to write on the map: [text] at the position of the object that carries it.
 * [key] is that object's (`n123`, `w123`, `r123`).
 */
data class HouseNumber(val key: String, val lat: Double, val lon: Double, val text: String)

/**
 * Which house numbers the map shows, and how they are written.
 *
 * They come from the same download as the POIs, not from the tiles of the street map: those
 * keep only one of each number per tile where the addresses do not name their street (Paris:
 * 9 numbers of 93 around one café), so most of a street's numbers are not in them.
 */
object HouseNumbers {
    const val TAG = "addr:housenumber"

    /** A text longer than this is cut to one character less and "…". */
    const val MAX_LENGTH = 10

    /** Whether the object carries a number at all; cheap, for sifting a download. */
    fun has(tags: Map<String, String>): Boolean = TAG in tags

    /**
     * What is written for the value of the tag, or null for nothing. A list of numbers
     * (`1;3;5` or `1,3,5`) is written as its first and last with a dash between them.
     */
    fun text(value: String?): String? {
        val parts = value.orEmpty().split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val text = if (parts.size == 1) parts[0] else "${parts.first()}–${parts.last()}"
        return if (text.length > MAX_LENGTH) text.take(MAX_LENGTH - 1).trimEnd() + "…" else text
    }

    /**
     * The numbers of the objects of a download: of every object that has one and a position,
     * where the object is – a node's own, the middle of a building.
     *
     * Not those of POIs. A POI's number would stand under its marker, where nothing is written,
     * and the building it is in mostly has the number as well. [isPoi] says what a POI is.
     *
     * And every address once. Where addresses name their street, the same one is often on
     * several objects: the door, the building, a ticket machine in front of it. Objects with the
     * same number and the same street no more than [SAME_ADDRESS_M] apart are one address, and
     * the number is written on the one that is most likely the door: the one with the fewest
     * tags besides its address, then a node before a way before a relation, then the lowest id.
     * Objects that do not name their street are never taken for the same address: at a corner
     * two streets can have the same number.
     */
    fun of(elements: List<OsmElement>, isPoi: (Map<String, String>) -> Boolean): List<HouseNumber> {
        val found = elements.mapNotNull { e ->
            if (e.lat.isNaN() || e.lon.isNaN() || isPoi(e.tags)) return@mapNotNull null
            text(e.tags[TAG])?.let { e to HouseNumber(e.key, e.lat, e.lon, it) }
        }
        val dropped = HashSet<String>()
        found.filter { (e, _) -> street(e.tags) != null }
            .groupBy { (e, number) -> street(e.tags) to number.text }
            .values.filter { it.size > 1 }
            .forEach { same ->
                val kept = ArrayList<HouseNumber>()
                for ((_, number) in same.sortedWith(likelyDoorFirst)) {
                    val there = kept.any { Geo.distanceMeters(it.lat, it.lon, number.lat, number.lon) <= SAME_ADDRESS_M }
                    if (there) dropped.add(number.key) else kept.add(number)
                }
            }
        return found.map { it.second }.filter { it.key !in dropped }
    }

    /** Objects with the same number and street count as one address up to this far apart. */
    const val SAME_ADDRESS_M = 50.0

    private fun street(tags: Map<String, String>): String? = tags["addr:street"] ?: tags["addr:place"]

    private val likelyDoorFirst: Comparator<Pair<OsmElement, HouseNumber>> =
        compareBy<Pair<OsmElement, HouseNumber>> { (e, _) -> e.tags.keys.count { !it.startsWith("addr:") } }
            .thenBy { (e, _) -> e.type.ordinal }
            .thenBy { (e, _) -> e.id }
}
