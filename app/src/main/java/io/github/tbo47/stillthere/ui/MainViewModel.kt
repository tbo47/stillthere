package io.github.tbo47.stillthere.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tbo47.stillthere.AppContainer
import io.github.tbo47.stillthere.core.ai.ExtractedPoi
import io.github.tbo47.stillthere.core.ai.PoiTagApplier
import io.github.tbo47.stillthere.core.links.Links
import io.github.tbo47.stillthere.core.links.QrContent
import io.github.tbo47.stillthere.core.nsi.NsiIndex
import io.github.tbo47.stillthere.core.osm.AutoDownload
import io.github.tbo47.stillthere.core.osm.BBox
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.EditNote
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.core.osm.TagDiff
import io.github.tbo47.stillthere.data.AreaStatus
import io.github.tbo47.stillthere.data.GpsNeed
import io.github.tbo47.stillthere.data.NearbyPoi
import io.github.tbo47.stillthere.data.OsmApiException
import io.github.tbo47.stillthere.data.ai.AiMethod
import io.github.tbo47.stillthere.data.ai.AiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.UnknownHostException
import java.time.LocalDate

/**
 * A one-off text for the snackbar. With [undo] it offers to take back the removal of that POI,
 * which puts back the pending edit it had before; with [conflictKey] to choose between the two
 * versions of that POI.
 * @param long it is news about the user's own work, not an acknowledgement: it stays longer
 */
data class UiMessage(
    val text: String,
    val undo: Poi? = null,
    val conflictKey: String? = null,
    val long: Boolean = undo != null || conflictKey != null,
)

/**
 * The user is asked which version of [poi] to keep, see [Poi.conflicts].
 * @param thenEdit they were on their way to the editor, which opens once they have answered
 */
data class Decision(val poi: Poi, val thenEdit: Boolean)

/** Where the map is looking, as of the last time its camera came to rest. */
data class MapCamera(val center: LatLon, val zoom: Double)

/**
 * An order for the map to go to [position], zooming in to [minZoom] if it is further out.
 * [serial] makes two orders for the same place different, so that the second is carried out too.
 */
data class MapFocus(val position: LatLon, val minZoom: Double, val serial: Int)

/**
 * The main screen is being used to choose a position: a pin stands in the middle of the map and
 * the user drags the map under it.
 */
sealed interface Placement {
    /** For a POI that is missing on the map. */
    data object Add : Placement

    /** For the POI open in the editor, which is hidden meanwhile. */
    data class Move(val session: EditorSession) : Placement
}

sealed interface AiScanUiState {
    /**
     * The stored POI the scan is for, or null for the POI open in the editor (one being added):
     * its result then fills in the editor's form instead of being saved.
     */
    val poiKey: String?

    val forEditor: Boolean get() = poiKey == null

    data class Setup(override val poiKey: String?) : AiScanUiState
    data class Camera(override val poiKey: String?) : AiScanUiState
    data class Processing(override val poiKey: String?, val status: String) : AiScanUiState
    data class Review(override val poiKey: String?, val poi: Poi, val extracted: ExtractedPoi) : AiScanUiState
    data class Error(override val poiKey: String?, val message: String) : AiScanUiState
}

data class MainUiState(
    /** Last known device position, null until there is a fix. */
    val gps: LatLon? = null,
    /** True while the map follows the device; false once the user has dragged it away. */
    val tracking: Boolean = true,
    /** The point the list is built around: the device position when tracking, else the map centre. */
    val center: LatLon? = null,
    /** The POIs on the map, nearest first: index + 1 is the number on the marker. */
    val pois: List<NearbyPoi> = emptyList(),
    /** The key of the POI whose quick menu is open: the user tapped its marker, or put it under the cross. */
    val selected: String? = null,
    val areaStatus: AreaStatus? = null,
    /** A long-running operation to show at the foot of the map, e.g. "Downloading...". */
    val busy: String? = null,
    val pendingEdits: Int = 0,
    /** How many of these wait for the user to choose between two versions. */
    val conflicts: Int = 0,
    /** When the pending edit that has waited longest was last changed (epoch ms), null without edits. */
    val oldestEditAt: Long? = null,
    val userName: String? = null,
    /** The list centre is away from the device (or there is no fix): a wider radius is used. */
    val far: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    /** For how long after its last check a POI is shown as checked; the user's choice. */
    val freshFor: FreshFor = FreshFor.DEFAULT,
) {
    /** The pending edits are being sent: not the moment to change one. */
    val uploading: Boolean get() = busy == MainViewModel.UPLOADING
}

class MainViewModel(private val app: AppContainer) : ViewModel() {
    private val repository = app.repository
    private val aiExtractor = app.createAiExtractor()

