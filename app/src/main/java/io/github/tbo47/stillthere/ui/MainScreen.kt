package io.github.tbo47.stillthere.ui

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.core.osm.UploadReminder
import io.github.tbo47.stillthere.data.AreaStatus
import io.github.tbo47.stillthere.data.NearbyPoi
import io.github.tbo47.stillthere.ui.theme.AttentionYellow
import io.github.tbo47.stillthere.ui.theme.NoticeBackground
import io.github.tbo47.stillthere.ui.theme.NoticeText
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.roundToInt

private val CheckedGreen = Color(0xFF2E7D32)

/** The name in the quick menu of a POI: the line one reads while walking. */
private val NameSize = 20.sp
private val NameLineHeight = 25.sp

/** The other lines of the quick menu: type, opening hours. Large enough to read while walking. */
private val MenuLineStyle @Composable get() = MaterialTheme.typography.bodyLarge
private val UntouchedBorder = 3.dp

/** The type beside the name takes at most this, so a long one does not squeeze the name. */
private val MenuTypeMaxWidth = 150.dp
private val MenuButtonPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)

/** The buttons of the quick menu are tapped while walking: higher than the 40 dp of a plain button. */
private val MenuButtonHeight = 48.dp

/**
 * From this width on (a phone held sideways) the buttons of the quick menu stand beside its text,
 * not below: height is what is short then, and "+" above the menu would meet the buttons at the top.
 */
private val WideMenu = 600.dp
private val WideMenuButtons = 280.dp

/** How far the quick menu must be swiped up to open the editor; the card follows the finger that far. */
private val SwipeUpDistance = 40.dp

/**
 * The panel of the placing mode: what its text takes at most (a title, two lines of instruction,
 * three of remarks), what its button, gaps and margins take, and its largest share of the screen.
 */
private val PlacingTextHeight = 124.sp
private val PlacingFrameHeight = 108.dp
private const val MAX_PLACING_SHARE = 0.45f

/** How far from the centre of the map its lines begin: just outside a marker (26 dp across) that sits there. */
private val CentreClear = 14.dp

/** The pin of the placing mode; its tip, the middle of its bottom edge, marks the position. */
private val PinSize = 48.dp

/**
 * The survey screen: the map from edge to edge with a numbered marker per nearby POI. What there
 * is to say or to choose lies over its lower edge, and only then: the quick menu of a tapped
 * marker, a status line, a message.
 *
 * @param snackbar the app's messages, shown above everything else at the lower edge
 */
