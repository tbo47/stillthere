// The sheet at the foot of the map is one of Material's, whose API is still marked experimental.
@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.tbo47.stillthere.ui

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.core.osm.UploadReminder
import io.github.tbo47.stillthere.core.sheet.PoiSheet
import io.github.tbo47.stillthere.core.sheet.SheetAction
import io.github.tbo47.stillthere.core.sheet.SheetStop
import io.github.tbo47.stillthere.data.AreaStatus
import io.github.tbo47.stillthere.ui.theme.NoticeBackground
import io.github.tbo47.stillthere.ui.theme.NoticeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

private val CheckedGreen = Color(0xFF2E7D32)

/** The name in the preview of a POI: the line one reads while walking. */
private val NameSize = 20.sp
private val NameLineHeight = 25.sp

/** The other lines of the preview: type, opening hours. Large enough to read while walking. */
private val MenuLineStyle @Composable get() = MaterialTheme.typography.bodyLarge

/** The type beside the name takes at most this, so a long one does not squeeze the name. */
private val MenuTypeMaxWidth = 150.dp
private val MenuButtonPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)

/** The buttons of the preview are tapped while walking: higher than the 40 dp of a plain button. */
private val MenuButtonHeight = 48.dp

/**
 * From this width on (a phone held sideways) the buttons of the preview stand beside its text,
 * not below: height is what is short then.
 */
private val WideMenu = 600.dp
private val WideMenuButtons = 340.dp

/** The strip at the top of the sheet with the handle in it, and the handle itself. */
private val SheetHandleHeight = 24.dp
private val SheetHandleTouchWidth = 96.dp
private val SheetHandleWidth = 32.dp
private val SheetHandleThickness = 4.dp

/** Pulled up this far by a finger, the preview makes way for the editor under that finger. */
private val SheetOpenLift = 24.dp

/** How long the preview and the editor take to change places in the sheet. */
private const val SHEET_FADE_MS = 150

/**
 * The panel of the placing mode: what its text takes at most (a title, two lines of instruction,
 * three of remarks), what its button, gaps and margins take, and its largest share of the screen.
 */
private val PlacingTextHeight = 124.sp
private val PlacingFrameHeight = 108.dp
private const val MAX_PLACING_SHARE = 0.45f

/** The pin of the placing mode; its tip, the middle of its bottom edge, marks the position. */
private val PinSize = 48.dp

/**
 * The survey screen: the map from edge to edge with a marker and a name per POI, and over its
 * lower edge a sheet for the POI the user tapped. The sheet has three stops ([SheetStop]): out of
 * sight, a preview of a few lines, and all the way up, where it is the editor. It is dragged
 * from one to the other by the handle at its top, or by anything on it that is not a control.
 *
 * What else there is to say lies over the lower edge of the map too, above the sheet, and only
 * when there is something: a status line, a message.
 *
 * @param snackbar the app's messages, shown above everything else at the lower edge
 */
