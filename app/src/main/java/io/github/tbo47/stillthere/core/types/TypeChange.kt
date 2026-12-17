package io.github.tbo47.stillthere.core.types

import io.github.tbo47.stillthere.core.osm.PoiKind

/**
 * An object that turns out to be another kind of place: the restaurant that became a
 * supermarket, or the cafe that was mapped as a bar.
 *
 * The object itself stays - its history, position, shape and address are those of the premises -
 * and only the tags that say what it is are exchanged. What else the old business may have left
 * behind is for the user to decide, see `ObsoleteTags`.
 */
object TypeChange {

    /** Main tag -> the keys that only complete it, e.g. `healthcare` for `amenity=pharmacy`. */
    private val COMPANIONS: Map<String, Set<String>> =
        PoiTypes.ALL.groupBy { it.tag }.mapValues { (_, types) -> types.flatMapTo(HashSet()) { it.extraTags.keys } }

    /** Values that do not say which kind of place it is, so that a better one is no other kind. */
    private val UNSPECIFIC = setOf("yes", "organic")

    /** What the object is, open or closed: `shop=bakery`, also for `disused:shop=bakery`. */
    fun mainTag(tags: Map<String, String>): String? =
        PoiKind.mainKey(tags)?.let { "${PoiKind.clearPrefix(it)}=${tags.getValue(it)}" }

    /** The keys of [tags] that say what the object is: its main key and those that go with it. */
    private fun typeKeys(tags: Map<String, String>): Set<String> {
        val main = PoiKind.mainKey(tags) ?: return emptySet()
        if (PoiKind.clearPrefix(main) !in PoiKind.AMENITY_MAIN_KEYS) return emptySet()
        val keys = hashSetOf(main)
        keys += COMPANIONS[mainTag(tags)].orEmpty()
        if (main.startsWith(PoiKind.DISUSED)) {
            // Closing moved every POI key there; all of them are about the place that closed.
            PoiKind.AMENITY_MAIN_KEYS.mapTo(keys) { PoiKind.DISUSED + it }
            keys += "disused"
        }
        return keys
    }

    /** [tags] without what says which kind of place it is; a building stays a building. */
    fun withoutType(tags: Map<String, String>): Map<String, String> = tags - typeKeys(tags)

    /**
     * The tags of the object once it is [type] - the tags of a [PoiType], main tag first. A closed
     * place is open again: there is something else in it now.
     *
     * A second kind of place on the object (`amenity=cafe` + `shop=books`) is left alone, unless
     * the object would go on being taken for that one ([PoiKind.mainKey]) and not for [type].
     */
    fun apply(tags: Map<String, String>, type: Map<String, String>): Map<String, String> {
        val old = typeKeys(tags)
        val main = PoiKind.mainKey(tags)
        val result = LinkedHashMap<String, String>()
        for ((key, value) in tags) {
            if (key == main && key in old) result.putAll(type) // in its place in the list of tags
            if (key !in old && key !in type) result[key] = value
        }
        result.putAll(type)

        val wanted = type.keys.first()
        while (true) {
            val shown = PoiKind.mainKey(result) ?: break
            if (shown == wanted || !PoiKind.isPoi(mapOf(shown to result.getValue(shown)))) break
            result.remove(shown)
        }
        return result
    }

    /**
     * True when [after] is another kind of place than [before]. Closing, reopening, a more exact
     * value (`shop=yes` -> `shop=clothes`), one more value (`bakery` -> `bakery;pastry`) and a
     * second kind beside the first are not.
     */
    fun isAnotherType(before: Map<String, String>, after: Map<String, String>): Boolean {
        val (oldKey, oldValues) = split(before) ?: return false
        val (newKey, newValues) = split(after) ?: return false
        if (oldKey == newKey && oldValues.any { it in UNSPECIFIC }) return false
        if (oldKey == newKey) return newValues.none { it in oldValues }
        // Another key comes first now; the old kind may still be there beside it.
        return valuesOf(after[oldKey].orEmpty()).none { it in oldValues }
    }

    private fun split(tags: Map<String, String>): Pair<String, List<String>>? {
        val main = PoiKind.mainKey(tags) ?: return null
        val key = PoiKind.clearPrefix(main).takeIf { it in PoiKind.AMENITY_MAIN_KEYS } ?: return null
        return key to valuesOf(tags.getValue(main))
    }

    private fun valuesOf(value: String): List<String> = value.split(';').map { it.trim() }.filter { it.isNotEmpty() }
}
