package io.github.tbo47.stillthere.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tbo47.stillthere.core.icons.IconShape
import io.github.tbo47.stillthere.core.icons.PoiIcons
import io.github.tbo47.stillthere.core.osm.BBox
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.HouseNumber
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.ui.theme.AttentionYellow
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The street map: OpenFreeMap's "Bright" style, vector tiles made from OpenStreetMap data. The
 * asset is https://tiles.openfreemap.org/styles/bright with one change, made by
 * `tools/build_map_style.py`: it does not show shops, restaurants and the like, whose names the
 * app writes itself ([MapHolder.nameLayer]). Tiles, fonts and icons come from the addresses in
 * it. Vector tiles end at zoom 14 and are drawn sharp at any zoom above. The house numbers are
 * not the tiles' either, which lack most of them: see [MapHolder.numberLayer].
 *
 * A copy and not the address: the app's own markers are layers of this style, so with a style
 * that has to be fetched they would be missing for as long as it cannot be (a first start
 * without a connection). And a change on the server cannot break an installed app.
 *
 * Not their "Liberty" style: it raises the buildings in 3D, and even seen from straight above
 * their walls lean over the streets and their roofs stand beside the ground plan, which is what
 * a POI is placed by.
 */
private const val STYLE_ASSET = "map/bright.json"

/** The icons of the markers and which POI has which, taken over from CoMaps: see [PoiIcons]. */
private const val ICONS_ASSET = "map/poi_icons.json"

/** Aerial imagery, raster. Tiles above zoom 19 do not exist; the map stretches the last level. */
private const val IMAGERY_TILES =
    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"
private const val IMAGERY_TILE_SIZE = 256
private const val IMAGERY_MAX_ZOOM = 19f

/** The wording OpenFreeMap asks for where the library's own attribution is not shown. */
const val ATTRIBUTION_STREET_MAP = "OpenFreeMap © OpenMapTiles Data from OpenStreetMap"
const val ATTRIBUTION_IMAGERY = "Imagery © Esri, Maxar, Earthstar Geographics"

private const val MAX_ZOOM = 21.0
private const val WORLD_ZOOM = 1.0
/** Zoomed out further than this, the first fix also zooms in to street level. */
private const val STREET_LEVEL_ZOOM = 14.0
/** How far from a whole zoom level the app keeps the camera, see [offWholeZoom]. */
private const val ZOOM_NUDGE = 0.001

/**
 * The zoom to give the camera instead of [zoom]: the same, unless it is a whole level.
 *
 * MapLibre chooses the tiles by the whole part of the zoom. While it animates a move that keeps
 * the zoom, it computes the zoom anew for every frame, and at a whole level a rounding error
 * puts some frames just below it. The map then changes its set of tiles from frame to frame and
 * drops the downloads under way each time: with every step of the walk while it follows the
 * device, as the default zoom is a whole level. A street map tile is large (1 MB in a city
 * centre), so on a slow connection it would start over and over and might never arrive.
 */
private fun offWholeZoom(zoom: Double): Double {
    val whole = Math.rint(zoom)
    if (kotlin.math.abs(zoom - whole) >= ZOOM_NUDGE) return zoom
    return if (whole + ZOOM_NUDGE <= MAX_ZOOM) whole + ZOOM_NUDGE else whole - ZOOM_NUDGE
}

/** What the map tells its owner. Each is called on the main thread. */
class MapCallbacks(
    /**
     * The new centre and zoom after the user dragged or zoomed the map with their fingers. Never
     * called for a move on the app's order, such as following the device.
     */
    val onUserMoved: (LatLon, Double) -> Unit,
    /** The camera started to move, by a gesture or on the app's order. */
    val onCameraMoving: () -> Unit,
    /**
     * Centre, zoom and the area in view whenever the map has been drawn completely, so after
     * every change of the camera however it came about: a drag, an animation, a turn of a mouse
     * wheel.
     */
    val onCameraChanged: (LatLon, Double, BBox) -> Unit,
    /**
     * The same when a gesture or an animation has come to rest, and once when the map is ready.
     * Not every change ends with this (a mouse wheel does not), so the position to trust is the
     * one from [onCameraChanged]; but this one also comes while the map is still waiting for
     * tiles.
     */
    val onCameraIdle: (LatLon, Double, BBox) -> Unit,
    /** The key of the POI whose marker or name was tapped. */
    val onPoiTap: (String) -> Unit,
    /** A tap beside all markers and names. */
    val onEmptyTap: () -> Unit,
    /** Where the map was pressed for a while. */
    val onLongPress: (LatLon) -> Unit,
)

/**
 * The map: base layer, the house numbers, the device position as a blue dot, and one marker
 * per POI – the icon of its kind, in a ring that says whether it has been checked – with the
 * POI's name beside it. The selected POI stands under a red pin.
 *
 * @param follow   while non-null, the camera keeps this position centred
 * @param focus    an order to go somewhere once; a new value is a new order
 * @param selected the POI under the pin, or null
 * @param covered  how much of the map's lower edge something lies over while a POI is selected,
 *                 in pixels: a POI selected under it is brought into view
 * @param placing  a position is being chosen with the pin: markers and long presses do nothing
 */
