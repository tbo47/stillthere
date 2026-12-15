package io.github.tbo47.stillthere.core.osm

/**
 * A pending edit is stored as the difference to the downloaded tags: key -> new value, or
 * key -> null when the key is to be removed. Keeping only the difference means a fresher
 * version of the same object can be put underneath it ([EditMerge]).
 */
object TagDiff {

    fun between(base: Map<String, String>, edited: Map<String, String>): Map<String, String?> {
        val diff = LinkedHashMap<String, String?>()
        for ((k, v) in edited) if (base[k] != v) diff[k] = v
        for (k in base.keys) if (k !in edited) diff[k] = null
        return diff
    }

    fun apply(base: Map<String, String>, diff: Map<String, String?>): Map<String, String> {
        if (diff.isEmpty()) return base
        val result = LinkedHashMap(base)
        for ((k, v) in diff) if (v == null) result.remove(k) else result[k] = v
        return result
    }

    /**
     * Tidies tags typed by a user: trims keys and values, drops empty ones, and cuts values to
     * the 255 characters the OSM API accepts.
     */
    fun clean(tags: Map<String, String>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for ((k, v) in tags) {
            val key = k.trim()
            val value = v.trim()
            if (key.isEmpty() || value.isEmpty()) continue
            result[key.take(MAX_LENGTH)] = value.take(MAX_LENGTH)
        }
        return result
    }

    const val MAX_LENGTH = 255
}

/**
 * A POI together with the user's not yet uploaded changes to it. Usually it was downloaded; one
 * the user added ([isNew]) has an [element] without tags and all its tags in [changes].
 */
data class Poi(
    val element: OsmElement,
    val changes: Map<String, String?> = emptyMap(),
    /** Why the last upload of [changes] was refused, if it was. */
    val error: String? = null,
    /**
     * The user asked for this POI to be removed from the map. It is no longer listed; the next
     * upload deletes it, or tags it as gone when it cannot be deleted ([OsmElement.canBeDeleted]).
     * [changes] then only holds the check date of the day it was found missing.
     */
    val deleted: Boolean = false,
    /**
     * Where the user moved it to, when that is not uploaded yet. Only for objects the server
     * knows: a new one is simply stored where it was put last.
     */
    val moved: LatLon? = null,
    /**
     * The server's tags that [changes] were made on. The same as those of [element], except where
     * a newer version of it disagrees with the user and they have not chosen yet ([conflicts]).
     */
    val base: Map<String, String> = element.tags,
) {
    val key: String get() = element.key
    val isNew: Boolean get() = element.isNew
    val isModified: Boolean get() = changes.isNotEmpty() || deleted || moved != null || isNew

    /** The tags as the user currently sees them: downloaded tags with [changes] applied. */
    val tags: Map<String, String> by lazy { TagDiff.apply(element.tags, changes) }

    /**
     * Where somebody else has changed the same tags as the user, to something different. Such an
     * edit is not uploaded before the user has chosen; see [EditMerge].
     */
    val conflicts: List<TagConflict> by lazy { EditMerge.conflicts(this) }

    /** Where the user currently sees it. */
    val position: LatLon get() = moved ?: LatLon(element.lat, element.lon)
}