@Composable
fun MainScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    webBase: String,
    onOpenUpload: () -> Unit,
    onOpenMenu: () -> Unit,
    snackbar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var satellite by rememberSaveable { mutableStateOf(false) }
    val aiPrefs by viewModel.aiPrefs.collectAsStateWithLifecycle()
    val placement = viewModel.placement
    val session = viewModel.editor
    val poi = state.selected
    val callbacks = remember(viewModel) {
        MapCallbacks(
            onUserMoved = viewModel::onMapMovedByUser,
            onCameraMoving = viewModel::onCameraMoving,
            onCameraChanged = viewModel::onCameraChanged,
            onCameraIdle = viewModel::onCameraIdle,
            onPoiTap = viewModel::selectPoi,
            onEmptyTap = viewModel::clearSelection,
            onLongPress = { viewModel.startAdding(it) },
        )
    }

    // Back from the preview. From the editor, back is the editor's own business.
    BackHandler(enabled = poi != null && session == null && placement == null, onBack = viewModel::clearSelection)

    // What the sheet shows. Each stays on it while the sheet slides away from it, so they
    // outlive the selection and the editor they are of.
    var previewed by remember { mutableStateOf<Poi?>(null) }
    if (poi != null) previewed = poi
    var edited by remember { mutableStateOf<EditorSession?>(null) }
    if (session != null) edited = session

    val density = LocalDensity.current
    // In pixels; 0 until a preview has been laid out. The sheet shows exactly this much of
    // itself at its middle stop.
    var previewHeight by remember { mutableIntStateOf(0) }
    // A finger is on the sheet.
    var held by remember { mutableStateOf(false) }
    val selected by rememberUpdatedState(poi != null)

    // Asked by the sheet whether it may come to rest somewhere – also when nothing moves, to
    // find out what to offer a screen reader. So it only answers; what the app does about the
    // sheet having moved is decided below.
    val mayRest = remember(viewModel) {
        { value: SheetValue ->
            PoiSheet.arriving(
                stop = value.stop(),
                placing = viewModel.placement != null,
                editing = viewModel.editor != null,
                dirty = viewModel.editor?.isDirty == true,
                selected = viewModel.state.value.selected != null,
            ).allowed
        }
    }
    val sheet = rememberStandardBottomSheetState(
        initialValue = SheetValue.Hidden,
        confirmValueChange = mayRest,
        skipHiddenState = false,
    )

    // Cut off at its edges: the sheet waits below the lower one, where the system's bar is.
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        // Always the same height, whatever the panel says at the moment: the map above it, and
        // the pin in its middle, must not move while the user is aiming.
        val placingHeight: Dp = with(density) { PlacingTextHeight.toDp() } + PlacingFrameHeight

        val peek = SheetHandleHeight + with(density) { previewHeight.toDp() }
        val geometry by rememberUpdatedState(SheetGeometry(constraints.maxHeight, with(density) { peek.roundToPx() }))
        val openLift = with(density) { SheetOpenLift.toPx() }

        LaunchedEffect(sheet, viewModel) {
            // The sheet shows what the app is at, and the app follows a sheet moved by hand.
            launch {
                var wasHeld = false
                var rested = sheet.currentValue
                snapshotFlow {
                    SheetSignal(
                        placing = viewModel.placement != null,
                        editing = viewModel.editor != null,
                        selected = selected,
                        held = held,
                        waiting = viewModel.decision != null || viewModel.openingEditor,
                        rests = sheet.currentValue,
                        measured = previewHeight > 0,
                    )
                }.collectLatest { signal ->
                    val released = wasHeld && !signal.held
                    val arrived = signal.rests != rested
                    wasHeld = signal.held
                    rested = signal.rests
                    if (signal.held) return@collectLatest
                    // Let go of on its way to a stop, or come to rest at one by other means (a
                    // screen reader's): if that is not where it belongs, the user moved it.
                    if (released) follow(sheet.targetValue, viewModel) else if (arrived) follow(signal.rests, viewModel)
                    // A question is open, or the editor is about to: where it belongs is not known yet.
                    if (viewModel.decision != null || viewModel.openingEditor) return@collectLatest
                    val wanted = wantedStop(viewModel)
                    // Not before the preview has a height: the sheet would rise by a guess and then jump.
                    if (wanted == SheetStop.PREVIEW && previewHeight == 0) return@collectLatest
                    if (sheet.targetValue.stop() == wanted) return@collectLatest
                    try {
                        when (wanted) {
                            SheetStop.HIDDEN -> sheet.hide()
                            SheetStop.PREVIEW -> sheet.partialExpand()
                            SheetStop.DETAILS -> sheet.expand()
                        }
                    } catch (e: CancellationException) {
                        // A finger took the sheet over, which is no reason to stop looking after it.
                        currentCoroutineContext().ensureActive()
                    }
                }
            }
            // Pulled up by a finger, the editor opens under that finger, not when it lets go.
            launch {
                snapshotFlow { held && viewModel.editor == null && sheet.lift(geometry) > openLift }.collect { pulled ->
                    if (pulled) viewModel.state.value.selected?.let { viewModel.openEditor(it.key) }
                }
            }
        }
        // Out of sight, the sheet forgets the POI it was about.
        LaunchedEffect(poi == null, sheet.currentValue) {
            if (poi == null && sheet.currentValue == SheetValue.Hidden) previewed = null
        }

        BottomSheetScaffold(
            scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheet),
            sheetPeekHeight = peek,
            sheetContainerColor = MaterialTheme.colorScheme.surface,
            sheetShadowElevation = 8.dp,
            sheetDragHandle = {
                SheetHandle(
                    onHeld = { held = it },
                    // Up from the preview, down from the editor. Never out of sight, which is
                    // where the sheet itself would go from the top.
                    onClick = {
                        if (viewModel.editor != null) viewModel.closeEditorOrAsk()
                        else viewModel.state.value.selected?.let { viewModel.openEditor(it.key) }
                    },
                    label = if (session != null) "Close the details" else "Show the details",
                )
            },
            sheetContent = {
                Box(Modifier.fillMaxSize().onHeld { held = it }) {
                    val details by animateFloatAsState(
                        targetValue = if (session != null) 1f else 0f,
                        animationSpec = tween(SHEET_FADE_MS),
                        label = "details",
                    )
                    val shown = previewed
                    if (shown != null && details < 1f) {
                        PoiPreview(
                            poi = shown,
                            today = state.today,
                            freshFor = state.freshFor,
                            // Not on its way out, and not while an upload runs.
                            enabled = poi != null && session == null && !state.uploading,
                            onCheck = { viewModel.toggleCheck(shown) },
                            onMore = { viewModel.openEditor(shown.key) },
                            onQr = { viewModel.startQrScan(shown.key) },
                            // Null hides the AI button: it is shown only when turned on in the menu.
                            onAi = if (aiPrefs.showButton) ({ viewModel.startAiScan(shown.key) }) else null,
                            onDecide = { viewModel.decide(shown.key) },
                            modifier = Modifier
                                .onSizeChanged { previewHeight = it.height }
                                .graphicsLayer { alpha = 1f - details },
                        )
                    }
                    val open = edited
                    if (open != null && details > 0f) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = details }) {
                            EditorScreen(
                                session = open,
                                today = state.today,
                                freshFor = state.freshFor,
                                webBase = webBase,
                                onSave = viewModel::saveEditor,
                                onDelete = viewModel::deleteEditorPoi,
                                onMove = viewModel::startMoving,
                                onPasteLink = viewModel::linkPasted,
                                onSkipLinkCheck = viewModel::skipLinkCheck,
                                onClose = viewModel::closeEditor,
                                active = open === session && placement == null,
                                onAi = if (aiPrefs.showButton) viewModel::startAiScanInEditor else null,
                            )
                        }
                    }
                }
            },
        ) { _ ->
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
                        houseNumbers = state.houseNumbers,
                        // The pin of the placing mode is the only one then.
                        selected = poi.takeIf { placement == null },
                        covered = if (poi != null && placement == null && previewHeight > 0) geometry.peek else 0,
                        today = state.today,
                        freshFor = state.freshFor,
                        satellite = satellite,
                        placing = placement != null,
                        callbacks = callbacks,
                    )
                    if (placement != null) {
                        PlacingPin(Modifier.align(Alignment.Center))
                    }
                    MapButtons(
                        pendingEdits = state.pendingEdits,
                        placing = placement != null,
                        onAdd = { viewModel.startAdding() },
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
                    // At the lower edge of the map, and above the sheet as far as the preview
                    // reaches: the editor comes up over them.
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .offset { IntOffset(0, -sheet.rise(geometry)) },
                    ) {
                        snackbar()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            Attribution(if (satellite) ATTRIBUTION_IMAGERY else ATTRIBUTION_STREET_MAP)
                            Spacer(Modifier.weight(1f))
                            // Under the thumb, and still there while a position is chosen.
                            MyLocationButton(
                                tracking = state.tracking && state.gps != null,
                                placing = placement != null,
                                onClick = viewModel::onMyLocation,
                                modifier = Modifier.padding(8.dp),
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
}

/** What moves the sheet, or tells that it was moved. */
private data class SheetSignal(
    val placing: Boolean,
    val editing: Boolean,
    val selected: Boolean,
    val held: Boolean,
    val waiting: Boolean,
    val rests: SheetValue,
    val measured: Boolean,
)

/** In pixels: how high the screen is that the sheet moves on, and how much of itself it shows as a preview. */
private data class SheetGeometry(val height: Int, val peek: Int)

private fun SheetValue.stop(): SheetStop = when (this) {
    SheetValue.Hidden -> SheetStop.HIDDEN
    SheetValue.PartiallyExpanded -> SheetStop.PREVIEW
    SheetValue.Expanded -> SheetStop.DETAILS
}

private fun wantedStop(viewModel: MainViewModel): SheetStop = PoiSheet.wanted(
    placing = viewModel.placement != null,
    editing = viewModel.editor != null,
    selected = viewModel.state.value.selected != null,
)

/** The user sent the sheet to [value]: the app does what that asks for, see [PoiSheet.arriving]. */
private fun follow(value: SheetValue, viewModel: MainViewModel) {
    val session = viewModel.editor
    val selected = viewModel.state.value.selected
    val answer = PoiSheet.arriving(
        stop = value.stop(),
        placing = viewModel.placement != null,
        editing = session != null,
        dirty = session?.isDirty == true,
        selected = selected != null,
    )
    when (answer.action) {
        SheetAction.NOTHING -> Unit
        SheetAction.OPEN_EDITOR -> selected?.let { viewModel.openEditor(it.key) }
        SheetAction.CLOSE_EDITOR -> viewModel.closeEditor()
        SheetAction.ASK_DISCARD -> session?.confirmDiscard = true
        SheetAction.DESELECT -> viewModel.clearSelection()
    }
}

/** Where the top of the sheet is, in pixels from the top of the screen it moves on; null before it has been laid out. */
private fun SheetState.top(): Float? = try {
    requireOffset()
} catch (_: IllegalStateException) {
    null
}

/** How far the sheet stands above its preview stop, in pixels; negative below it. */
private fun SheetState.lift(geometry: SheetGeometry): Float = top()?.let { geometry.height - geometry.peek - it } ?: 0f

/** How much of the lower edge of the map the sheet covers, in pixels, counted no further than its preview reaches. */
private fun SheetState.rise(geometry: SheetGeometry): Int =
    top()?.let { (geometry.height - it).roundToInt().coerceIn(0, geometry.peek) } ?: 0

/** Tells whether a finger is on what this is put on, without taking anything away from what that finger does there. */
private fun Modifier.onHeld(change: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            change(event.changes.any { it.pressed })
        }
    }
}