@Composable
fun MapPane(
    modifier: Modifier,
    initialCenter: LatLon?,
    initialZoom: Double,
    follow: LatLon?,
    focus: MapFocus?,
    gps: LatLon?,
    pois: List<Poi>,
    houseNumbers: List<HouseNumber>,
    selected: Poi?,
    covered: Int,
    today: LocalDate,
    freshFor: FreshFor,
    satellite: Boolean,
    placing: Boolean,
    callbacks: MapCallbacks,
) {
    val context = LocalContext.current
    val current by rememberUpdatedState(callbacks)

    val holder = remember {
        MapHolder(
            context, initialCenter, initialZoom,
            MapCallbacks(
                onUserMoved = { c, z -> current.onUserMoved(c, z) },
                onCameraMoving = { current.onCameraMoving() },
                onCameraChanged = { c, z, b -> current.onCameraChanged(c, z, b) },
                onCameraIdle = { c, z, b -> current.onCameraIdle(c, z, b) },
                onPoiTap = { current.onPoiTap(it) },
                onEmptyTap = { current.onEmptyTap() },
                onLongPress = { current.onLongPress(it) },
            ),
        )
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, holder) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> holder.view.onStart()
                Lifecycle.Event.ON_RESUME -> holder.view.onResume()
                Lifecycle.Event.ON_PAUSE -> holder.view.onPause()
                Lifecycle.Event.ON_STOP -> holder.view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            holder.view.onPause()
            holder.view.onStop()
            holder.view.onDestroy()
        }
    }

    LaunchedEffect(follow) { holder.follow(follow) }
    LaunchedEffect(focus) { holder.focus(focus) }
    LaunchedEffect(placing) { holder.placing = placing }
    LaunchedEffect(gps) { holder.showGps(gps) }
    LaunchedEffect(pois, selected, today, freshFor) { holder.showPois(pois, selected, today, freshFor) }
    LaunchedEffect(houseNumbers) { holder.showHouseNumbers(houseNumbers) }
    // A new selection, or more of the map covered for the same one.
    LaunchedEffect(selected?.key, covered) { if (selected != null && covered > 0) holder.reveal(selected.position, covered) }
    LaunchedEffect(satellite) { holder.showSatellite(satellite) }

    AndroidView(factory = { holder.view }, modifier = modifier)
}

/**
 * Owns the MapView. The map and its style load asynchronously, so every `show...` call just
 * records what is wanted and [apply] pushes it to the map once (and whenever) it is ready.
 */