@Composable
fun MainScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenUpload: () -> Unit,
    onOpenMenu: () -> Unit,
    snackbar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var satellite by rememberSaveable { mutableStateOf(false) }
    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()
    val placement = viewModel.placement
    val callbacks = remember(viewModel) {
        MapCallbacks(
            onUserGesture = viewModel::clearSelection,
            onUserMoved = viewModel::onMapMovedByUser,
            onCameraMoving = viewModel::onCameraMoving,
            onCameraChanged = viewModel::onCameraChanged,
            onCameraIdle = viewModel::onCameraIdle,
            onPoiTap = viewModel::selectPoi,
            onEmptyTap = viewModel::clearSelection,
            onLongPress = { viewModel.startAdding(it) },
        )
    }

    val selected = if (placement == null) state.pois.indexOfFirst { it.poi.key == state.selected } else -1
    BackHandler(enabled = selected >= 0 && viewModel.editor == null, onBack = viewModel::clearSelection)

    BoxWithConstraints(modifier.fillMaxSize()) {
        // Always the same height, whatever the panel says at the moment: the map above it, and
        // the pin in its middle, must not move while the user is aiming.
        val placingHeight: Dp = with(LocalDensity.current) { PlacingTextHeight.toDp() } + PlacingFrameHeight

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                MapPane(
                    modifier = Modifier.fillMaxSize(),
                    initialCenter = viewModel.savedCenter,
                    initialZoom = viewModel.savedZoom,
                    follow = if (state.tracking) state.gps else null,
                    focus = viewModel.focus,
                    gps = state.gps,
                    pois = state.pois,
                    today = state.today,
                    freshFor = state.freshFor,
                    satellite = satellite,
                    placing = placement != null,
                    callbacks = callbacks,
                )
                // Under everything else that lies on the map, and not together with the pin,
                // which marks the same point.
                if (placement == null && state.center != null) {
                    CentreLines(Modifier.fillMaxSize())
                }
                if (placement != null) {
                    PlacingPin(Modifier.align(Alignment.Center))
                }
                MapButtons(
                    tracking = state.tracking && state.gps != null,
                    pendingEdits = state.pendingEdits,
                    placing = placement != null,
                    onMyLocation = viewModel::enableTracking,
                    onToggleSatellite = { satellite = !satellite },
                    onUpload = onOpenUpload,
                    onUpdate = viewModel::download,
                    onMenu = onOpenMenu,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
                // Alone in its corner: it is a switch for something that runs, not a tool for the map.
                SurveyButton(
                    onMessage = viewModel::showMessage,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    snackbar()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Attribution(if (satellite) ATTRIBUTION_IMAGERY else ATTRIBUTION_OSM)
                        Spacer(Modifier.weight(1f))
                        if (placement == null) {
                            SmallFloatingActionButton(
                                onClick = { viewModel.startAdding() },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(8.dp),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add a POI")
                            }
                        }
                    }
                    if (selected >= 0) {
                        val nearby = state.pois[selected]
                        PoiMenu(
                            number = selected + 1,
                            nearby = nearby,
                            today = state.today,
                            freshFor = state.freshFor,
                            enabled = !state.uploading,
                            onCheck = { viewModel.toggleCheck(nearby.poi) },
                            onMore = { viewModel.openEditor(nearby.poi.key) },
                            // Null hides the AI button: it is shown only when turned on in the menu.
                            onAi = if (aiPrefs.showButton) ({ viewModel.startAiScan(nearby.poi.key) }) else null,
                            onDecide = { viewModel.decide(nearby.poi.key) },
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                        )
                    }
                    StatusLine(
                        state, placing = placement != null,
                        onDownload = viewModel::download, onUpload = onOpenUpload,
                    )
                }
            }

            if (placement != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(minOf(placingHeight, this@BoxWithConstraints.maxHeight * MAX_PLACING_SHARE)),
                ) {
                    if (state.busy != null) Busy(state.busy) else PlacingPanel(placement, state, viewModel)
                }
            }
        }
    }
}

/**
 * Two dotted lines across the map that point at its centre: the point whose nearest POIs get a
 * marker, number 1 being the closest. They are drawn over the map view and stand still while the map is dragged under them.
 * They stop short of the centre, so that a marker or the device's dot there stays readable, and
 * are dark on a white rim, so that they show on the street map and on imagery alike.
 */
@Composable
private fun CentreLines(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val dash = 4.dp.toPx()
        val gap = 4.dp.toPx()
        val width = 1.25.dp.toPx()
        val rim = 0.75.dp.toPx()
        val clear = CentreClear.toPx()
        val dark = PathEffect.dashPathEffect(floatArrayOf(dash, gap))
        val light = PathEffect.dashPathEffect(floatArrayOf(dash + 2 * rim, gap - 2 * rim))
        // Four arms, each drawn outwards from the centre, so that all begin with a whole dash.
        for ((dx, dy) in listOf(-1f to 0f, 1f to 0f, 0f to -1f, 0f to 1f)) {
            val reach = if (dx != 0f) size.width / 2 else size.height / 2
            fun at(distance: Float) = Offset(size.width / 2 + dx * distance, size.height / 2 + dy * distance)
            drawLine(Color.White.copy(alpha = 0.7f), at(clear - rim), at(reach), width + 2 * rim, pathEffect = light)
            drawLine(Color(0xFF212121).copy(alpha = 0.85f), at(clear), at(reach), width, pathEffect = dark)
        }
    }
}

/**
 * The pin that stands still in the middle of the map while the map is dragged under it. The
 * position meant is its tip, marked with a dot so that it stays readable over busy imagery.
 */
@Composable
private fun PlacingPin(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(7.dp)
                .background(Color(0xFF212121), CircleShape)
                .border(1.5.dp, Color.White, CircleShape)
        )
        Image(
            painterResource(R.drawable.ic_place_pin),
            contentDescription = null,
            // Centred, the tip would be half a pin below the middle of the map.
            modifier = Modifier.size(PinSize).offset(y = -PinSize / 2),
        )
    }
}

/**
 * Below the map while a position is chosen: what to do, what stands in the way, and the two ways
 * out.
 */