/**
 * The handle at the top of the sheet: the bar that says it can be dragged. A tap on it does what
 * a drag would ([onClick]), for whoever cannot drag.
 */
@Composable
private fun SheetHandle(onHeld: (Boolean) -> Unit, onClick: () -> Unit, label: String) {
    Box(
        Modifier
            .onHeld(onHeld)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .size(width = SheetHandleTouchWidth, height = SheetHandleHeight),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = SheetHandleWidth, height = SheetHandleThickness)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape),
        )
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
            else "Drag the map until the pin points at the place. POIs that are mapped already stay on the map.",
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

/** The column in the upper right corner of the map. */
@Composable
private fun MapButtons(
    pendingEdits: Int,
    placing: Boolean,
    onAdd: () -> Unit,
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
        if (!placing) {
            SmallFloatingActionButton(
                onClick = onAdd,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add a POI")
            }
        }
    }
}

/** In the lower right corner of the map, riding on the sheet. Its icon says whether the map follows the device. */
@Composable
private fun MyLocationButton(tracking: Boolean, placing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    SmallFloatingActionButton(onClick = onClick, modifier = modifier) {
        Icon(
            painterResource(if (tracking) R.drawable.ic_my_location else R.drawable.ic_location_searching),
            contentDescription = if (placing) "Go to my location" else "Follow my location",
            tint = if (tracking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * One line at the lower edge of the map, only when there is something to say: what is running,
 * that the area is not downloaded (or old; tapping fetches it), that changes have been waiting
 * for their upload (tapping opens the upload dialog), why there are no markers, or that not all
 * POIs have one.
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
        // Also without an account: the upload dialog it opens asks for the login.
        !placing && UploadReminder.due(state.pendingEdits, state.oldestEditAt, now) -> StatusText(
            uploadReminderText(state.pendingEdits),
            NoticeBackground, NoticeText,
            onClick = onUpload,
        )
        state.areaStatus == AreaStatus.STALE -> StatusText(
            "This area was downloaded more than 3 days ago. Tap to refresh.",
            NoticeBackground, NoticeText,
            onClick = onDownload,
        )
        state.areaStatus == AreaStatus.FRESH && state.pois.isEmpty() && !placing ->
            StatusText("No POIs on this part of the map.", neutral, onNeutral)
        state.more && !placing -> StatusText("Zoom in to see all the POIs.", neutral, onNeutral)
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
 * The preview of the selected POI, which is what the sheet shows at its middle stop: which one it
 * is, "Still here", and the cameras: the QR scanner ([onQr]) and, when turned on, the AI sign
 * reader. A tap anywhere else on it opens the editor ([onMore]), as pulling the sheet up does:
 * the way to everything else about the POI. It has no button for that, on purpose: an "Edit"
 * beside "Still here" was confusing.
 *
 * @param enabled false while an upload runs, which must not meet with a new change. A download may:
 *                what it brings is put under the change, see [io.github.tbo47.stillthere.core.osm.EditMerge]
 */
@Composable
private fun PoiPreview(
    poi: Poi,
    today: LocalDate,
    freshFor: FreshFor,
    enabled: Boolean,
    onCheck: () -> Unit,
    onMore: () -> Unit,
    onQr: () -> Unit,
    onAi: (() -> Unit)?,
    onDecide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tags = poi.tags
    val disused = PoiKind.isDisused(tags)
    // Checking is offered where it adds something: the server copy is old, or to undo a check.
    // A POI the user added was checked by adding it.
    val canToggle = !poi.isNew && (CheckDate.KEY in poi.changes || CheckDate.needsCheck(poi.element.tags, today, freshFor))
    // Shared with the name, which takes its own taps for the long press: the preview ripples either way.
    val press = remember { MutableInteractionSource() }

    // The buttons take their own taps; a drag that starts anywhere on it moves the sheet.
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = press,
                indication = ripple(),
                enabled = enabled,
                onClickLabel = "Edit details",
                onClick = onMore,
            )
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    ) {
        val wide = maxWidth >= WideMenu
        val text: @Composable (Modifier) -> Unit = {
            PoiPreviewText(poi, disused, CheckDate.untouchedYears(poi, today, freshFor), enabled, press, onMore, onDecide, it)
        }
        val buttons: @Composable (Modifier) -> Unit = {
            PoiPreviewButtons(
                disused = disused,
                needsCheck = CheckDate.needsCheck(tags, today, freshFor),
                canToggle = canToggle,
                enabled = enabled,
                onCheck = onCheck,
                onQr = onQr,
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

/**
 * What the preview says about its POI: the name with the type at the right end of its line, then
 * the opening hours, and what there is to point out. A long press on the name copies it; a tap
 * opens the editor, as anywhere on the preview ([press] is the preview's, so that all of it ripples).
 *
 * @param untouched for how many years nobody has edited the POI, when that is long: its marker
 *                  on the map has a yellow border for it
 */
@Composable
private fun PoiPreviewText(
    poi: Poi,
    disused: Boolean,
    untouched: Int?,
    enabled: Boolean,
    press: MutableInteractionSource,
    onMore: () -> Unit,
    onDecide: () -> Unit,
    modifier: Modifier,
) {
    val tags = poi.tags
    val name = PoiLabel.name(tags)
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val hours = tags[OpeningHours.KEY]
    val lineColor = if (poi.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        Row {
            Text(
                text = name ?: PoiLabel.type(tags),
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
        // In the yellow of its marker's border. The editor says more about it.
        if (untouched != null) {
            Text(
                untouchedText(untouched),
                style = MaterialTheme.typography.labelLarge,
                color = NoticeText,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .background(NoticeBackground, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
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

/**
 * The buttons of the preview: check/checked, then the two cameras in the order the editor has
 * them beside its "Save": the QR scanner, and the AI scan when [onAi] is given.
 */
@Composable
private fun PoiPreviewButtons(
    disused: Boolean,
    needsCheck: Boolean,
    canToggle: Boolean,
    enabled: Boolean,
    onCheck: () -> Unit,
    onQr: () -> Unit,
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
        OutlinedButton(
            onClick = onQr,
            // Two letters to see, the whole of it for a screen reader.
            modifier = Modifier.heightIn(min = MenuButtonHeight).semantics { contentDescription = "Scan QR code" },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_qr_code_scanner),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text("QR", Modifier.padding(start = 4.dp), maxLines = 1)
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