private class MapHolder(
    private val context: Context,
    initialCenter: LatLon?,
    initialZoom: Double,
    private val callbacks: MapCallbacks,
) {
    val view = MapView(context)

    /** See [MapPane]. */
    var placing = false

    private var map: MapLibreMap? = null
    private var style: Style? = null
    /** The names of the images the style has been given. */
    private val addedIcons = HashSet<String>()
    /** The icons of the markers; null until they are read, and for good if they cannot be. */
    private var icons: PoiIcons? = null
    private var iconsRead = false
    /**
     * What the layers of the markers, the pin, the names and the device's dot were last given;
     * null if nothing yet. They are given something only when it differs: laying out a layer
     * anew costs time, and lettering may come to stand on another side.
     */
    private var shownMarkers: List<Marker>? = null
    private var shownPin: List<Marker>? = null
    private var shownPinName: List<NameLabel>? = null
    private var shownNames: List<NameLabel>? = null
    private var shownGps: List<LatLon>? = null
    private var shownNumbers: List<HouseNumber>? = null
    /** The layers of the street map that it shows, all but its background. */
    private var streetLayers: List<String> = emptyList()
    /** What the loaded style currently shows; null until it has been told. */
    private var shownSatellite: Boolean? = null

    private var follow: LatLon? = null
    private var pendingFocus: MapFocus? = null
    private var gps: LatLon? = null
    private var pois: List<Poi> = emptyList()
    private var numbers: List<HouseNumber> = emptyList()
    private var selected: Poi? = null
    private var today: LocalDate = LocalDate.now()
    private var freshFor = FreshFor.DEFAULT
    private var satellite = false
    private var userGesture = false

    init {
        view.onCreate(null)
        // Reading the icons takes longer than a frame, so not on the main thread. The markers
        // wait for them (see [apply]): drawn before, they would all change a moment later.
        thread(name = "poi-icons") {
            val read = runCatching {
                PoiIcons.parse(context.assets.open(ICONS_ASSET).bufferedReader().use { it.readText() })
            }.getOrNull()
            view.post {
                icons = read
                iconsRead = true
                apply()
            }
        }
        // Straight from the renderer, so that no way of moving the map is missed. A finished
        // frame is the moment to ask: MapLibre refreshes the camera position it hands out just
        // before, and would still give the previous one at the "camera did change" event.
        view.addOnDidFinishRenderingFrameListener { fully, _, _ ->
            val m = map
            val position = if (fully) m?.cameraPosition else null
            position?.target?.let { callbacks.onCameraChanged(LatLon(it.latitude, it.longitude), position.zoom, m!!.shown()) }
        }
        view.getMapAsync { m ->
            map = m
            m.cameraPosition = CameraPosition.Builder()
                .target(initialCenter?.let { LatLng(it.lat, it.lon) } ?: LatLng(25.0, 0.0))
                .zoom(if (initialCenter != null) offWholeZoom(initialZoom) else WORLD_ZOOM)
                .build()
            m.setMaxZoomPreference(MAX_ZOOM)
            m.uiSettings.apply {
                // North is always up: a steady map is easier to match against the street.
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = false
                // The attribution is drawn by the screen itself, as plain text.
                isAttributionEnabled = false
                isLogoEnabled = false
            }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) userGesture = true
                callbacks.onCameraMoving()
            }
            m.addOnCameraIdleListener {
                val position = m.cameraPosition
                val target = position.target?.let { LatLon(it.latitude, it.longitude) } ?: return@addOnCameraIdleListener
                if (userGesture) {
                    userGesture = false
                    callbacks.onUserMoved(target, position.zoom)
                }
                callbacks.onCameraIdle(target, position.zoom, m.shown())
            }
            m.addOnMapLongClickListener { point ->
                if (!placing) callbacks.onLongPress(LatLon(point.latitude, point.longitude))
                true
            }
            m.addOnMapClickListener { point ->
                if (placing) return@addOnMapClickListener false
                val p = m.projection.toScreenLocation(point)
                val slop = TAP_SLOP_DP * context.resources.displayMetrics.density
                val hits = m.queryRenderedFeatures(
                    RectF(p.x - slop, p.y - slop, p.x + slop, p.y + slop),
                    LAYER_POIS, LAYER_NAMES, LAYER_PIN, LAYER_PIN_NAME,
                )
                // The query matches every marker whose icon or name touches the box, so several
                // can come back: take the one whose position is closest to the finger.
                val key = hits.minByOrNull { feature ->
                    val at = feature.geometry() as? Point ?: return@minByOrNull Float.MAX_VALUE
                    val s = m.projection.toScreenLocation(LatLng(at.latitude(), at.longitude()))
                    (s.x - p.x) * (s.x - p.x) + (s.y - p.y) * (s.y - p.y)
                }?.getStringProperty(PROP_KEY)
                if (key != null) callbacks.onPoiTap(key) else callbacks.onEmptyTap()
                key != null
            }
            m.cameraPosition.let { start ->
                start.target?.let { callbacks.onCameraIdle(LatLon(it.latitude, it.longitude), start.zoom, m.shown()) }
            }
            applyFocus()
            val streetMap = context.assets.open(STYLE_ASSET).bufferedReader().use { it.readText() }
            m.setStyle(Style.Builder().fromJson(streetMap)) { loaded ->
                streetLayers = loaded.layers
                    .filter { it !is BackgroundLayer && it.visibility.value != Property.NONE }
                    .map { it.id }
                // The house numbers of the street map: among its own lettering, so that its
                // street names and the names of its bus stops are placed first.
                loaded.addSource(GeoJsonSource(SOURCE_NUMBERS))
                if (loaded.getLayer(NUMBERS_BELOW) != null) loaded.addLayerBelow(numberLayer(LAYER_NUMBERS), NUMBERS_BELOW)
                else loaded.addLayer(numberLayer(LAYER_NUMBERS))
                // Above the whole street map, labels included, and below what the app draws.
                loaded.addSource(
                    RasterSource(
                        SOURCE_IMAGERY,
                        TileSet("2.1.0", IMAGERY_TILES).apply { maxZoom = IMAGERY_MAX_ZOOM },
                        IMAGERY_TILE_SIZE,
                    )
                )
                loaded.addLayer(
                    RasterLayer(LAYER_IMAGERY, SOURCE_IMAGERY)
                        .withProperties(PropertyFactory.visibility(Property.NONE))
                )
                shownSatellite = null
                // The house numbers once more, for aerial imagery, which covers the others.
                loaded.addLayer(
                    numberLayer(LAYER_NUMBERS_IMAGERY).withProperties(PropertyFactory.visibility(Property.NONE))
                )
                loaded.addSource(GeoJsonSource(SOURCE_GPS))
                loaded.addSource(GeoJsonSource(SOURCE_POIS))
                loaded.addSource(GeoJsonSource(SOURCE_NAMES))
                loaded.addSource(GeoJsonSource(SOURCE_PIN))
                loaded.addSource(GeoJsonSource(SOURCE_PIN_NAME))
                // From the bottom: names, position, the name of the selected POI, markers, pin.
                // A name gives way to everything above it, and a house number to a name.
                loaded.addLayer(nameLayer(LAYER_NAMES, SOURCE_NAMES).apply { minZoom = NAME_MIN_ZOOM })
                loaded.addLayer(
                    CircleLayer(LAYER_GPS, SOURCE_GPS).withProperties(
                        PropertyFactory.circleRadius(7f),
                        PropertyFactory.circleColor("#1a73e8"),
                        PropertyFactory.circleStrokeColor("#ffffff"),
                        PropertyFactory.circleStrokeWidth(2.5f),
                    )
                )
                // The name of the selected POI. Above the other names, so it is placed before
                // them and they keep clear of it; and written whatever is in the way, at any
                // zoom. On a source apart from the pin's, which must not wait for a font.
                loaded.addLayer(
                    nameLayer(LAYER_PIN_NAME, SOURCE_PIN_NAME).withProperties(
                        PropertyFactory.textColor(PIN_COLOR_DARK),
                        PropertyFactory.textAllowOverlap(true),
                    )
                )
                loaded.addLayer(
                    SymbolLayer(LAYER_POIS, SOURCE_POIS).withProperties(
                        PropertyFactory.iconImage(Expression.get(PROP_ICON)),
                        // Every marker is drawn, whatever it lies on. Lettering keeps clear of
                        // it: the names below, and the street map's own, which would otherwise
                        // show cut off behind it. Without padding, so no further than needed.
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(false),
                        PropertyFactory.iconPadding(0f),
                        // Smaller from afar, where they stand close together.
                        PropertyFactory.iconSize(
                            Expression.interpolate(
                                Expression.linear(), Expression.zoom(),
                                Expression.stop(MARKER_SMALL_ZOOM, MARKER_SMALL_SCALE),
                                Expression.stop(MARKER_FULL_ZOOM, 1f),
                            )
                        ),
                        PropertyFactory.symbolSortKey(Expression.get(PROP_SORT)),
                    )
                )
                loaded.addLayer(
                    SymbolLayer(LAYER_PIN, SOURCE_PIN).withProperties(
                        PropertyFactory.iconImage(Expression.get(PROP_ICON)),
                        // Its tip is the POI's position.
                        PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(false),
                        PropertyFactory.iconPadding(0f),
                    )
                )
                addedIcons.clear()
                shownMarkers = null
                shownPin = null
                shownPinName = null
                shownNames = null
                shownGps = null
                shownNumbers = null
                style = loaded
                apply()
            }
        }
    }

    /**
     * A layer of names of POIs, each beside its marker: to its left, or else to its right,
     * below it or above it, wherever nothing is in the way. One that fits nowhere is left out; a
     * POI that is still to be checked chooses before one that is not. The names of all POIs but
     * the selected one are not written from afar, where there is no room for them.
     *
     * The map places lettering from the top layer down. The markers lie above this layer, so the
     * names keep clear of them, and the whole street map lies below it, so its street names and
     * house numbers give way to a name.
     *
     * A source of its own, apart from the markers': the font is fetched, and the map lays out
     * everything of a source together, once the fonts for that source's lettering have come or
     * have failed to. This way the markers do not wait for a font on a slow connection.
     */
    private fun nameLayer(id: String, source: String) = SymbolLayer(id, source).withProperties(
        PropertyFactory.textField(Expression.get(PROP_NAME)),
        PropertyFactory.textFont(arrayOf(NAME_FONT)),
        PropertyFactory.textSize(NAME_SIZE),
        PropertyFactory.textMaxWidth(NAME_MAX_WIDTH_EM),
        PropertyFactory.textVariableAnchor(
            // The side of the lettering that touches the marker: "right" puts it on the left.
            arrayOf(
                Property.TEXT_ANCHOR_RIGHT, Property.TEXT_ANCHOR_LEFT,
                Property.TEXT_ANCHOR_TOP, Property.TEXT_ANCHOR_BOTTOM,
            )
        ),
        PropertyFactory.textRadialOffset(NAME_OFFSET_EM),
        PropertyFactory.textJustify(Property.TEXT_JUSTIFY_AUTO),
        PropertyFactory.symbolSortKey(Expression.get(PROP_SORT)),
        PropertyFactory.textColor(
            Expression.switchCase(
                Expression.eq(Expression.get(PROP_CLOSED), Expression.literal(true)),
                Expression.color(NAME_COLOR_CLOSED),
                Expression.color(NAME_COLOR),
            )
        ),
        // White around the letters: they are read on the street map and on aerial imagery.
        PropertyFactory.textHaloColor("#ffffff"),
        PropertyFactory.textHaloWidth(NAME_HALO),
    )

    /**
     * A layer of house numbers, each where the address is: on the node that carries it, or in
     * the middle of the building. They are what tells one door of a street from the next, so
     * they are written to be found at a glance: bold and dark, on white.
     *
     * In a street of shops a marker stands on nearly every number. A number whose place is
     * taken therefore steps aside – below, above, right, left, then the four corners – by no
     * more than [NUMBER_OFFSET_EM] and half its own size, and is left out only when there is no
     * room there either.
     *
     * The numbers are the app's own, from the same download as the POIs ([HouseNumber]). The
     * tiles of the street map have a layer of them too, which is not drawn: it holds one of each
     * number per tile wherever the addresses do not name their street.
     *
     * There are two such layers on the one source, one of them visible at a time. The first
     * lies among the street map's lettering, below its street names, which are therefore placed
     * first. The second lies above aerial imagery. Both lie below the names of the POIs and the
     * markers: a number is left out where one of those is.
     */
    private fun numberLayer(id: String) = SymbolLayer(id, SOURCE_NUMBERS).withProperties(
        PropertyFactory.textField(Expression.get(PROP_NAME)),
        PropertyFactory.textFont(arrayOf(NAME_FONT)),
        PropertyFactory.textSize(
            Expression.interpolate(
                Expression.linear(), Expression.zoom(),
                Expression.stop(HOUSE_NUMBER_MIN_ZOOM, NUMBER_SIZE),
                Expression.stop(NUMBER_FULL_ZOOM, NUMBER_SIZE_FULL),
            )
        ),
        PropertyFactory.textPadding(NUMBER_PADDING),
        PropertyFactory.textVariableAnchor(
            // The side of the number that touches its place: "top" puts it below.
            arrayOf(
                Property.TEXT_ANCHOR_CENTER,
                Property.TEXT_ANCHOR_TOP, Property.TEXT_ANCHOR_BOTTOM,
                Property.TEXT_ANCHOR_LEFT, Property.TEXT_ANCHOR_RIGHT,
                Property.TEXT_ANCHOR_TOP_LEFT, Property.TEXT_ANCHOR_TOP_RIGHT,
                Property.TEXT_ANCHOR_BOTTOM_LEFT, Property.TEXT_ANCHOR_BOTTOM_RIGHT,
            )
        ),
        PropertyFactory.textRadialOffset(NUMBER_OFFSET_EM),
        PropertyFactory.textColor(NUMBER_COLOR),
        PropertyFactory.textHaloColor("#ffffff"),
        PropertyFactory.textHaloWidth(NUMBER_HALO),
    ).apply { minZoom = HOUSE_NUMBER_MIN_ZOOM }

    /** The area the map shows. */
    private fun MapLibreMap.shown(): BBox = projection.visibleRegion.latLngBounds.let {
        BBox(it.longitudeWest, it.latitudeSouth, it.longitudeEast, it.latitudeNorth)
    }

    fun follow(position: LatLon?) {
        val first = follow == null
        follow = position
        val m = map ?: return
        if (position == null) return
        val target = LatLng(position.lat, position.lon)
        val zoom = m.cameraPosition.zoom
        val zoomIn = zoom < STREET_LEVEL_ZOOM
        // Also takes the camera off a whole level that a gesture left it on.
        val steady = offWholeZoom(if (zoomIn) MainViewModel.DEFAULT_ZOOM else zoom)
        val update =
            if (steady != zoom) CameraUpdateFactory.newLatLngZoom(target, steady)
            else CameraUpdateFactory.newLatLng(target)
        if (first || zoomIn) m.moveCamera(update) else m.animateCamera(update, FOLLOW_ANIMATION_MS)
    }

    /** Goes to the position once, zooming in when the map is further out than asked. */
    fun focus(order: MapFocus?) {
        pendingFocus = order
        applyFocus()
    }

    private fun applyFocus() {
        val m = map ?: return
        val order = pendingFocus ?: return
        pendingFocus = null
        val zoom = offWholeZoom(maxOf(m.cameraPosition.zoom, order.minZoom))
        val target = LatLng(order.position.lat, order.position.lon)
        m.animateCamera(CameraUpdateFactory.newLatLngZoom(target, zoom), FOCUS_ANIMATION_MS)
    }

    /**
     * Moves the map up just as far as it takes for [position] to show above its lowest [covered]
     * pixels, which something lies over, and then sideways too when it is close to the left or
     * right edge, where the buttons are. A position that needs no move up is left alone, and so
     * is one that is not in view at all: the user has gone elsewhere. Not while following the
     * device either: the next fix would take the map back.
     */
    fun reveal(position: LatLon, covered: Int) {
        val m = map ?: return
        if (follow != null) return
        val at = m.projection.toScreenLocation(LatLng(position.lat, position.lon))
        if (at.x < 0 || at.x > view.width || at.y < 0 || at.y > view.height) return
        val density = context.resources.displayMetrics.density
        val by = at.y - (view.height - covered - REVEAL_CLEAR_DP * density)
        if (by <= 0) return
        val side = minOf(REVEAL_SIDE_DP * density, view.width / 2f)
        val across = at.x - at.x.coerceIn(side, view.width - side)
        val target = m.projection.fromScreenLocation(
            PointF(view.width / 2f + across, view.height / 2f + by)
        )
        val zoom = m.cameraPosition.zoom
        val steady = offWholeZoom(zoom)
        val update =
            if (steady != zoom) CameraUpdateFactory.newLatLngZoom(target, steady)
            else CameraUpdateFactory.newLatLng(target)
        m.animateCamera(update, REVEAL_ANIMATION_MS)
    }

    fun showGps(position: LatLon?) { gps = position; apply() }
    fun showPois(list: List<Poi>, pinned: Poi?, date: LocalDate, fresh: FreshFor) {
        pois = list
        selected = pinned
        today = date
        freshFor = fresh
        apply()
    }
    fun showHouseNumbers(list: List<HouseNumber>) { numbers = list; apply() }
    fun showSatellite(on: Boolean) { satellite = on; apply() }

    private fun apply() {
        val s = style ?: return
        if (!s.isFullyLoaded || !iconsRead) return

        if (shownSatellite != satellite) {
            shownSatellite = satellite
            s.getLayer(LAYER_IMAGERY)?.setProperties(
                PropertyFactory.visibility(if (satellite) Property.VISIBLE else Property.NONE)
            )
            // Hidden under the imagery, the street map would still be downloaded and drawn. Its
            // background stays, as the colour of the imagery that has not arrived yet.
            val street = PropertyFactory.visibility(if (satellite) Property.NONE else Property.VISIBLE)
            streetLayers.forEach { s.getLayer(it)?.setProperties(street) }
            s.getLayer(LAYER_NUMBERS)?.setProperties(street)
            s.getLayer(LAYER_NUMBERS_IMAGERY)?.setProperties(
                PropertyFactory.visibility(if (satellite) Property.VISIBLE else Property.NONE)
            )
        }

        if (numbers != shownNumbers) {
            shownNumbers = numbers
            s.getSourceAs<GeoJsonSource>(SOURCE_NUMBERS)?.setGeoJson(
                FeatureCollection.fromFeatures(numbers.map { number ->
                    Feature.fromGeometry(Point.fromLngLat(number.lon, number.lat)).apply {
                        addStringProperty(PROP_NAME, number.text)
                    }
                })
            )
        }

        val dot = listOfNotNull(gps)
        if (dot != shownGps) {
            shownGps = dot
            s.getSourceAs<GeoJsonSource>(SOURCE_GPS)?.setGeoJson(
                FeatureCollection.fromFeatures(dot.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })
            )
        }

        // The selected POI is drawn even where the map has left the listed ones behind.
        val pinned = selected
        val all = if (pinned != null && pois.none { it.key == pinned.key }) pois + pinned else pois

        // The pin stands in for the marker of its POI.
        val looks = HashMap<String, MarkerLook>()
        val markers = all.filter { it.key != pinned?.key }.map { poi ->
            val state = MarkerState.of(poi, today, freshFor)
            // The preview of such a POI says so in words.
            val untouched = CheckDate.untouchedYears(poi, today, freshFor) != null
            val look = MarkerLook(icons?.nameFor(poi.tags), state, untouched)
            looks[look.image] = look
            // Where the user has it: a moved POI shows at its new place before the upload.
            Marker(poi.key, look.image, poi.position, state.rank)
        }
        if (markers != shownMarkers) {
            shownMarkers = markers
            for ((image, look) in looks) {
                if (addedIcons.add(image)) s.addImage(image, markerBitmap(look))
            }
            s.getSourceAs<GeoJsonSource>(SOURCE_POIS)?.setGeoJson(FeatureCollection.fromFeatures(markers.map { it.feature() }))
        }

        val pin = listOfNotNull(pinned).map { poi ->
            val state = MarkerState.of(poi, today, freshFor)
            Marker(poi.key, "pin-${state.name}", poi.position, 0)
        }
        if (pin != shownPin) {
            shownPin = pin
            for (marker in pin) {
                if (addedIcons.add(marker.icon)) {
                    s.addImage(marker.icon, pinBitmap(MarkerState.valueOf(marker.icon.removePrefix("pin-"))))
                }
            }
            s.getSourceAs<GeoJsonSource>(SOURCE_PIN)?.setGeoJson(FeatureCollection.fromFeatures(pin.map { it.feature() }))
        }

        val pinName = listOfNotNull(pinned).map { it.nameLabel() }
        if (pinName != shownPinName) {
            shownPinName = pinName
            s.getSourceAs<GeoJsonSource>(SOURCE_PIN_NAME)?.setGeoJson(
                FeatureCollection.fromFeatures(pinName.mapIndexed { index, name -> name.feature(index) })
            )
        }

        val names = all
            .filter { it.key != pinned?.key }
            .map { it.nameLabel() }
            // What is still to be checked is placed first. Within that, in the order of the
            // list, which is the same every time: a name does not lose its place to another by chance.
            .sortedBy { -it.state.rank }
        if (names != shownNames) {
            shownNames = names
            s.getSourceAs<GeoJsonSource>(SOURCE_NAMES)?.setGeoJson(
                FeatureCollection.fromFeatures(names.mapIndexed { index, name -> name.feature(index) })
            )
        }

        // A position asked for before the map existed.
        if (follow != null && map?.cameraPosition?.zoom?.let { it < STREET_LEVEL_ZOOM } == true) follow(follow)
    }

    /** One marker or pin on the map. [sort]: the higher one is drawn over the lower. */
    private data class Marker(val key: String, val icon: String, val at: LatLon, val sort: Int) {
        fun feature(): Feature = Feature.fromGeometry(Point.fromLngLat(at.lon, at.lat)).apply {
            addStringProperty(PROP_ICON, icon)
            addStringProperty(PROP_KEY, key)
            addNumberProperty(PROP_SORT, sort)
        }
    }

    /** One name on the map. */
    private data class NameLabel(val key: String, val text: String, val at: LatLon, val state: MarkerState) {
        /** @param sort the lower one is placed first */
        fun feature(sort: Int): Feature = Feature.fromGeometry(Point.fromLngLat(at.lon, at.lat)).apply {
            addStringProperty(PROP_NAME, text)
            addStringProperty(PROP_KEY, key)
            addBooleanProperty(PROP_CLOSED, state == MarkerState.CLOSED)
            addNumberProperty(PROP_SORT, sort)
        }
    }

    private fun Poi.nameLabel() = NameLabel(key, PoiLabel.onMap(tags), position, MarkerState.of(this, today, freshFor))

    /**
     * What a marker looks like; the map has one image for each. [icon] is a name of [PoiIcons],
     * or null for a POI CoMaps has no icon for.
     */
    private data class MarkerLook(val icon: String?, val state: MarkerState, val untouched: Boolean) {
        val image: String get() = "marker-${icon ?: "plain"}-${state.name}${if (untouched) "-untouched" else ""}"
    }

    /**
     * What a marker says about its POI. [fill] is the colour of the ring around its icon, and of
     * the disc in the head of the pin. [rank]: the higher one matters more to a survey.
     */
    private enum class MarkerState(val fill: Int, val rank: Int) {
        CLOSED(0xFFBDBDBD.toInt(), 0),
        CHECKED(0xFFB2FF59.toInt(), 1),
        TO_CHECK(0xFFFFFFFF.toInt(), 2);

        companion object {
            fun of(poi: Poi, today: LocalDate, freshFor: FreshFor): MarkerState = when {
                PoiKind.isDisused(poi.tags) -> CLOSED
                CheckDate.needsCheck(poi.tags, today, freshFor) -> TO_CHECK
                else -> CHECKED
            }
        }
    }

    /**
     * The icon of the POI's kind as CoMaps draws it – a white drawing on a disc in the colour
     * of its group, orange for food, purple for shops – in a ring that says what there is to do:
     * white = to be checked, green = checked, grey = closed, yellow = nobody has edited it for
     * years ([MarkerLook.untouched]). A thin dark line around the ring sets it off from the pale
     * street map.
     *
     * A drawing that has no disc in CoMaps stands on a white one. A POI without an icon has an
     * empty disc. Of a closed POI the icon is grey as well: the disc, or the drawing on a white
     * disc.
     */
    private fun markerBitmap(look: MarkerLook): Bitmap {
        val density = context.resources.displayMetrics.density
        val size = ceil(MARKER_SIZE_DP * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val centre = size / 2f
        val disc = MARKER_DISC_DP * density
        val ring = disc + MARKER_RING_DP * density
        val closed = look.state == MarkerState.CLOSED
        val icon = look.icon?.let { icons?.icon(it) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.style = Paint.Style.FILL
        paint.color = MARKER_OUTLINE
        canvas.drawCircle(centre, centre, ring + MARKER_OUTLINE_DP * density, paint)
        paint.color = if (look.untouched) AttentionYellow.toArgb() else look.state.fill
        canvas.drawCircle(centre, centre, ring, paint)
        paint.color = when {
            icon == null -> if (closed) MARKER_CLOSED else MARKER_PLAIN
            icon.disc == null -> WHITE
            closed -> MARKER_CLOSED
            else -> icon.disc
        }
        canvas.drawCircle(centre, centre, disc, paint)

        if (icon != null) {
            // The icon's coordinates have the disc as the circle of radius 1 around (0, 0).
            canvas.save()
            canvas.translate(centre, centre)
            canvas.scale(disc, disc)
            for (shape in icon.shapes) draw(canvas, shape, paint, grey = closed)
            canvas.restore()
        }
        return bitmap
    }

    /** One outline of an icon; with [grey], whatever of it is not white in [MARKER_CLOSED]. */
    private fun draw(canvas: Canvas, shape: IconShape, paint: Paint, grey: Boolean) {
        val path = Path()
        for (step in shape.steps) {
            val p = step.points
            when (step.command) {
                'M' -> path.moveTo(p[0], p[1])
                'L' -> path.lineTo(p[0], p[1])
                'Q' -> path.quadTo(p[0], p[1], p[2], p[3])
                'C' -> path.cubicTo(p[0], p[1], p[2], p[3], p[4], p[5])
                'Z' -> path.close()
            }
        }
        path.fillType = if (shape.evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
        val alpha = (shape.alpha * 255).roundToInt().coerceIn(0, 255)
        fun shade(color: Int) = if (grey && color != WHITE) MARKER_CLOSED else color
        shape.fill?.let {
            paint.style = Paint.Style.FILL
            paint.color = shade(it)
            paint.alpha = alpha
            canvas.drawPath(path, paint)
        }
        shape.stroke?.let {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = shape.width
            paint.strokeCap = when (shape.cap) {
                "round" -> Paint.Cap.ROUND
                "square" -> Paint.Cap.SQUARE
                else -> Paint.Cap.BUTT
            }
            paint.strokeJoin = when (shape.join) {
                "round" -> Paint.Join.ROUND
                "bevel" -> Paint.Join.BEVEL
                else -> Paint.Join.MITER
            }
            paint.color = shade(it)
            paint.alpha = alpha
            canvas.drawPath(path, paint)
        }
    }

    /**
     * The pin of the selected POI: red, with a white rim so that it shows on any ground, its
     * tip in the middle of the lower edge. The disc in its head has the colour the POI's marker
     * had, so that the pin still says whether the POI is checked.
     */
    private fun pinBitmap(state: MarkerState): Bitmap {
        val density = context.resources.displayMetrics.density
        val width = PIN_WIDTH_DP * density
        val height = PIN_HEIGHT_DP * density
        val bitmap = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rim = 1.5f * density
        val radius = width / 2 - rim
        val cx = width / 2
        val cy = radius + rim
        val tip = height - rim
        // The head is a circle; the sides run from the tip to where they touch it.
        val spread = Math.toDegrees(Math.acos((radius / (tip - cy)).toDouble())).toFloat()
        val outline = Path().apply {
            moveTo(cx, tip)
            arcTo(RectF(cx - radius, cy - radius, cx + radius, cy + radius), 90f + spread, 360f - 2 * spread)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.FILL
        paint.color = PIN_COLOR
        canvas.drawPath(outline, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = rim
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawPath(outline, paint)

        paint.style = Paint.Style.FILL
        paint.color = state.fill
        canvas.drawCircle(cx, cy, radius * PIN_DISC_SHARE, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = PIN_COLOR_DARK
        canvas.drawCircle(cx, cy, radius * PIN_DISC_SHARE, paint)
        return bitmap
    }

    private companion object {
        // Names no layer or source of the street map's style has.
        const val SOURCE_IMAGERY = "stillthere-imagery"
        const val LAYER_IMAGERY = "stillthere-imagery"
        const val SOURCE_GPS = "stillthere-gps"
        const val SOURCE_POIS = "stillthere-pois"
        const val SOURCE_NAMES = "stillthere-names"
        const val SOURCE_PIN = "stillthere-pin"
        const val SOURCE_PIN_NAME = "stillthere-pin-name"
        const val SOURCE_NUMBERS = "stillthere-housenumbers"
        const val LAYER_NUMBERS = "stillthere-housenumbers"
        const val LAYER_NUMBERS_IMAGERY = "stillthere-housenumbers-imagery"
        /**
         * The layer of the street map's style the house numbers are put below: the names of bus
         * stops and stations, the first of its lettering that goes before a house number.
         */
        const val NUMBERS_BELOW = "poi_transit"
        const val LAYER_GPS = "stillthere-gps"
        const val LAYER_POIS = "stillthere-pois"
        const val LAYER_NAMES = "stillthere-names"
        const val LAYER_PIN = "stillthere-pin"
        const val LAYER_PIN_NAME = "stillthere-pin-name"
        const val PROP_ICON = "icon"
        const val PROP_KEY = "key"
        const val PROP_SORT = "sort"
        const val PROP_NAME = "name"
        const val PROP_CLOSED = "closed"
        /** The disc of a marker has the size CoMaps draws it at; this is its radius. */
        const val MARKER_DISC_DP = 8.25f
        /** The ring around the disc, in the colour of the POI's state. */
        const val MARKER_RING_DP = 2.5f
        /** The dark line around the ring. */
        const val MARKER_OUTLINE_DP = 1f
        const val MARKER_SIZE_DP = 2 * (MARKER_DISC_DP + MARKER_RING_DP + MARKER_OUTLINE_DP)
        const val MARKER_OUTLINE = 0xFF37474F.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        /** The disc of a POI CoMaps has no icon for: the grey CoMaps gives public services. */
        const val MARKER_PLAIN = 0xFF747E86.toInt()
        /** The icon of a closed POI. */
        const val MARKER_CLOSED = 0xFF9E9E9E.toInt()
        /** Up to the first zoom the markers are drawn at this share of their size, from the second on in full. */
        const val MARKER_SMALL_ZOOM = 14
        const val MARKER_SMALL_SCALE = 0.35f
        const val MARKER_FULL_ZOOM = 17
        const val PIN_WIDTH_DP = 28f
        const val PIN_HEIGHT_DP = 40f
        const val PIN_COLOR = 0xFFEA4335.toInt()
        const val PIN_COLOR_DARK = 0xFFB31412.toInt()
        /** The disc in the head of the pin, as a share of the head's radius. */
        const val PIN_DISC_SHARE = 0.42f
        /** One of the fonts the street map's style uses, so it comes from the same place. */
        const val NAME_FONT = "Noto Sans Bold"
        /** In the map's pixels, which are dp. */
        const val NAME_SIZE = 12f
        const val NAME_HALO = 1.5f
        /** A line of a name is at most this wide, in letter heights; a longer name is broken. */
        const val NAME_MAX_WIDTH_EM = 9f
        /** Further out than this the names are not written: the markers stand too close for them. */
        const val NAME_MIN_ZOOM = 15f
        /**
         * From the centre of the marker to the lettering, in letter heights: the marker's radius
         * (11.75 dp) and a gap. Above and below, the map takes 7/24 off this for the room a line
         * has over its letters, and the lettering claims 2 dp around itself: with less than
         * 1.45, a name would find its own marker in the way there. Beside the pin, which is
         * 14 dp to either side of the same point, it is enough too.
         */
        const val NAME_OFFSET_EM = 1.6f
        const val NAME_COLOR = 0xFF1B1B1B.toInt()
        /**
         * Closer than this the house numbers are written. Half a level before the zoom the app
         * starts at (17): a map pinched out a little still has them.
         */
        const val HOUSE_NUMBER_MIN_ZOOM = 16.5f
        /** The size of a house number at [HOUSE_NUMBER_MIN_ZOOM], growing to the second at [NUMBER_FULL_ZOOM]. */
        const val NUMBER_SIZE = 11f
        const val NUMBER_SIZE_FULL = 15f
        const val NUMBER_FULL_ZOOM = 19f
        const val NUMBER_HALO = 1.5f
        /**
         * How far a house number steps aside when something stands on its place, in letter
         * heights, on top of half its own size: at most 13 dp, which is 5 m at zoom 17 and a
         * metre at zoom 19 – still the same door.
         */
        const val NUMBER_OFFSET_EM = 0.5f
        /** The room a house number claims around itself. */
        const val NUMBER_PADDING = 2f
        /** A dark brown: apart from the names of the POIs, which are black, and strong on the pale buildings. */
        const val NUMBER_COLOR = 0xFF5D4037.toInt()
        /** A closed POI's, grey like its marker. */
        const val NAME_COLOR_CLOSED = 0xFF757575.toInt()
        const val TAP_SLOP_DP = 14f
        const val FOLLOW_ANIMATION_MS = 600
        const val FOCUS_ANIMATION_MS = 400
        const val REVEAL_ANIMATION_MS = 300
        /** A revealed POI comes to lie this far above what covers the map: room for what rides on that. */
        const val REVEAL_CLEAR_DP = 56f
        /** … and at least this far from the left and right edges: clear of the "my location" button. */
        const val REVEAL_SIDE_DP = 88f
    }
}