    val aiPrefs: StateFlow<AiPrefs> = app.aiSettings.state

    private val _state = MutableStateFlow(
        MainUiState(
            userName = app.auth.userName.value,
            freshFor = FreshFor.of(app.prefs.getString(PREF_FRESH_FOR, null)),
        )
    )
    val state: StateFlow<MainUiState> = _state

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    /** One-off texts for the snackbar. */
    val messages: SharedFlow<UiMessage> = _messages

    private fun say(text: String, undo: Poi? = null, conflictKey: String? = null) {
        _messages.tryEmit(UiMessage(text, undo, conflictKey))
    }

    /** Says what a newer version from the server did to a pending edit, after [prefix]. */
    private fun say(note: EditNote, prefix: String = "") = when (note) {
        is EditNote.Conflict ->
            say("${prefix}${note.title} was changed by someone else too. Which version is right?", conflictKey = note.key)
        is EditNote.NotRemoved ->
            sayLong("${prefix}${note.title} was changed by someone else, so it will not be removed. Have another look at it")
        is EditNote.Gone ->
            sayLong("${prefix}${note.title} no longer exists on OpenStreetMap; your change to it was dropped")
    }

    private fun sayLong(text: String) {
        _messages.tryEmit(UiMessage(text, long = true))
    }

    /** A sentence for the snackbar from outside the view model: the background-GPS button. */
    fun showMessage(text: String) = say(text)

    /** The open POI editor, or null when the main screen is showing. */
    var editor: EditorSession? by mutableStateOf(null)
        private set

    /**
     * Where the map was last, for a new map view to start there: before the first fix, and when
     * the screen is rebuilt because the phone was turned.
     */
    val savedCenter: LatLon?
        get() = app.prefs.let { p ->
            if (p.contains(PREF_LAT)) LatLon(p.getFloat(PREF_LAT, 0f).toDouble(), p.getFloat(PREF_LON, 0f).toDouble()) else null
        }
    val savedZoom: Double get() = app.prefs.getFloat(PREF_ZOOM, DEFAULT_ZOOM.toFloat()).toDouble()

    val isLoginConfigured: Boolean get() = app.auth.isConfigured
    val gpsMissing: GpsNeed? get() = app.location.missing

    private var refreshJob: Job? = null

    init {
        savedCenter?.let { saved -> _state.update { it.copy(center = saved) } }
        viewModelScope.launch {
            app.location.location.collect { fix ->
                if (fix != null) onGpsFix(LatLon(fix.latitude, fix.longitude))
            }
        }
        viewModelScope.launch { repository.revision.collect { refresh() } }
        viewModelScope.launch {
            app.auth.userName.collect { name ->
                _state.update { it.copy(userName = name) }
                refresh() // past the login screen: the place may want its data now
            }
        }
    }

    // ---- position --------------------------------------------------------------------------

    fun startLocation() = app.location.start()
    fun stopLocation() = app.location.stop()

    private fun onGpsFix(position: LatLon) {
        val before = _state.value
        _state.update { it.copy(gps = position) }
        if (!before.tracking) {
            refresh() // "far" may have changed
            return
        }
        // Rebuilding the list for every metre walked would make it jump around under the finger.
        val moved = before.center?.let { distance(it, position) } ?: Double.MAX_VALUE
        if (before.gps == null || moved > MIN_MOVE_M) setCenter(position)
    }

    /** The user dragged or zoomed the map: stop following and list what is around its centre. */
    fun onMapMovedByUser(center: LatLon, zoom: Double, shown: BBox) {
        _state.update { it.copy(tracking = false) }
        app.prefs.edit { putFloat(PREF_ZOOM, zoom.toFloat()) }
        setCenter(center)
        openNearestToCenter(center, shown)
    }

    private var crossJob: Job? = null

    /**
     * The user let the map come to rest at [center]: the quick menu opens for the POI nearest to
     * it among those with a marker on the part of the map that is [shown]. With no marker in sight
     * nothing opens: a menu for a POI out of sight would only puzzle. Only after a moment, so that
     * it can be seen to be the answer to that, and does not flash up between two swipes. Whatever
     * the user does in the meantime calls it off.
     */
    private fun openNearestToCenter(center: LatLon, shown: BBox) {
        crossJob?.cancel()
        if (placement != null) return
        crossJob = viewModelScope.launch {
            delay(CROSS_DELAY_MS)
            // Not from the list in the state, which may still be the one for the previous centre.
            val target = repository.nearest(center.lat, center.lon, listRadius(center), MAX_POIS)
                .firstOrNull { shown.contains(it.poi.position.lat, it.poi.position.lon) }
                ?: return@launch
            if (placement == null && editor == null) _state.update { it.copy(selected = target.poi.key) }
        }
    }

