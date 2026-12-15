package io.github.tbo47.stillthere.data

import android.content.Context
import io.github.tbo47.stillthere.core.nsi.NsiIndex
import io.github.tbo47.stillthere.core.nsi.RegionIndex
import io.github.tbo47.stillthere.core.osm.ChangesetComment
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.EditMerge
import io.github.tbo47.stillthere.core.osm.EditNote
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.core.osm.TagDiff
import io.github.tbo47.stillthere.core.osm.parseElementKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Whether the surroundings of a position have been downloaded. */
enum class AreaStatus { MISSING, STALE, FRESH }

data class NearbyPoi(val poi: Poi, val distanceMeters: Double)

/** What a download brought. */
class Downloaded(
    /** How many POIs there are in the box. */
    val count: Int,
    /** What it did to pending edits, where the user has to know. */
    val notes: List<EditNote>,
    /**
     * Objects with a pending edit that should have been in the box and were not: deleted, moved
     * away, or no POI any more. Which of these is for [Repository.fetchCurrent] to find out.
     */
    val missing: List<String>,
)

/**
 * Everything the screens need from the data side: downloaded POIs, pending edits, upload, and the
 * name suggestions for the current area. All functions are safe to call from the main thread.
 */
class Repository(
    private val context: Context,
    private val store: PoiStore,
    private val api: OsmApi,
) {
    private val uploader = Uploader(api, store)

    private val _revision = MutableStateFlow(0)
    /** Changes whenever stored POIs or edits change; observers re-query when it does. */
    val revision: StateFlow<Int> = _revision

    /**
     * Held while a pending edit is read, changed and written back, so that a version arriving
     * from the server and the user's finger do not overwrite each other. Never during a request.
     */
    private val editMutex = Mutex()

    private suspend fun <T> editing(block: () -> T): T = withContext(Dispatchers.IO) {
        editMutex.withLock { block() }.also { changed() }
    }

    private fun changed() = _revision.update { it + 1 }
    private fun now() = System.currentTimeMillis()

    // ---- reading ---------------------------------------------------------------------------

    /**
     * The [limit] nearest POIs within [radiusMeters] of the position, nearest first. The one with
     * the key [keep] comes along at the end when it is within the radius but not among them.
     */
    suspend fun nearest(
        lat: Double,
        lon: Double,
        radiusMeters: Double,
        limit: Int,
        keep: String? = null,
    ): List<NearbyPoi> =
        withContext(Dispatchers.IO) {
            store.poisIn(Geo.boxAround(lat, lon, radiusMeters))
                // An edited object stays visible whatever the edit turned it into, except
                // one the user removed: that is gone from the list until the removal is undone.
                .filter { !it.deleted && (PoiKind.isPoi(it.tags) || it.isModified) }
                // A moved object is where the user put it, not where the server has it.
                .map { NearbyPoi(it, Geo.distanceMeters(lat, lon, it.position.lat, it.position.lon)) }
                .filter { it.distanceMeters <= radiusMeters }
                .sortedBy { it.distanceMeters }
                .filterIndexed { index, nearby -> index < limit || nearby.poi.key == keep }
        }

    suspend fun poi(key: String): Poi? = withContext(Dispatchers.IO) { store.poi(key) }

    suspend fun editedPois(): List<Poi> = withContext(Dispatchers.IO) { store.editedPois() }

    suspend fun editCount(): Int = withContext(Dispatchers.IO) { store.editCount() }

    /** How many pending edits wait for the user to choose between two versions. */
    suspend fun conflictCount(): Int = editedPois().count { it.conflicts.isNotEmpty() }

    /** When the pending edit that has waited longest was last changed (epoch ms); null without edits. */
    suspend fun oldestEditAt(): Long? = withContext(Dispatchers.IO) { store.oldestEditAt() }

    /**
     * [AreaStatus.FRESH] if the [CHECK_RADIUS_M] around the position lie inside one box
     * downloaded less than [STALE_AFTER_MS] ago, [AreaStatus.STALE] if only inside older ones.
     */
    suspend fun areaStatus(lat: Double, lon: Double): AreaStatus = withContext(Dispatchers.IO) {
        val needed = Geo.boxAround(lat, lon, CHECK_RADIUS_M)
        val covering = store.areas().filter { it.bbox.contains(needed) }
        when {
            covering.isEmpty() -> AreaStatus.MISSING
            covering.any { now() - it.downloaded < STALE_AFTER_MS } -> AreaStatus.FRESH
            else -> AreaStatus.STALE
        }
    }

    // ---- download --------------------------------------------------------------------------

    /**
     * Fetches the POIs of the box reaching [DOWNLOAD_RADIUS_M] from the position in every
     * direction and replaces what was stored for it. Pending edits are put onto the versions
     * that came ([EditMerge]).
     */
    suspend fun download(lat: Double, lon: Double): Downloaded {
        val bbox = Geo.boxAround(lat, lon, DOWNLOAD_RADIUS_M)
        val elements = withContext(Dispatchers.IO) {
            api.downloadMap(bbox, keep = PoiKind::isPoi).filter { !it.lat.isNaN() && !it.lon.isNaN() }
        }
        return editing {
            val fresh = elements.associateBy { it.key }
            val edits = store.editedPois().filter { !it.isNew }
            store.replaceArea(bbox, elements, now())
            val notes = ArrayList<EditNote>()
            for (before in edits) {
                val element = fresh[before.key] ?: continue
                val after = EditMerge.onto(before, element)
                store.putMerged(after, now())
                EditMerge.note(before, after)?.let(notes::add)
            }
            val missing = edits.filter { it.key !in fresh && bbox.contains(it.element.lat, it.element.lon) }
            Downloaded(elements.size, notes, missing.map { it.key })
        }
    }

    // ---- comparing a pending edit with the server ------------------------------------------

    /**
     * The version of the object the server has right now, or null if it was deleted there.
     * Stores nothing: that is for [reconcile].
     */
    suspend fun fetchCurrent(key: String): OsmElement? = withContext(Dispatchers.IO) {
        val (type, id) = parseElementKey(key) ?: return@withContext null
        api.fetchElement(type, id)
    }

    /**
     * Puts the pending edit of the object onto [current], what [fetchCurrent] has returned. The
     * edit may have changed, or be gone, since the request was sent; an answer that is no news
     * any more is ignored.
     * @return what the user should know, or null
     */
    suspend fun reconcile(key: String, current: OsmElement?): EditNote? = editing {
        val before = store.poi(key)
        when {
            before == null -> null
            current == null -> {
                store.deleteEdit(key)
                store.deleteElement(key)
                // To somebody who wanted it removed, or has no change waiting, this is no news.
                if (before.isModified && !before.deleted) EditNote.Gone(PoiLabel.title(before.tags)) else null
            }
            current.version <= before.element.version -> null
            else -> {
                val after = EditMerge.onto(before, current.keepingWhatAFetchLacks(before.element))
                store.putMerged(after, now())
                EditMerge.note(before, after)
            }
        }
    }

    /**
     * The user's answer to [Poi.conflicts]: their own version or the server's.
     * @param seen the POI as it was when they were asked; if yet another version has arrived
     *             since, the answer holds for what they saw and the rest is compared again
     */
    suspend fun resolve(seen: Poi, keepMine: Boolean): Unit = editing {
        val stored = store.poi(seen.key)
        if (stored != null) {
            val decided = if (keepMine) EditMerge.keepMine(seen) else EditMerge.takeTheirs(seen)
            store.putEdit(EditMerge.onto(decided, stored.element), now())
        }
    }

    suspend fun clearDownloads() = withContext(Dispatchers.IO) {
        store.clearDownloads()
        changed()
    }

    // ---- editing ---------------------------------------------------------------------------

    /**
     * Records [tags] as what the object should look like, and [position] as where it is. Only
     * the difference to the server's version is stored; when there is none, the pending edit is
     * removed.
     *
     * @param seen     the POI as the user saw it when they made the change. A download or a check
     *                 may have stored a newer version since: the change is what the user did to
     *                 the one they saw, and is put onto the newer one like any other edit.
     * @param position null leaves the object where it is, a pending move included. A position
     *                 is ignored for an object that cannot be moved ([OsmElement.canBeMoved]).
     * @return what the user should know, or null
     */
    suspend fun saveTags(seen: Poi, tags: Map<String, String>, position: LatLon? = null): EditNote? = editing {
        val stored = store.poi(seen.key)
        if (seen.isNew) {
            // Not on the server yet: it is simply stored where it was put last, and without
            // tags there is nothing left of it.
            val changes = TagDiff.between(emptyMap(), TagDiff.clean(tags))
            when {
                stored == null -> Unit
                changes.isEmpty() -> {
                    store.deleteEdit(seen.key)
                    store.deleteElement(seen.key)
                }
                else -> {
                    if (position != null) {
                        store.putElement(stored.element.copy(lat = position.lat, lon = position.lon), now())
                    }
                    store.putEdit(stored.copy(changes = changes), now())
                }
            }
            null
        } else {
            val saved = EditMerge.saved(seen, tags, position)
            // Gone from the latest download: kept for now, the check that follows will tell.
            if (stored == null) store.putElement(seen.element, now())
            val after = if (stored == null) saved else EditMerge.onto(saved, stored.element)
            store.putEdit(after, now())
            EditMerge.note(seen, after)
        }
    }

    /**
     * Stores a POI the user found missing on the map: a node at [position] with [tags]. It is
     * listed like any other from now on and created on the server by the next upload.
     * @return its key, or null when there are no tags to store
     */
    suspend fun add(position: LatLon, tags: Map<String, String>): String? = editing {
        val changes = TagDiff.between(emptyMap(), TagDiff.clean(tags))
        if (changes.isEmpty()) return@editing null
        val element = OsmElement.newNode(position).copy(id = store.nextNewId())
        store.putElement(element, now())
        store.putEdit(Poi(element, changes), now())
        element.key
    }

    /**
     * Asks for the object to be removed from the map with the next upload; see [Uploader] for
     * what that does to it. Any other pending change to it is replaced: only the day it was
     * found missing is kept, as its check date. Not for an object the user added: that one is
     * thrown away with [revert].
     * @param seen the POI as the user saw it when they decided. If another version has arrived
     *             since, nothing is removed ([EditNote.NotRemoved])
     */
    suspend fun markDeleted(seen: Poi, today: LocalDate): EditNote? = editing {
        val stored = store.poi(seen.key)
        val changes = TagDiff.between(seen.element.tags, CheckDate.confirmed(seen.element.tags, today))
        val removal = Poi(seen.element, changes, deleted = true)
        if (stored == null) store.putElement(seen.element, now())
        val after = if (stored == null) removal else EditMerge.onto(removal, stored.element)
        if (after.deleted) store.putEdit(after, now())
        EditMerge.note(removal, after)
    }

    /**
     * Takes a removal back: the object's pending edit is again what it was [before] it. Nothing
     * happens when the object has turned out to be gone.
     */
    suspend fun restoreEdit(before: Poi): Unit = editing {
        val stored = store.poi(before.key)
        if (stored != null) store.putEdit(EditMerge.onto(before, stored.element), now())
    }

    /**
     * Throws the pending edit of the object away, including a request to remove it. An object
     * the user added is gone with it.
     */
    suspend fun revert(key: String): Unit = editing {
        val poi = store.poi(key)
        store.deleteEdit(key)
        if (poi?.isNew == true) store.deleteElement(key)
    }

    // ---- upload ----------------------------------------------------------------------------

    /** Describes what an upload would send now, so without the edits that wait for a choice. */
    suspend fun suggestedComment(): String = ChangesetComment.generate(editedPois().filter { it.conflicts.isEmpty() })

    /**
     * Uploads all pending edits in one changeset; [Uploader] has the rules.
     *
     * @throws OsmApiException when the changeset cannot be opened (not logged in...)
     */
    suspend fun upload(comment: String): UploadResult = withContext(Dispatchers.IO) {
        val edits = store.editedPois()
        val text = comment.trim().ifEmpty { suggestedComment() }.take(TagDiff.MAX_LENGTH)
        try {
            uploader.upload(edits, text, AppInfo.createdBy)
        } finally {
            changed()
        }
    }

    // ---- name suggestions ------------------------------------------------------------------

    private val nsiMutex = Mutex()
    private var regions: RegionIndex? = null
    private var nsi: NsiIndex? = null

    /**
     * The name-suggestion-index entries valid at the position. The first call reads the bundled
     * assets, which takes a moment; later calls nearby return the same index.
     */
    suspend fun nsiAt(lat: Double, lon: Double): NsiIndex = withContext(Dispatchers.Default) {
        nsiMutex.withLock {
            val regionIndex = regions ?: readLines(ASSET_REGIONS) { RegionIndex.load(it) }.also { regions = it }
            val codes = regionIndex.codesAt(lat, lon)
            nsi?.takeIf { it.isValidAt(codes, lat, lon) }
                ?: readLines(ASSET_NSI) { NsiIndex.load(it, codes, lat, lon) }.also { nsi = it }
        }
    }

    /** Lower-case ISO 3166-1 alpha-2 code of the country at the position, or null at sea. */
    suspend fun countryAt(lat: Double, lon: Double): String? = withContext(Dispatchers.Default) {
        nsiMutex.withLock {
            val regionIndex = regions ?: readLines(ASSET_REGIONS) { RegionIndex.load(it) }.also { regions = it }
            regionIndex.countryAt(lat, lon)
        }
    }

    private fun <T> readLines(asset: String, block: (Sequence<String>) -> T): T =
        context.assets.open(asset).bufferedReader(Charsets.UTF_8).useLines(block)

    companion object {
        /** Half the side of the box fetched by one download. */
        const val DOWNLOAD_RADIUS_M = 500.0

        /** How much around a position must be downloaded for the position to count as covered. */
        const val CHECK_RADIUS_M = 100.0

        /** Downloaded data older than this is fetched again when the user gets there. */
        const val STALE_AFTER_MS = 3L * 24 * 60 * 60 * 1000

        private const val ASSET_NSI = "nsi.jsonl"
        private const val ASSET_REGIONS = "regions.jsonl"
    }
}