@Composable
private fun PlacingPanel(placement: Placement, state: MainUiState, viewModel: MainViewModel) {
    val camera = viewModel.camera
    val zoomedOut = camera != null && camera.zoom < MainViewModel.MIN_PLACING_ZOOM
    // Without the data of the area the user cannot see what is mapped there already.
    val notDownloaded = placement is Placement.Add && state.areaStatus == AreaStatus.MISSING
    val moving = (placement as? Placement.Move)?.session
    val movedMeters = moving?.serverPosition?.let { from ->
        camera?.center?.let { to -> Geo.distanceMeters(from, to) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (moving != null) "Move ${PoiLabel.title(moving.tags)}" else "Add a POI",
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (moving != null) "Drag the map until the pin points at where it really is."
            else "Drag the map until the pin points at the place. POIs that are mapped already keep their numbers on the map.",
            style = MaterialTheme.typography.bodyMedium,
        )
        when {
            zoomedOut -> Text(
                "Zoom in to place it precisely.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            notDownloaded -> Text(
                "Download this area first, to see what is mapped here already.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            movedMeters != null -> {
                Text(
                    "${formatDistance(movedMeters)} from where it is on the map now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (movedMeters > MainViewModel.FAR_MOVE_M) {
                    Text(
                        "That is far. If the business moved to other premises, mark it as closed here and add it there.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            OutlinedButton(onClick = viewModel::cancelPlacement) { Text("Cancel") }
            if (notDownloaded && !zoomedOut) {
                Button(onClick = viewModel::download) { Text("Download this area") }
            } else {
                Button(onClick = viewModel::confirmPlacement, enabled = viewModel.canPlace) {
                    Text(if (moving != null) "Move here" else "Next")
                }
            }
        }
    }
}

@Composable
private fun Attribution(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        color = Color(0xFF202020),
        modifier = modifier
            .padding(4.dp)
            .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun MapButtons(
    tracking: Boolean,
    pendingEdits: Int,
    placing: Boolean,
    onMyLocation: () -> Unit,
    onToggleSatellite: () -> Unit,
    onUpload: () -> Unit,
    onUpdate: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
        // While a position is chosen only the buttons that help with that are left.
        if (!placing) {
            SmallFloatingActionButton(onClick = onMenu) {
                Icon(Icons.Filled.Menu, contentDescription = "Menu")
            }
            // One button for both directions: with nothing to send, it fetches the area afresh.
            if (pendingEdits > 0) {
                SmallFloatingActionButton(onClick = onUpload) {
                    BadgedBox(badge = { Badge { Text(pendingEdits.toString()) } }) {
                        Icon(painterResource(R.drawable.ic_cloud_upload), contentDescription = "Upload changes")
                    }
                }
            } else {
                SmallFloatingActionButton(onClick = onUpdate) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Update the POIs of this area")
                }
            }
        }
        SmallFloatingActionButton(onClick = onToggleSatellite) {
            Icon(painterResource(R.drawable.ic_layers), contentDescription = "Switch between map and aerial imagery")
        }
        SmallFloatingActionButton(onClick = onMyLocation) {
            Icon(
                painterResource(if (tracking) R.drawable.ic_my_location else R.drawable.ic_location_searching),
                contentDescription = if (placing) "Go to my location" else "Follow my location",
                tint = if (tracking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One line at the lower edge of the map, only when there is something to say: what is running,
 * that the area is not downloaded (or old; tapping fetches it), that changes have been waiting
 * for their upload (tapping opens the upload dialog), or why there are no markers.
 * While a position is chosen the panel below the map says the rest.
 */
@Composable
private fun StatusLine(state: MainUiState, placing: Boolean, onDownload: () -> Unit, onUpload: () -> Unit) {
    val now by rememberNow()
    val neutral = MaterialTheme.colorScheme.surfaceContainer
    val onNeutral = MaterialTheme.colorScheme.onSurface
    when {
        state.busy != null -> if (!placing) StatusText(state.busy, neutral, onNeutral, running = true)
        state.center == null -> if (!placing) StatusText(
            "Waiting for your location… Or drag the map to the place you want to survey.", neutral, onNeutral,
        )
        state.areaStatus == AreaStatus.MISSING -> StatusText(
            "No data for this area. Tap to download.",
            MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer,
            onClick = onDownload,
        )
        // Before the line about old data, which would otherwise hide it for as long as it shows.
        // Without an account there is no uploading: a build that cannot log in, see LoginScreen.
        !placing && state.userName != null && UploadReminder.due(state.pendingEdits, state.oldestEditAt, now) -> StatusText(
            uploadReminderText(state.pendingEdits),
            NoticeBackground, NoticeText,
            onClick = onUpload,
        )
        state.areaStatus == AreaStatus.STALE -> StatusText(
            "This area was downloaded more than 3 days ago. Tap to refresh.",
            NoticeBackground, NoticeText,
            onClick = onDownload,
        )
        state.areaStatus == AreaStatus.FRESH && state.pois.isEmpty() && !placing -> {
            val radius = (if (state.far) MainViewModel.FAR_RADIUS_M else MainViewModel.NEAR_RADIUS_M).roundToInt()
            StatusText("No POIs within $radius m.", neutral, onNeutral)
        }
    }
}

private fun uploadReminderText(pending: Int): String =
    if (pending == 1) "1 change is waiting on this phone. Tap to upload it to OpenStreetMap."
    else "$pending changes are waiting on this phone. Tap to upload them to OpenStreetMap."

/**
 * The time in milliseconds since 1970, read again every minute and whenever the app comes back
 * on screen: changes grow old while nothing else happens that would redraw the screen.
 */
@Composable
private fun rememberNow(): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000)
            }
        }
    }
}

@Composable
private fun StatusText(
    text: String,
    background: Color,
    foreground: Color,
    running: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        color = background,
        contentColor = foreground,
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Busy(text: String) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * The quick menu of the POI whose marker the user tapped, or the one nearest to the centre of the map: which one it is,
 * and "Still here". A tap anywhere else on the card, or swiping it up, opens the editor ([onMore]), the
 * way to everything else about it; the handle at its top hints at the swipe.
 *
 * @param enabled false while an upload runs, which must not meet with a new change. A download may:
 *                what it brings is put under the change, see [io.github.tbo47.stillthere.core.osm.EditMerge]
 */
@Composable
private fun PoiMenu(
    number: Int,
    nearby: NearbyPoi,
    today: LocalDate,
    freshFor: FreshFor,
    enabled: Boolean,
    onCheck: () -> Unit,
    onMore: () -> Unit,
    onAi: (() -> Unit)?,
    onDecide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val poi = nearby.poi
    val tags = poi.tags
    val disused = PoiKind.isDisused(tags)
    // Checking is offered where it adds something: the server copy is old, or to undo a check.
    // A POI the user added was checked by adding it.
    val canToggle = !poi.isNew && (CheckDate.KEY in poi.changes || CheckDate.needsCheck(poi.element.tags, today, freshFor))
    // Nobody has edited it for years: a yellow border, as on its marker. The editor says why.
    val untouched = CheckDate.untouchedYears(poi, today, freshFor)
    // The swipe detector lives as long as the card; these keep it on the current POI and state.
    val openEditor by rememberUpdatedState(onMore)
    val canOpen by rememberUpdatedState(enabled)
    // How far the card follows the finger up, in pixels (≤ 0); back to 0 when the finger lifts.
    var lift by remember { mutableFloatStateOf(0f) }
    // Shared with the name, which takes its own taps for the long press: the card ripples either way.
    val press = remember { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        border = untouched?.let { BorderStroke(UntouchedBorder, AttentionYellow) },
        modifier = modifier.fillMaxWidth().graphicsLayer { translationY = lift }.semantics {
            // A colour says nothing to a screen reader.
            if (untouched != null) stateDescription = untouchedText(untouched)
        },
    ) {
        // Inside the Surface, so that the ripple of a tap follows its rounded corners. The buttons
        // take their own taps; a vertical drag that starts on one still swipes the card.
        Column(
            Modifier
                .clickable(
                    interactionSource = press,
                    indication = ripple(),
                    enabled = enabled,
                    onClickLabel = "Edit details",
                    onClick = onMore,
                )
                .pointerInput(Unit) {
                    val threshold = SwipeUpDistance.toPx()
                    var dragged = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragged = 0f },
                        onDragEnd = {
                            lift = 0f
                            if (canOpen && dragged <= -threshold) openEditor()
                        },
                        onDragCancel = { lift = 0f },
                    ) { change, dy ->
                        change.consume()
                        if (canOpen) {
                            dragged += dy
                            lift = dragged.coerceIn(-threshold, 0f)
                        }
                    }
                },
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 6.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape),
            )
            BoxWithConstraints(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)) {
                val wide = maxWidth >= WideMenu
                val text: @Composable (Modifier) -> Unit = { PoiMenuText(number, nearby, disused, enabled, press, onMore, onDecide, it) }
                val buttons: @Composable (Modifier) -> Unit = {
                    PoiMenuButtons(
                        disused = disused,
                        needsCheck = CheckDate.needsCheck(tags, today, freshFor),
                        canToggle = canToggle,
                        enabled = enabled,
                        onCheck = onCheck,
                        onAi = onAi,
                        modifier = it,
                    )
                }
                if (wide) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        text(Modifier.weight(1f).padding(end = 12.dp))
                        buttons(Modifier.width(WideMenuButtons))
                    }
                } else {
                    Column {
                        text(Modifier.fillMaxWidth())
                        buttons(Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

/**
 * What the quick menu says about its POI: the name with the type at the right end of its line,
 * then the opening hours. A long press on the name copies it; a tap opens the editor, as anywhere
 * on the card ([press] is the card's, so that the card ripples).
 */
@Composable
private fun PoiMenuText(
    number: Int,
    nearby: NearbyPoi,
    disused: Boolean,
    enabled: Boolean,
    press: MutableInteractionSource,
    onMore: () -> Unit,
    onDecide: () -> Unit,
    modifier: Modifier,
) {
    val poi = nearby.poi
    val tags = poi.tags
    val name = PoiLabel.name(tags)
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val hours = tags[OpeningHours.KEY]
    val lineColor = if (poi.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        Row {
            Text(
                text = "$number. ${name ?: PoiLabel.type(tags)}",
                style = MaterialTheme.typography.titleMedium,
                fontSize = NameSize,
                lineHeight = NameLineHeight,
                fontWeight = FontWeight.SemiBold,
                textDecoration = if (disused) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
                    .combinedClickable(
                        interactionSource = press,
                        indication = null,
                        onClick = { if (enabled) onMore() },
                        onClickLabel = "Edit details",
                        // Only a real name: without one the line shows the type. Android (13 and
                        // later, so always here) confirms the copy itself.
                        onLongClick = name?.let { { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Name", it))) } } },
                        onLongClickLabel = "Copy name",
                    ),
            )
            // A POI without a name already shows its type as the name.
            if (name != null) {
                Text(
                    text = PoiLabel.type(tags),
                    style = MenuLineStyle,
                    color = lineColor,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp).widthIn(max = MenuTypeMaxWidth).alignByBaseline(),
                )
            }
            // A pencil rather than a word: it must never push the type out of the line.
            if (poi.isModified) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Edited, not uploaded yet",
                    tint = lineColor,
                    modifier = Modifier.align(Alignment.Top).padding(start = 4.dp, top = 4.dp).size(16.dp),
                )
            }
        }
        Text(
            text = if (disused) "closed" else hours?.replace(":00", "") ?: "no opening hours",
            style = MenuLineStyle,
            color = if (hours == null && !disused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (poi.conflicts.isNotEmpty()) {
            Text(
                "Someone else changed this too. Tap to choose.",
                style = MenuLineStyle,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.clickable(onClick = onDecide).padding(vertical = 4.dp),
            )
        }
    }
}

/** The buttons of the quick menu: check/checked, and AI scan when [onAi] is given. The card itself opens the editor. */
@Composable
private fun PoiMenuButtons(
    disused: Boolean,
    needsCheck: Boolean,
    canToggle: Boolean,
    enabled: Boolean,
    onCheck: () -> Unit,
    onAi: (() -> Unit)?,
    modifier: Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val buttonSize = Modifier.weight(1f).heightIn(min = MenuButtonHeight)
        if (needsCheck) {
            Button(onCheck, buttonSize, enabled = enabled && canToggle, contentPadding = MenuButtonPadding) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                // What is confirmed is the state on the map, and that may be "closed".
                Text(
                    text = if (disused) "Still closed" else "Still here",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        } else {
            FilledTonalButton(onCheck, buttonSize, enabled = enabled && canToggle, contentPadding = MenuButtonPadding) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = CheckedGreen, modifier = Modifier.size(18.dp))
                Text(
                    text = "Checked",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        if (onAi != null) OutlinedButton(
            onClick = onAi,
            modifier = Modifier.heightIn(min = MenuButtonHeight),
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_ai_sparkle),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text("AI", Modifier.padding(start = 4.dp), maxLines = 1)
        }
    }
}