    /** Whether [center] is away from the device (or there is no fix): POIs are listed further around it. */
    private fun isFar(center: LatLon): Boolean {
        val gps = _state.value.gps
        return gps == null || distance(center, gps) > FAR_DISTANCE_M
    }

    /** How far around [center] POIs are listed. */
    private fun listRadius(center: LatLon): Double = if (isFar(center)) FAR_RADIUS_M else NEAR_RADIUS_M

    /**
     * The "my location" button: follow the device again. While a position is being chosen the
     * map only goes there once, so that it does not slide away under the pin afterwards.
     */
    fun enableTracking() {
        val gps = _state.value.gps
        if (placement != null) {
            if (gps != null) focusOn(gps, PLACING_ZOOM)
            return
        }
        // The map slides away from the POI whose quick menu is open, as it does under a finger.
        clearSelection()
        _state.update { it.copy(tracking = true) }
        gps?.let { setCenter(it) }
    }

    // ---- choosing a position on the map ----------------------------------------------------

    /** What the pin on the map is for, or null when the map is just the map. */
    var placement: Placement? by mutableStateOf(null)
        private set

    /** Where the map is looking right now; null until it has told. */
    var camera: MapCamera? by mutableStateOf(null)
        private set

    /** False while the map is on its way somewhere: the pin does not point at anything yet. */
    var cameraSettled: Boolean by mutableStateOf(true)
        private set

    private var settleJob: Job? = null

    /** The latest order for the map; see [MapFocus]. */
    var focus: MapFocus? by mutableStateOf(null)
        private set

    /** Where the POI being added goes, once the user has said so: the type chooser is open. */
    var choosingTypeAt: LatLon? by mutableStateOf(null)
        private set

    /** Brand names for the type chooser, loaded for where the POI goes. */
    var chooserNsi: NsiIndex? by mutableStateOf(null)
        private set

    private fun focusOn(position: LatLon, minZoom: Double) {
        val now = camera
        // Already there: the map would not move, and so never report that it came to rest.
        if (now != null && now.zoom >= minZoom && distance(now.center, position) < 0.5) return
        unsettle()
        focus = MapFocus(position, minZoom, (focus?.serial ?: 0) + 1)
    }

    /**
     * The map is moving. It reports when it has come to rest; should that report ever fail to
     * come, the pin is trusted again after [SETTLE_TIMEOUT_MS] instead of never.
     */
    private fun unsettle() {
        cameraSettled = false
        settleJob?.cancel()
        settleJob = viewModelScope.launch {
            delay(SETTLE_TIMEOUT_MS)
            cameraSettled = true
        }
    }

    fun onCameraMoving() = unsettle()

    fun onCameraChanged(center: LatLon, zoom: Double) {
        camera = MapCamera(center, zoom)
    }

    /** The map came to rest after a gesture or an order. */
    fun onCameraIdle(center: LatLon, zoom: Double) {
        camera = MapCamera(center, zoom)
        settleJob?.cancel()
        cameraSettled = true
        // The list centre normally only follows the user's own gestures. While a position is
        // chosen it follows the pin, so that the status line is about where the pin is.
        if (placement != null && _state.value.center?.let { distance(it, center) > 0.5 } != false) setCenter(center)
    }

    /**
     * The "+" button, or a long press on the map at [at]: a pin for a new POI, to be dragged
     * into place.
     */
    fun startAdding(at: LatLon? = null) {
        if (editor != null || placement != null || _state.value.busy != null) return
        val target = at ?: camera?.center ?: _state.value.center
        if (target == null) {
            say("Move the map to where the POI is first")
            return
        }
        clearSelection()
        _state.update { it.copy(tracking = false) }
        placement = Placement.Add
        focusOn(target, PLACING_ZOOM)
        setCenter(target)
    }

    /** The editor's "Move": the editor makes way for the map, with the pin on the POI. */
    fun startMoving() {
        val session = editor ?: return
        if (!session.canMove || placement != null) return
        _state.update { it.copy(tracking = false) }
        placement = Placement.Move(session)
        focusOn(session.position, PLACING_ZOOM)
        setCenter(session.position)
    }

    /** True when the pin can be taken at its word: the map is at rest and zoomed in far enough. */
    val canPlace: Boolean get() = cameraSettled && camera?.let { it.zoom >= MIN_PLACING_ZOOM } == true

