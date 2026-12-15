package io.github.tbo47.stillthere.data

import io.github.tbo47.stillthere.core.osm.EditMerge
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.core.osm.TagDiff
import java.time.Instant
import java.time.temporal.ChronoUnit

data class UploadResult(
    val changesetId: Long?,
    /** How many objects were created, changed or deleted on the server. */
    val uploaded: Int,
    /** One line per object that needs the user's attention. */
    val problems: List<String>,
    /** The objects that were not sent because the user has to choose first ([Poi.conflicts]). */
    val undecided: List<String> = emptyList(),
)

/** What an upload writes back to the local database. Implemented by [PoiStore]. */
interface UploadStore {
    fun putElement(element: OsmElement, now: Long)
    fun deleteElement(key: String)
    fun deleteEdit(key: String)
    fun setEditError(key: String, error: String?)

    /** Stores a newer version of the object and what that made of its pending edit. */
    fun putMerged(poi: Poi, now: Long)

    /** Forgets the pending move of the object and keeps its other pending changes. */
    fun dropMove(key: String)
}

/**
 * Sends pending edits to OpenStreetMap in one changeset, one object at a time, so that a problem
 * with one object does not hold back the others. Blocking; call from a background thread.
 *
 * Kept free of Android classes so that the decisions below can be tested against a fake server.
 *
 * **Tag edits.** If the object was changed on the server in the meantime, its current version is
 * fetched and the edit is applied on top of it ([EditMerge]), as long as nobody else changed the
 * same tags. If somebody did, the user has to choose: the edit stays pending, as do edits that
 * were waiting for such a choice already.
 *
 * **Moves** ([Poi.moved]) go out with the tag edit of the object, as its new position. Before
 * that the server is asked whether a way uses the node, because the answer in the local database
 * may be days old: if one does, the node stays where it is, the move is dropped and the user is
 * told; the tag changes are still uploaded. After a conflict the move is applied to the fresh
 * version like the tags.
 *
 * **New objects** ([Poi.isNew]) are created, then stored under the id the server gave them in
 * place of the local one.
 *
 * **Removals** ([Poi.deleted]). A node nothing refers to is deleted. Anything else - a way, a
 * relation, a node that is part of one - keeps its shape and is tagged as gone instead
 * ([PoiKind.markGone]); the same happens when the server refuses a deletion because the node
 * turned out to be in use. A removal is never applied to a version the user has not seen: if
 * the object was changed in the meantime, the fresh version is stored, the removal is dropped,
 * and the user is told to have another look.
 */
