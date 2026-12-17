package io.github.tbo47.stillthere.core.nsi

import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.types.TypeChange

/** One existing tag that picking a suggestion would overwrite ([after] set) or remove (null). */
data class TagReplacement(val key: String, val before: String, val after: String?)

/** Turns a picked name suggestion into tag changes on the edited object. */
object NsiApply {

    /** For these, the brand is not the name of the machine: `name` must stay empty. */
    private val NAMELESS_AMENITIES = setOf("atm", "vending_machine", "payment_terminal")

    /**
     * The tags of the object after the suggestion was picked.
     *
     * - every tag of the suggestion is set, except keys it asks to preserve when the object
     *   already has them;
     * - `brand` / `brand:*` tags the suggestion does not have are leftovers of a previous brand
     *   and are removed;
     * - if the suggestion is filed under another key than the object's current type (a shop that
     *   became a restaurant), the old type tag is removed, and with it what only completes it
     *   (`healthcare=pharmacy` beside `amenity=pharmacy`), as [TypeChange] does;
     * - if the suggestion has no `name`, whatever was typed to find it is discarded and the
     *   object keeps the name it had.
     *
     * @param current      the object's tags right now, `name` holding what the user has typed
     * @param originalName the `name` the object had before the user started typing, if any
     */
    fun apply(current: Map<String, String>, originalName: String?, item: NsiItem): Map<String, String> {
        val suggested = LinkedHashMap(item.tags)
        if (isNameless(item)) {
            suggested.keys.removeAll { it == "name" || it.startsWith("name:") }
        }

        val result = LinkedHashMap(current)
        val original = originalName?.takeIf { it.isNotBlank() }
        if (original != null) result["name"] = original else result.remove("name")

        result.keys.removeAll { (it == "brand" || it.startsWith("brand:")) && it !in suggested }

        val oldMain = PoiKind.mainKey(result)
        val withoutType = TypeChange.withoutType(result).keys.toSet()
        if (item.key !in result) {
            result.keys.retainAll(withoutType)
        } else if (oldMain == item.key && result[oldMain] != item.value) {
            // The main tag itself is replaced below, unless the entry asks to preserve it.
            result.keys.retainAll(withoutType + oldMain)
        }

        for ((k, v) in suggested) {
            val existing = result[k]
            val preserved = !existing.isNullOrBlank() && item.preserveTags.any { it.containsMatchIn(k) }
            if (!preserved) result[k] = v
        }
        return result
    }

    /** A cash machine and the like: the entry's name is the brand again, not a name to give it. */
    internal fun isNameless(item: NsiItem): Boolean =
        item.tags["amenity"] in NAMELESS_AMENITIES && item.tags["name"] == item.tags["brand"]

    /**
     * What would change on an object that is recognised as [item] ([NsiIndex.match]). Unlike
     * [apply], which serves a user who has just chosen the brand, this is offered unasked and
     * therefore only completes:
     *
     * - a tag the object does not have is added;
     * - of the tags it has, only the brand's own are brought in line: `brand` and `brand:*`, or
     *   `operator` and `operator:*` for an entry identified by `operator:wikidata`. A cuisine,
     *   opening hours or `takeaway=no` somebody put there stay, and so does anything the entry
     *   asks to preserve;
     * - if the object names another brand (its id differs from the entry's), that id is among
     *   the tags brought in line, and what else the object says about the old brand and the
     *   entry does not (`brand:wikipedia`, …) is removed, as [apply] does: it would describe a
     *   brand the object no longer claims to be;
     * - the kind of place is never touched: no POI key is added or changed;
     * - the name is not changed here (see [BrandMatch.spelling]); an object without a name gets
     *   the entry's, except a cash machine and the like;
     * - a second identity in the entry – the operator of a brand, a network – is added only if
     *   the object has nothing that contradicts it. Half of it (the id of one company beside the
     *   name of another) would be worse than none.
     */
    fun changes(current: Map<String, String>, item: NsiItem): List<TagChange> {
        val idKey = item.idKey ?: return emptyList()
        fun family(key: String) = key.substringBefore(':')
        fun existing(key: String) = current[key]?.takeIf { it.isNotBlank() }

        val own = family(idKey)
        val contradicted = item.tags.keys
            .filter { it.endsWith(":wikidata") && it != idKey }
            .map { family(it) }
            .filterTo(HashSet()) { other ->
                item.tags.any { (k, v) -> family(k) == other && existing(k).let { it != null && it != v } }
            }
        val nameless = isNameless(item)

        fun preserved(key: String) = item.preserveTags.any { it.containsMatchIn(key) }

        val result = ArrayList<TagChange>()
        for ((k, v) in item.tags) {
            val before = existing(k)
            if (before == v) continue
            val family = family(k)
            when {
                k in PoiKind.AMENITY_MAIN_KEYS -> continue
                family == "name" && (nameless || before != null) -> continue
                family in contradicted -> continue
                before != null && family != own -> continue
                before != null && preserved(k) -> continue
            }
            result.add(TagChange(k, before, v))
        }
        if (result.any { it.key == idKey && it.before != null }) {
            for ((k, v) in current) {
                if (k.startsWith("$own:") && k !in item.tags && v.isNotBlank() && !preserved(k)) {
                    result.add(TagChange(k, v, null))
                }
            }
        }
        return result
    }

    /** The tags after the user has accepted [match], with or without the index's spelling of the name. */
    fun complete(current: Map<String, String>, match: BrandMatch, withSpelling: Boolean): Map<String, String> {
        val result = LinkedHashMap(current)
        for (change in match.changes) {
            if (change.after == null) result.remove(change.key) else result[change.key] = change.after
        }
        if (withSpelling && match.spelling != null) result["name"] = match.spelling
        return result
    }

    /**
     * The tags after the user has said the object is not [item]: `not:brand:wikidata=Q…` (or
     * `not:operator:wikidata`), the tag by which OpenStreetMap editors are told not to suggest
     * a brand to a namesake. An id that is listed already is not added twice.
     */
    fun rejected(current: Map<String, String>, item: NsiItem): Map<String, String> {
        val idKey = item.idKey ?: return current
        val id = item.tags.getValue(idKey)
        val key = "not:$idKey"
        val listed = current[key].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }
        return if (id in listed) current else current + (key to (listed + id).joinToString(";"))
    }

    /**
     * The existing values that [after] replaces or drops, for a confirmation prompt. The name is
     * left out: the user was editing it, so its change is no surprise.
     */
    fun replacements(before: Map<String, String>, after: Map<String, String>): List<TagReplacement> =
        before.entries
            .filter { (k, v) -> k != "name" && v.isNotBlank() && after[k] != v }
            .map { (k, v) -> TagReplacement(k, v, after[k]) }
}