    /** "Next" or "Move here": the pin is where the POI is. */
    fun confirmPlacement() {
        val at = camera?.center?.let(Geo::rounded) ?: return
        if (!canPlace) return
        when (val current = placement) {
            Placement.Add -> viewModelScope.launch {
                // Asked again for the very spot: the status line is about the list centre.
                if (repository.areaStatus(at.lat, at.lon) == AreaStatus.MISSING) {
                    setCenter(at)
                    say("Download this area first, to see what is mapped here already")
                    return@launch
                }
                choosingTypeAt = at
                chooserNsi = repository.nsiAt(at.lat, at.lon)
            }
            is Placement.Move -> {
                current.session.moveTo(at)
                placement = null
            }
            null -> Unit
        }
    }

    /** Leaves the pin without doing anything; a POI that was to be moved is back in its editor. */
    fun cancelPlacement() {
        choosingTypeAt = null
        placement = null
    }

    /** Back from the type chooser to the pin. */
    fun closeTypeChooser() {
        choosingTypeAt = null
    }

    /**
     * The type chooser's answer: opens the editor on a new POI with these tags. It is stored
     * when the editor saves, not before.
     */
    fun createPoi(tags: Map<String, String>) {
        val position = choosingTypeAt ?: return
        viewModelScope.launch {
            val country = repository.countryAt(position.lat, position.lon)
            val poi = Poi(OsmElement.newNode(position), TagDiff.between(emptyMap(), TagDiff.clean(tags)))
            val session = EditorSession(poi, country)
            session.nsi = chooserNsi
            editor = session
            choosingTypeAt = null
            placement = null
            session.nsi = repository.nsiAt(position.lat, position.lon)
        }
    }

    private fun setCenter(center: LatLon) {
        _state.update { it.copy(center = center) }
        app.prefs.edit {
            putFloat(PREF_LAT, center.lat.toFloat())
            putFloat(PREF_LON, center.lon.toFloat())
        }
        refresh()
    }

    /** Re-reads the list and the status line for the current centre. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val s = _state.value
            val pending = repository.editCount()
            val conflicts = repository.conflictCount()
            val oldest = repository.oldestEditAt()
            val center = s.center
            if (center == null) {
                _state.update { it.copy(pendingEdits = pending, conflicts = conflicts, oldestEditAt = oldest, today = LocalDate.now()) }
                return@launch
            }
            val far = isFar(center)
            val radius = if (far) FAR_RADIUS_M else NEAR_RADIUS_M
            // The POI whose menu is open stays while it is in reach: walking a few metres must not
            // take the menu away from under the finger because twelve others are nearer now.
            val pois = repository.nearest(center.lat, center.lon, radius, MAX_POIS, keep = s.selected)
            val status = repository.areaStatus(center.lat, center.lon)
            // No data here, or old data: it is fetched without the user having to ask, see AutoDownload.
            val fetch = AutoDownload.wanted(
                needed = status != AreaStatus.FRESH,
                busy = s.busy != null,
                ready = !needsLogin && editor == null,
                tracking = s.tracking,
                hasFix = s.gps != null,
                zoom = camera?.zoom ?: savedZoom,
                center = center,
                heldAt = autoDownloadHeldAt,
            )
            // Claimed in the same step as the status, so that "no data" never flashes up first.
            var claimed = false
            _state.update {
                claimed = fetch && it.busy == null
                it.copy(
                    pois = pois, areaStatus = status, far = far, today = LocalDate.now(),
                    pendingEdits = pending, conflicts = conflicts, oldestEditAt = oldest,
                    selected = it.selected?.takeIf { key -> pois.any { nearby -> nearby.poi.key == key } },
                    busy = if (claimed) DOWNLOADING else it.busy,
                )
            }
            // Data that is merely old goes on being useful: no message each time it cannot be renewed
            // along the way, the status line says so.
            if (claimed) runDownload(center, sayFailure = status == AreaStatus.MISSING)
        }
    }

    // ---- data ------------------------------------------------------------------------------

    /**
     * Where the app must not download by itself for now: a download failed there, or the user
     * removed the data. The next download that succeeds lifts it, whoever started it.
     */
    private var autoDownloadHeldAt: LatLon? = null

    /**
     * The "update" button and the "download" ones: what is stored for the area around the list
     * centre is replaced by what the server has now. The old data goes only once the new data is
     * there, so a failure leaves it as it was. Where there is no data at all the app usually got
     * there first.
     */
    fun download() {
        val center = _state.value.center
        if (center == null) {
            say("Move the map to the area to update first")
            return
        }
        var claimed = false
        _state.update {
            claimed = it.busy == null
            if (claimed) it.copy(busy = DOWNLOADING) else it
        }
        if (claimed) runDownload(center)
    }