class Uploader(
    private val api: OsmApi,
    private val store: UploadStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private enum class Outcome { DONE, NOTHING_TO_DO, CHANGED_ELSEWHERE, UNDECIDED }

    /**
     * @throws OsmApiException when the changeset cannot be opened or the login is refused
     * @throws java.io.IOException when the network fails; edits not yet sent stay pending
     */
    fun upload(edits: List<Poi>, comment: String, createdBy: String): UploadResult {
        val (waiting, ready) = edits.partition { it.conflicts.isNotEmpty() }
        val undecided = waiting.mapTo(ArrayList()) { it.key }
        val problems = waiting.mapTo(ArrayList()) { undecidedText(PoiLabel.title(it.tags)) }
        if (ready.isEmpty()) return UploadResult(null, 0, problems, undecided)

        val changesetId = api.createChangeset(
            mapOf("comment" to comment, "created_by" to createdBy, "source" to "survey")
        )
        var uploaded = 0
        try {
            for (poi in ready) {
                val title = PoiLabel.title(poi.tags)
                try {
                    val outcome = when {
                        poi.isNew -> create(poi, changesetId)
                        poi.deleted -> remove(poi, changesetId)
                        else -> update(poi, changesetId, title, problems)
                    }
                    when (outcome) {
                        Outcome.DONE -> uploaded++
                        Outcome.NOTHING_TO_DO -> Unit
                        Outcome.CHANGED_ELSEWHERE -> problems.add(
                            "$title was changed by someone else since you downloaded it, so it was not removed. " +
                                "Have another look at it"
                        )
                        Outcome.UNDECIDED -> {
                            undecided.add(poi.key)
                            problems.add(undecidedText(title))
                        }
                    }
                } catch (e: OsmApiException) {
                    if (e.isUnauthorized) throw e
                    if (e.isGone && !poi.isNew) {
                        forget(poi.key)
                        problems.add("$title no longer exists on the server; your change to it was dropped")
                    } else {
                        store.setEditError(poi.key, e.message)
                        problems.add("$title: ${e.message}")
                    }
                }
            }
        } finally {
            runCatching { api.closeChangeset(changesetId) }
        }
        return UploadResult(changesetId, uploaded, problems, undecided)
    }

    private fun undecidedText(title: String) =
        "$title was changed by someone else too. It is not uploaded until you choose which version to keep"

    private fun create(poi: Poi, changesetId: Long): Outcome {
        val element = poi.element.copy(tags = poi.tags)
        val id = api.createElement(element, changesetId)
        forget(poi.key)
        val created = Instant.ofEpochMilli(now()).truncatedTo(ChronoUnit.SECONDS).toString()
        store.putElement(element.copy(id = id, version = 1, timestamp = created), now())
        return Outcome.DONE
    }

    private fun update(edit: Poi, changesetId: Long, title: String, problems: MutableList<String>): Outcome {
        var poi = edit
        if (poi.moved != null) {
            if (poi.element.canBeMoved && api.nodeIsInWay(poi.element.id)) {
                poi = poi.copy(element = poi.element.copy(isMember = true))
                store.putElement(poi.element, now())
            }
            if (!poi.element.canBeMoved) {
                store.dropMove(poi.key)
                poi = poi.copy(moved = null)
                problems.add("$title is part of a way (a building outline, for example), so it was not moved")
            }
        }
        for (attempt in 0..1) {
            val element = poi.element
            val target = poi.moved?.takeUnless { Geo.samePosition(it, LatLon(element.lat, element.lon)) }
            if (poi.tags == element.tags && target == null) {
                store.deleteEdit(poi.key)
                return Outcome.NOTHING_TO_DO
            }
            val next = element.copy(
                tags = poi.tags,
                lat = target?.lat ?: element.lat,
                lon = target?.lon ?: element.lon,
            )
            try {
                val newVersion = api.updateElement(next, changesetId)
                store.putElement(next.copy(version = newVersion), now())
                store.deleteEdit(poi.key)
                return Outcome.DONE
            } catch (e: OsmApiException) {
                if (!e.isConflict || attempt > 0) throw e
                val fresh = api.fetchElement(element.type, element.id)
                    ?: throw OsmApiException(410, "deleted on the server")
                poi = EditMerge.onto(poi, fresh.keepingWhatAFetchLacks(element))
                store.putMerged(poi, now())
                if (poi.conflicts.isNotEmpty()) return Outcome.UNDECIDED
            }
        }
        return Outcome.NOTHING_TO_DO
    }

    private fun remove(poi: Poi, changesetId: Long): Outcome {
        var element = poi.element
        if (element.canBeDeleted) {
            try {
                api.deleteElement(element, changesetId)
                forget(poi.key)
                return Outcome.DONE
            } catch (e: OsmApiException) {
                when {
                    e.isGone -> return alreadyGone(poi)
                    e.isConflict -> return changedElsewhere(poi)
                    e.isInUse -> {
                        // A way or relation uses the node after all: remember that, and say
                        // "gone" with tags instead.
                        element = element.copy(isMember = true)
                        store.putElement(element, now())
                    }
                    else -> throw e
                }
            }
        }

        val goneTags = PoiKind.markGone(TagDiff.apply(element.tags, poi.changes))
        try {
            api.updateElement(element.copy(tags = goneTags), changesetId)
            forget(poi.key) // it is no POI any more
            return Outcome.DONE
        } catch (e: OsmApiException) {
            return when {
                e.isGone -> alreadyGone(poi)
                e.isConflict -> changedElsewhere(poi)
                else -> throw e
            }
        }
    }

    /** Somebody else deleted it first: exactly what was wanted. */
    private fun alreadyGone(poi: Poi): Outcome {
        forget(poi.key)
        return Outcome.NOTHING_TO_DO
    }

    private fun changedElsewhere(poi: Poi): Outcome {
        val fresh = api.fetchElement(poi.element.type, poi.element.id) ?: return alreadyGone(poi)
        store.putElement(fresh.keepingWhatAFetchLacks(poi.element), now())
        store.deleteEdit(poi.key)
        return Outcome.CHANGED_ELSEWHERE
    }

    private fun forget(key: String) {
        store.deleteEdit(key)
        store.deleteElement(key)
    }

}
