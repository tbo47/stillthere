package io.github.tbo47.stillthere.core.osm

/**
 * A tag the user and somebody else have both changed, to different values, since the user's copy
 * was downloaded. Null stands for "the tag is not there".
 */
data class TagConflict(val key: String, val mine: String?, val theirs: String?)

/** What a newer version from the server did to a pending edit, where the user has to know. */
sealed interface EditNote {
    val title: String

    /** Both changed the same tag: the edit waits until the user has chosen. */
    data class Conflict(val key: String, override val title: String) : EditNote

    /** The POI the user wanted to remove has changed: the removal is dropped. */
    data class NotRemoved(override val title: String) : EditNote

    /** Somebody deleted the object: the edit is dropped with it. */
    data class Gone(override val title: String) : EditNote
}

/**
 * Puts a pending edit onto another version of its object than the one it was made on.
 *
 * Three states of the tags are compared: what the user's edit was based on ([Poi.base]), what
 * the user made of it ([Poi.tags]) and what the server has now. A tag only one side has changed
 * is nobody's problem. A tag both have changed to different values is a conflict; the edit then
 * keeps the old base for it, and that difference is all that marks the conflict
 * ([Poi.conflicts]). It is gone once the user has chosen ([keepMine], [takeTheirs]).
 *
 * Some tags only make sense together, so a conflict about one of them is decided for all:
 *
 * - the open and the closed form of a main tag are the same tag (`shop`, `disused:shop`);
 * - the main tag, the name and the brand say *which business* this is. Half of one and half of
 *   the other would describe a business that does not exist ([group]).
 *
 * Check dates never conflict. Of two values of `check_date` the later day wins; the date of a
 * single tag (`check_date:opening_hours`) goes the way of its tag.
 */
object EditMerge {

    fun conflicts(poi: Poi): List<TagConflict> {
        val theirs = poi.element.tags
        if (poi.changes.isEmpty() || poi.base == theirs) return emptyList()
        val open = disputed(poi.base, poi.tags, theirs)
        return (theirs.keys + poi.tags.keys)
            .filter { !CheckDate.isCheckKey(it) && group(it) in open && poi.tags[it] != theirs[it] }
            .map { TagConflict(it, mine = poi.tags[it], theirs = theirs[it]) }
    }

    /**
     * The same edit on [fresh], the version the server has now. What [fresh] already says is no
     * change any more; the result may have nothing left to upload ([Poi.isModified]).
     *
     * A request to remove the object is about the version the user was looking at, so it does not
     * survive another one. A move does, unless the object turned out to be part of a way.
     */
    fun onto(poi: Poi, fresh: OsmElement): Poi {
        if (poi.deleted && fresh.version != poi.element.version) return Poi(fresh)
        val mine = poi.tags
        val theirs = fresh.tags
        val open = disputed(poi.base, mine, theirs)
        val changes = LinkedHashMap<String, String?>()
        for ((key, value) in poi.changes) {
            if (group(key) in open || theirs[key] == value) continue
            if (key == CheckDate.KEY && checkedLater(theirs[key], than = value, base = poi.base[key])) continue
            changes[key] = value
        }
        // While it is undecided the user goes on seeing their own version, whole.
        for (key in mine.keys + theirs.keys) {
            if (group(key) in open && mine[key] != theirs[key]) changes[key] = mine[key]
        }
        return poi.copy(
            element = fresh,
            changes = changes,
            moved = poi.moved?.takeIf { fresh.canBeMoved && !Geo.samePosition(it, LatLon(fresh.lat, fresh.lon)) },
            base = baseOn(theirs, poi.base, open),
        )
    }

    /**
     * The edit after the user saved [tags] for [poi], which is the POI as they saw it.
     *
     * A conflict they did not touch - ticking "Still here" says nothing about the opening hours -
     * stays open; changing one of its tags again settles it.
     *
     * @param position null leaves the object where it is, a pending move included. A position is
     *                 ignored for an object that cannot be moved ([OsmElement.canBeMoved]).
     */
    fun saved(poi: Poi, tags: Map<String, String>, position: LatLon? = null): Poi {
        val after = TagDiff.clean(tags)
        val theirs = poi.element.tags
        val touched = (poi.tags.keys + after.keys)
            .filter { !CheckDate.isCheckKey(it) && poi.tags[it] != after[it] }
            .mapTo(HashSet(), ::group)
        val here = LatLon(poi.element.lat, poi.element.lon)
        return poi.copy(
            changes = TagDiff.between(theirs, after),
            error = null,
            deleted = false,
            moved = (position ?: poi.moved)?.takeIf { poi.element.canBeMoved && !Geo.samePosition(it, here) },
            base = baseOn(theirs, poi.base, disputed(poi.base, poi.tags, theirs) - touched),
        )
    }

    /** The user has seen the other version and stands by their own. */
    fun keepMine(poi: Poi): Poi = poi.copy(base = poi.element.tags)

    /** The user gives way where there is a conflict. Their other changes stay. */
    fun takeTheirs(poi: Poi): Poi {
        val open = disputed(poi.base, poi.tags, poi.element.tags)
        return poi.copy(changes = poi.changes.filterKeys { group(it) !in open }, base = poi.element.tags)
    }

    /** What the user should be told when [before] has become [after]; null when nothing. */
    fun note(before: Poi, after: Poi): EditNote? = when {
        before.deleted && !after.deleted -> EditNote.NotRemoved(PoiLabel.title(before.tags))
        after.conflicts.isNotEmpty() && after.conflicts != before.conflicts ->
            EditNote.Conflict(after.key, PoiLabel.title(after.tags))
        else -> null
    }

    /** The groups in which both sides have changed the same tag to something different. */
    private fun disputed(base: Map<String, String>, mine: Map<String, String>, theirs: Map<String, String>): Set<String> {
        if (base == theirs) return emptySet()
        return (base.keys + mine.keys + theirs.keys)
            .filterNot(CheckDate::isCheckKey)
            .groupBy(::slot)
            .filterValues { keys ->
                keys.any { mine[it] != base[it] } && keys.any { theirs[it] != base[it] } && keys.any { mine[it] != theirs[it] }
            }
            .keys.mapTo(HashSet(), ::group)
    }

    /** [theirs], except that an [open] conflict keeps what the user's edit was based on. */
    private fun baseOn(theirs: Map<String, String>, base: Map<String, String>, open: Set<String>): Map<String, String> =
        if (open.isEmpty()) theirs
        else theirs.filterKeys { group(it) !in open } + base.filterKeys { group(it) in open }

    private fun checkedLater(theirs: String?, than: String?, base: String?): Boolean {
        if (theirs == base) return false
        val day = CheckDate.parse(theirs) ?: return false
        return CheckDate.parse(than)?.isBefore(day) == true
    }

    /** `disused:shop` and `shop` are one tag in two states; any other key stands for itself. */
    private fun slot(key: String): String {
        val bare = PoiKind.clearPrefix(key)
        return if (bare in PoiKind.MAIN_KEYS) bare else key
    }

    /** The tags that are decided together, named after one of them. */
    private fun group(key: String): String {
        val slot = slot(CheckDate.subjectOf(key) ?: key)
        return if (slot in PoiKind.AMENITY_MAIN_KEYS || slot == "brand" || slot.startsWith("brand:")) "name"
        else slot.removeSuffix(":wikidata")
    }
}