    /** Fetches the area around [center]; `busy` has been set by the caller. */
    private fun runDownload(center: LatLon, sayFailure: Boolean = true) {
        viewModelScope.launch {
            try {
                val result = repository.download(center.lat, center.lon)
                autoDownloadHeldAt = null
                val summary = if (result.count == 1) "1 POI downloaded" else "${result.count} POIs downloaded"
                // One message at a time: a conflict is the one that asks for something. Any others
                // are marked in the upload dialog.
                val note = result.notes.firstOrNull { it is EditNote.Conflict } ?: result.notes.firstOrNull()
                if (note == null) say(summary) else say(note, prefix = "$summary. ")
                result.missing.forEach(::compareWithServer)
            } catch (e: IOException) {
                // Not again by itself: without a connection that would be a request every few
                // seconds. The status line keeps offering it.
                autoDownloadHeldAt = center
                if (sayFailure) say("Download failed: ${describe(e)}")
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    /** A tap on a marker: opens the quick menu of that POI, in place of one that is open. */
    fun selectPoi(key: String) {
        crossJob?.cancel()
        _state.update { it.copy(selected = key) }
    }

    /**
     * Closes the quick menu, or calls off the one about to open: anything the user does to the map
     * but a tap on a marker, or the system's back.
     */
    fun clearSelection() {
        crossJob?.cancel()
        _state.update { it.copy(selected = null) }
    }

    /**
     * "Still here" in the quick menu. Sets `check_date` to today; a second tap takes that back.
     * A POI that was already checked recently on the server is left alone.
     */
    fun toggleCheck(poi: Poi) {
        // Whoever added it has seen it: it is checked, and there is nothing to take back.
        if (poi.isNew) return
        val today = LocalDate.now()
        val tags: Map<String, String> = when {
            CheckDate.KEY in poi.changes -> {
                val downloaded = poi.element.tags[CheckDate.KEY]
                if (downloaded == null) poi.tags - CheckDate.KEY else poi.tags + (CheckDate.KEY to downloaded)
            }
            CheckDate.needsCheck(poi.element.tags, today, _state.value.freshFor) -> CheckDate.confirmed(poi.tags, today)
            else -> return
        }
        viewModelScope.launch {
            repository.saveTags(poi, tags)?.let { say(it) }
            compareWithServer(poi.key)
        }
    }

    // ---- pending edits and what others did meanwhile ---------------------------------------

    /** The POIs a comparison with the server is under way for. */
    private val comparing = HashSet<String>()

    /**
     * Called after every change: fetches the POI as the server has it now and puts the change
     * onto that. It runs in the background and mostly ends without a word; only what the user
     * has to know is said. Without a connection nothing happens: the upload compares again.
     */
    private fun compareWithServer(key: String) {
        if (!comparing.add(key)) return
        viewModelScope.launch {
            try {
                val current = repository.fetchCurrent(key)
                // Not under the user's hands: if the POI is open again, when its editor closes.
                snapshotFlow { editor?.poi?.key }.first { it != key }
                repository.reconcile(key, current)?.let { say(it) }
            } catch (_: IOException) {
                // No connection, or the server is busy.
            } finally {
                comparing.remove(key)
            }
        }
    }

    /** The question which of two versions to keep, or null when nothing is asked. */
    var decision: Decision? by mutableStateOf(null)
        private set

    /** Asks the user about the conflicts of the POI, if it (still) has any. */
    fun decide(key: String) {
        viewModelScope.launch {
            repository.poi(key)?.takeIf { it.conflicts.isNotEmpty() }?.let { decision = Decision(it, thenEdit = false) }
        }
    }

    /** The answer to [decision]. */
    fun resolveConflict(keepMine: Boolean) {
        val asked = decision ?: return
        decision = null
        viewModelScope.launch {
            repository.resolve(asked.poi, keepMine)
            if (asked.thenEdit) openEditor(asked.poi.key)
        }
    }

    /** "Not now": the edit goes on waiting. */
    fun postponeDecision() {
        decision = null
    }

    /** For how long a POI stays green after a check. */
    fun setFreshFor(choice: FreshFor) {
        app.prefs.edit { putString(PREF_FRESH_FOR, choice.id) }
        _state.update { it.copy(freshFor = choice) }
    }

    fun revert(key: String) {
        viewModelScope.launch { repository.revert(key) }
    }

    suspend fun pendingEdits(): List<Poi> = repository.editedPois()
    suspend fun suggestedComment(): String = repository.suggestedComment()

    /**
     * Sends the pending edits to OpenStreetMap. The user is uploading by hand, so the scans of
     * the survey that are waiting go along, without regard to the minutes since they were last
     * sent – but not over the mobile network when the user wants them sent "Over Wi-Fi only".
     */
    fun upload(comment: String) {
        if (_state.value.busy != null) return
        app.survey.uploadIfDue(force = true)
        viewModelScope.launch {
            _state.update { it.copy(busy = UPLOADING) }
            try {
                val result = repository.upload(comment)
                val summary = when {
                    result.uploaded == 0 && result.problems.isEmpty() -> "Nothing to upload"
                    result.problems.isEmpty() -> "Uploaded ${result.uploaded} in changeset ${result.changesetId}"
                    else -> "Uploaded ${result.uploaded}, ${result.problems.size} failed: ${result.problems.first()}"
                }
                say(summary, conflictKey = result.undecided.firstOrNull())
            } catch (e: OsmApiException) {
                if (e.isUnauthorized) {
                    app.auth.logout()
                    say("OpenStreetMap did not accept the login. Please log in again.")
                } else {
                    say("Upload failed: ${describe(e)}")
                }
            } catch (e: IOException) {
                say("Upload failed: ${describe(e)}")
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun clearDownloads() {
        viewModelScope.launch {
            // Whoever removes the data does not want it back the next moment.
            autoDownloadHeldAt = _state.value.center
            repository.clearDownloads()
            say("Downloaded data removed")
        }
    }

    // ---- account ---------------------------------------------------------------------------

    /**
     * The user chose to look at a build that cannot log in at all (no client id): the login
     * screen stays away until the app is started again.
     */
    var lookingAround: Boolean by mutableStateOf(false)
        private set

    /** The browser has come back from the login page and the token is being fetched. */
    var loggingIn: Boolean by mutableStateOf(false)
        private set

    /**
     * No OpenStreetMap account is connected. Everything the app does ends in an upload, so until
     * there is one the login screen stands in front of the rest.
     */
    val needsLogin: Boolean get() = _state.value.userName == null && !lookingAround

    /** Past the login screen without an account: only offered where logging in is impossible. */
    fun lookAround() {
        if (isLoginConfigured) return
        lookingAround = true
        refresh()
    }

    /** The page to open in a browser to log in. */
    fun beginLogin(): Uri = app.auth.beginLogin()

    /** The page to open in a browser to get an OpenStreetMap account. */
    val signUpUrl: Uri get() = Uri.parse("${app.server.webBase}/user/new")

    fun isLoginRedirect(uri: Uri?): Boolean = app.auth.isRedirect(uri)

    fun finishLogin(uri: Uri) {
        viewModelScope.launch {
            loggingIn = true
            try {
                val user = withContext(Dispatchers.IO) { app.auth.finishLogin(uri, app.api) }
                say("Logged in as $user")
            } catch (e: IOException) {
                say(describe(e))
            } finally {
                loggingIn = false
            }
        }
    }

    fun logout() = app.auth.logout()

    // ---- editor ----------------------------------------------------------------------------

    /**
     * Not while an upload runs: it may be about to give a POI the user added another id. A
     * download does no harm, as saving compares with the version the editor was opened on.
     *
     * A POI with conflicts comes with a question first, so that the editor never shows one
     * person's version of a tag while another is waiting behind it.
     */
    fun openEditor(key: String) {
        if (_state.value.uploading) return
        viewModelScope.launch {
            val poi = repository.poi(key) ?: return@launch
            if (poi.conflicts.isNotEmpty()) {
                decision = Decision(poi, thenEdit = true)
                return@launch
            }
            // Known before the editor shows, so that its cuisine suggestions do not rearrange.
            val country = repository.countryAt(poi.position.lat, poi.position.lon)
            if (_state.value.uploading) return@launch // started in the meantime
            val session = EditorSession(poi, country)
            editor = session
            session.nsi = repository.nsiAt(poi.position.lat, poi.position.lon)
        }
    }

    fun closeEditor() = leaveEditor()

    /** Closes the editor. A download that waited for that (see AutoDownload) may start now. */
    private fun leaveEditor() {
        editor = null
        refresh()
    }

    /**
     * Stores the editor's tags and position as a pending edit; a POI the user is adding is
     * stored for the first time. Saving a POI always stamps it as checked today: whoever edits
     * it on the spot has evidently seen it.
     */
    fun saveEditor() {
        val session = editor ?: return
        viewModelScope.launch {
            val tags = CheckDate.saved(session.poi.tags, session.tags, LocalDate.now())
            if (session.isUnsaved) {
                repository.add(session.position, tags)
                say("${PoiLabel.title(session.tags)} will be added with your next upload")
            } else {
                repository.saveTags(session.poi, tags, session.position)?.let { say(it) }
            }
            leaveEditor()
            if (!session.isNew) compareWithServer(session.poi.key)
        }
    }

    /**
     * The editor's "Delete permanently": the POI leaves the list at once and is removed from
     * OpenStreetMap by the next upload. Until then it can be brought back, right away from the
     * snackbar or later from the upload list.
     */
    fun deleteEditorPoi() {
        val session = editor ?: return
        viewModelScope.launch {
            if (session.isNew) {
                // Never uploaded: there is nothing to remove from the map, it is just forgotten.
                if (!session.isUnsaved) repository.revert(session.poi.key)
                leaveEditor()
                say("${PoiLabel.title(session.poi.tags)} discarded")
                return@launch
            }
            val note = repository.markDeleted(session.poi, LocalDate.now())
            leaveEditor()
            if (note != null) {
                say(note)
                return@launch
            }
            say("${PoiLabel.title(session.poi.tags)} will be removed with your next upload", undo = session.poi)
            compareWithServer(session.poi.key)
        }
    }

    // ---- QR codes --------------------------------------------------------------------------

    private var linkCheck: Job? = null

    /**
     * The scanner read a code. A link is followed first, because what is printed is often only
     * a forwarder; then the editor asks how to store it.
     */
    fun qrScanned(text: String) {
        val session = editor ?: return
        linkCheck?.cancel()
        when (val content = Links.read(text)) {
            QrContent.Wifi -> session.scan = ScanState.NoLink(null)
            is QrContent.Other -> session.scan = ScanState.NoLink(content.text)
            is QrContent.Link -> {
                val checking = ScanState.Checking(content.url)
                session.scan = checking
                linkCheck = viewModelScope.launch {
                    val chain = withContext(Dispatchers.IO) { app.links.follow(content.url) }
                    // Unless the user skipped the check or closed it in the meantime.
                    if (session.scan === checking) session.scan = ScanState.Found(Links.propose(chain, session.tags))
                }
            }
        }
    }

    /** Does not wait for the check: the link is offered as it is in the code. */
    fun skipLinkCheck() {
        val session = editor ?: return
        val checking = session.scan as? ScanState.Checking ?: return
        linkCheck?.cancel()
        session.scan = ScanState.Found(Links.propose(listOf(checking.url), session.tags))
    }

    // ---- AI sign & menu scanner ------------------------------------------------------------

    var aiScan: AiScanUiState? by mutableStateOf(null)
        private set

    private var aiJob: Job? = null

    fun saveAiSettings(method: AiMethod, claudeApiKey: String) {
        app.aiSettings.update { it.copy(method = method, claudeApiKey = claudeApiKey.trim()) }
        val active = aiScan
        if ((active is AiScanUiState.Setup || active is AiScanUiState.Error) && app.aiSettings.value.isConfigured) {
            aiScan = AiScanUiState.Camera(active.poiKey)
        }
    }

    fun setShowAiButton(show: Boolean) {
        app.aiSettings.update { it.copy(showButton = show) }
    }

    fun startAiScan(poiKey: String) {
        if (_state.value.uploading) return
        viewModelScope.launch {
            val poi = repository.poi(poiKey) ?: return@launch
            if (poi.conflicts.isNotEmpty()) {
                decision = Decision(poi, thenEdit = false)
                return@launch
            }
            aiScan = if (app.aiSettings.value.isConfigured) {
                AiScanUiState.Camera(poiKey)
            } else {
                AiScanUiState.Setup(poiKey)
            }
        }
    }

    /** The AI button of the editor: fills the open form from a sign, storing nothing. */
    fun startAiScanInEditor() {
        if (editor == null || _state.value.uploading) return
        aiScan = if (app.aiSettings.value.isConfigured) AiScanUiState.Camera(null) else AiScanUiState.Setup(null)
    }

    fun openAiSettingsDuringScan() {
        val active = aiScan ?: return
        aiJob?.cancel()
        aiScan = AiScanUiState.Setup(active.poiKey)
    }

    fun onAiPhotoCaptured(bitmap: Bitmap) {
        val active = aiScan ?: run {
            bitmap.recycle()
            return
        }
        val poiKey = active.poiKey
        aiJob?.cancel()
        aiScan = AiScanUiState.Processing(poiKey, "Preparing extraction…")
        aiJob = viewModelScope.launch {
            try {
                val extracted = aiExtractor.extract(app.aiSettings.value, bitmap) { status ->
                    if (aiScan?.poiKey == poiKey) {
                        aiScan = AiScanUiState.Processing(poiKey, status)
                    }
                }
                val poi = if (poiKey == null) editor?.poi else repository.poi(poiKey)
                if (poi == null) {
                    aiScan = null
                    return@launch
                }
                aiScan = AiScanUiState.Review(poiKey, poi, extracted)
            } catch (e: IOException) {
                aiScan = AiScanUiState.Error(poiKey, describe(e))
            } catch (e: Exception) {
                aiScan = AiScanUiState.Error(poiKey, e.message ?: e.javaClass.simpleName)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    fun retakeAiPhoto() {
        val active = aiScan ?: return
        aiJob?.cancel()
        aiScan = AiScanUiState.Camera(active.poiKey)
    }

    fun cancelAiScan() {
        aiJob?.cancel()
        aiScan = null
    }

    fun applyAiResultAndSave(
        name: String?,
        website: String?,
        phone: String?,
        openingHours: String?,
    ) {
        val review = aiScan as? AiScanUiState.Review ?: return
        val poiKey = review.poiKey ?: return fillEditorFromAi(name, website, phone, openingHours)
        viewModelScope.launch {
            val poi = repository.poi(poiKey) ?: review.poi
            val updated = PoiTagApplier.apply(poi.tags, name, website, phone, openingHours)
            val stamped = CheckDate.saved(poi.tags, updated, LocalDate.now())
            if (stamped == poi.tags) {
                aiScan = null
                return@launch
            }
            repository.saveTags(poi, stamped, poi.position)?.let { say(it) }
            aiScan = null
            refresh()
            say("${PoiLabel.title(stamped)} updated")
            if (!poi.isNew) compareWithServer(poi.key)
        }
    }

    fun applyAiResultInEditor(
        name: String?,
        website: String?,
        phone: String?,
        openingHours: String?,
    ) {
        val review = aiScan as? AiScanUiState.Review ?: return
        val poiKey = review.poiKey ?: return fillEditorFromAi(name, website, phone, openingHours)
        viewModelScope.launch {
            val poi = repository.poi(poiKey) ?: review.poi
            val updated = PoiTagApplier.apply(poi.tags, name, website, phone, openingHours)
            val country = repository.countryAt(poi.position.lat, poi.position.lon)
            if (_state.value.uploading) return@launch
            aiScan = null
            val session = EditorSession(poi, country, initialTags = updated)
            editor = session
            session.nsi = repository.nsiAt(poi.position.lat, poi.position.lon)
        }
    }

    /** Puts what was read into the open editor's form; nothing is stored before its own button. */
    private fun fillEditorFromAi(name: String?, website: String?, phone: String?, openingHours: String?) {
        editor?.applyExtracted(name, website, phone, openingHours)
        aiScan = null
    }

    override fun onCleared() {
        super.onCleared()
        aiExtractor.close()
    }

    /** The "Undo" of the message that announced a removal. */
    fun undoRemoval(message: UiMessage) {
        val before = message.undo ?: return
        viewModelScope.launch { repository.restoreEdit(before) }
    }

    private fun distance(a: LatLon, b: LatLon) = Geo.distanceMeters(a.lat, a.lon, b.lat, b.lon)

    private fun describe(e: IOException): String = when (e) {
        is UnknownHostException -> "no internet connection"
        is OsmApiException -> e.message ?: "HTTP ${e.code}"
        else -> e.message ?: e.javaClass.simpleName
    }

    companion object {
        /** How many POIs get a numbered marker. */
        const val MAX_POIS = 12

        /** Listing radius around the device, and the wider one used when browsing elsewhere. */
        const val NEAR_RADIUS_M = 100.0
        const val FAR_RADIUS_M = 250.0

        /** Beyond this distance between list centre and device, the wider radius applies. */
        const val FAR_DISTANCE_M = 150.0

        /** While following the device, the list is rebuilt only after moving this far. */
        const val MIN_MOVE_M = 5.0

        const val DEFAULT_ZOOM = 17.0

        /** How long a POI lies still under the cross before its quick menu opens. */
        const val CROSS_DELAY_MS = 250L

        private const val DOWNLOADING = "Downloading…"
        const val UPLOADING = "Uploading…"

        /** Choosing a position starts at least this close; at 18 a finger's width is two metres. */
        const val PLACING_ZOOM = 18.0

        /** Further out than this, the pin cannot be taken at its word. */
        const val MIN_PLACING_ZOOM = 17.0

        /** A move beyond this distance gets a second look: is it still the same place? */
        const val FAR_MOVE_M = 100.0

        /** How long a moving map is waited for before the pin is trusted anyway. */
        const val SETTLE_TIMEOUT_MS = 1500L

        private const val PREF_LAT = "last_lat"
        private const val PREF_LON = "last_lon"
        private const val PREF_ZOOM = "last_zoom"
        private const val PREF_FRESH_FOR = "fresh_for"

        fun factory(app: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { MainViewModel(app) }
        }
    }
}
