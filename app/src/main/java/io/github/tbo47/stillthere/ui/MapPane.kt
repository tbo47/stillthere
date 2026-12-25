package io.github.tbo47.stillthere.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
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
import io.github.tbo47.stillthere.core.osm.BBox
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.data.NearbyPoi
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

/**
 * The street map: OpenFreeMap's "Bright" style, vector tiles made from OpenStreetMap data. The
 * asset is an unchanged copy of https://tiles.openfreemap.org/styles/bright; tiles, fonts and
 * icons come from the addresses in it. Vector tiles end at zoom 14 and are drawn sharp at any
 * zoom above.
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
     * The user began to drag or zoom the map, with fingers or a mouse wheel. Never called for a
     * move on the app's order, such as following the device.
     */
    val onUserGesture: () -> Unit,
    /** The new centre and zoom, and the area the map shows, after the user dragged or zoomed. */
    val onUserMoved: (LatLon, Double, BBox) -> Unit,
    /** The camera started to move, by a gesture or on the app's order. */
    val onCameraMoving: () -> Unit,
    /**
     * Centre and zoom whenever the map has been drawn completely, so after every change of the
     * camera however it came about: a drag, an animation, a turn of a mouse wheel.
     */
    val onCameraChanged: (LatLon, Double) -> Unit,
    /**
     * Centre and zoom when a gesture or an animation has come to rest, and once when the map is
     * ready. Not every change ends with this (a mouse wheel does not), so the position to trust
     * is the one from [onCameraChanged].
     */
    val onCameraIdle: (LatLon, Double) -> Unit,
    /** The key of a tapped marker. */
    val onPoiTap: (String) -> Unit,
    /** A tap beside all markers. */
    val onEmptyTap: () -> Unit,
    /** Where the map was pressed for a while. */
    val onLongPress: (LatLon) -> Unit,
)

/**
 * The map: base layer, the device position as a blue dot, and one numbered marker per listed POI.
 *
 * @param follow   while non-null, the camera keeps this position centred
 * @param focus    an order to go somewhere once; a new value is a new order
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
    pois: List<NearbyPoi>,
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
                onUserGesture = { current.onUserGesture() },
                onUserMoved = { c, z, b -> current.onUserMoved(c, z, b) },
                onCameraMoving = { current.onCameraMoving() },
                onCameraChanged = { c, z -> current.onCameraChanged(c, z) },
                onCameraIdle = { c, z -> current.onCameraIdle(c, z) },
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
    LaunchedEffect(pois, today, freshFor) { holder.showPois(pois, today, freshFor) }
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
    private val addedIcons = HashSet<String>()
    /** The layers of the street map that it shows, all but its background. */
    private var streetLayers: List<String> = emptyList()
    /** What the loaded style currently shows; null until it has been told. */
    private var shownSatellite: Boolean? = null

    private var follow: LatLon? = null
    private var pendingFocus: MapFocus? = null
    private var gps: LatLon? = null
    private var pois: List<NearbyPoi> = emptyList()
    private var today: LocalDate = LocalDate.now()
    private var freshFor = FreshFor.DEFAULT
    private var satellite = false
    private var userGesture = false

    init {
        view.onCreate(null)
        // Straight from the renderer, so that no way of moving the map is missed. A finished
        // frame is the moment to ask: MapLibre refreshes the camera position it hands out just
        // before, and would still give the previous one at the "camera did change" event.
        view.addOnDidFinishRenderingFrameListener { fully, _, _ ->
            val position = if (fully) map?.cameraPosition else null
            position?.target?.let { callbacks.onCameraChanged(LatLon(it.latitude, it.longitude), position.zoom) }
        }
        // MapLibre zooms with a mouse wheel without saying that the camera started to move.
        view.setOnGenericMotionListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_SCROLL) callbacks.onUserGesture()
            false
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
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    userGesture = true
                    callbacks.onUserGesture()
                }
                callbacks.onCameraMoving()
            }
            m.addOnCameraIdleListener {
                val position = m.cameraPosition
                val target = position.target?.let { LatLon(it.latitude, it.longitude) } ?: return@addOnCameraIdleListener
                if (userGesture) {
                    userGesture = false
                    val shown = m.projection.visibleRegion.latLngBounds
                    callbacks.onUserMoved(
                        target, position.zoom,
                        BBox(shown.longitudeWest, shown.latitudeSouth, shown.longitudeEast, shown.latitudeNorth),
                    )
                }
                callbacks.onCameraIdle(target, position.zoom)
            }
            m.addOnMapLongClickListener { point ->
                if (!placing) callbacks.onLongPress(LatLon(point.latitude, point.longitude))
                true
            }
            m.addOnMapClickListener { point ->
                if (placing) return@addOnMapClickListener false
                val p = m.projection.toScreenLocation(point)
                val slop = TAP_SLOP_DP * context.resources.displayMetrics.density
                val hits = m.queryRenderedFeatures(RectF(p.x - slop, p.y - slop, p.x + slop, p.y + slop), LAYER_POIS)
                // The query matches every marker whose icon touches the box, so several can come
                // back: take the one whose centre is closest to the finger.
                val key = hits.minByOrNull { feature ->
                    val at = feature.geometry() as? Point ?: return@minByOrNull Float.MAX_VALUE
                    val s = m.projection.toScreenLocation(LatLng(at.latitude(), at.longitude()))
                    (s.x - p.x) * (s.x - p.x) + (s.y - p.y) * (s.y - p.y)
                }?.getStringProperty(PROP_KEY)
                if (key != null) callbacks.onPoiTap(key) else callbacks.onEmptyTap()
                key != null
            }
            m.cameraPosition.let { start ->
                start.target?.let { callbacks.onCameraIdle(LatLon(it.latitude, it.longitude), start.zoom) }
            }
            applyFocus()
            val streetMap = context.assets.open(STYLE_ASSET).bufferedReader().use { it.readText() }
            m.setStyle(Style.Builder().fromJson(streetMap)) { loaded ->
                streetLayers = loaded.layers
                    .filter { it !is BackgroundLayer && it.visibility.value != Property.NONE }
                    .map { it.id }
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
                loaded.addSource(GeoJsonSource(SOURCE_GPS))
                loaded.addSource(GeoJsonSource(SOURCE_POIS))
                loaded.addLayer(
                    CircleLayer(LAYER_GPS, SOURCE_GPS).withProperties(
                        PropertyFactory.circleRadius(7f),
                        PropertyFactory.circleColor("#1a73e8"),
                        PropertyFactory.circleStrokeColor("#ffffff"),
                        PropertyFactory.circleStrokeWidth(2.5f),
                    )
                )
                loaded.addLayer(
                    SymbolLayer(LAYER_POIS, SOURCE_POIS).withProperties(
                        PropertyFactory.iconImage(Expression.get(PROP_ICON)),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.symbolSortKey(Expression.get(PROP_SORT)),
                    )
                )
                addedIcons.clear()
                style = loaded
                apply()
            }
        }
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

    fun showGps(position: LatLon?) { gps = position; apply() }
    fun showPois(list: List<NearbyPoi>, date: LocalDate, fresh: FreshFor) {
        pois = list
        today = date
        freshFor = fresh
        apply()
    }
    fun showSatellite(on: Boolean) { satellite = on; apply() }

    private fun apply() {
        val s = style ?: return
        if (!s.isFullyLoaded) return

        if (shownSatellite != satellite) {
            shownSatellite = satellite
            s.getLayer(LAYER_IMAGERY)?.setProperties(
                PropertyFactory.visibility(if (satellite) Property.VISIBLE else Property.NONE)
            )
            // Hidden under the imagery, the street map would still be downloaded and drawn. Its
            // background stays, as the colour of the imagery that has not arrived yet.
            val street = PropertyFactory.visibility(if (satellite) Property.NONE else Property.VISIBLE)
            streetLayers.forEach { s.getLayer(it)?.setProperties(street) }
        }

        val gpsFeatures = listOfNotNull(gps).map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }
        s.getSourceAs<GeoJsonSource>(SOURCE_GPS)?.setGeoJson(FeatureCollection.fromFeatures(gpsFeatures))

        val features = pois.mapIndexed { index, nearby ->
            val tags = nearby.poi.tags
            val state = when {
                PoiKind.isDisused(tags) -> MarkerState.CLOSED
                CheckDate.needsCheck(tags, today, freshFor) -> MarkerState.TO_CHECK
                else -> MarkerState.CHECKED
            }
            // The quick menu of such a POI has a yellow border too.
            val untouched = CheckDate.untouchedYears(nearby.poi, today, freshFor) != null
            val icon = "marker-${state.name}-${if (untouched) "untouched-" else ""}${index + 1}"
            if (addedIcons.add(icon)) s.addImage(icon, markerBitmap((index + 1).toString(), state, untouched))
            // Where the user has it: a moved POI shows at its new place before the upload.
            val at = nearby.poi.position
            Feature.fromGeometry(Point.fromLngLat(at.lon, at.lat)).apply {
                addStringProperty(PROP_ICON, icon)
                addStringProperty(PROP_KEY, nearby.poi.key)
                addNumberProperty(PROP_SORT, -index) // the nearest POI is drawn last, on top
            }
        }
        s.getSourceAs<GeoJsonSource>(SOURCE_POIS)?.setGeoJson(FeatureCollection.fromFeatures(features))

        // A position asked for before the map existed.
        if (follow != null && map?.cameraPosition?.zoom?.let { it < STREET_LEVEL_ZOOM } == true) follow(follow)
    }

    private enum class MarkerState(val fill: Int, val text: Int) {
        TO_CHECK(0xFFFFFFFF.toInt(), 0xFF1B1B1B.toInt()),
        CHECKED(0xFFB2FF59.toInt(), 0xFF1B1B1B.toInt()),
        CLOSED(0xFFBDBDBD.toInt(), 0xFF424242.toInt()),
    }

    /**
     * A filled circle with the POI's list number in it. When nobody has edited the POI for years
     * ([untouched]) it has a yellow border like the POI's menu, inside the dark outline: the
     * marker keeps its size, and the yellow stands out from the pale colours of the street map.
     */
    private fun markerBitmap(label: String, state: MarkerState, untouched: Boolean): Bitmap {
        val density = context.resources.displayMetrics.density
        val size = (MARKER_SIZE_DP * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val centre = size / 2f
        val stroke = 1.5f * density
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.style = Paint.Style.FILL
        paint.color = state.fill
        canvas.drawCircle(centre, centre, centre - stroke, paint)

        paint.style = Paint.Style.STROKE
        if (untouched) {
            val border = UNTOUCHED_BORDER_DP * density
            paint.strokeWidth = border
            paint.color = AttentionYellow.toArgb()
            canvas.drawCircle(centre, centre, centre - 1.5f * stroke - border / 2, paint)
        }
        paint.strokeWidth = stroke
        paint.color = 0xFF37474F.toInt()
        canvas.drawCircle(centre, centre, centre - stroke, paint)

        paint.style = Paint.Style.FILL
        paint.color = state.text
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = (if (label.length > 1) 12f else 14f) * density
        canvas.drawText(label, centre, centre - (paint.descent() + paint.ascent()) / 2, paint)
        return bitmap
    }

    private companion object {
        // Names no layer or source of the street map's style has.
        const val SOURCE_IMAGERY = "stillthere-imagery"
        const val LAYER_IMAGERY = "stillthere-imagery"
        const val SOURCE_GPS = "stillthere-gps"
        const val SOURCE_POIS = "stillthere-pois"
        const val LAYER_GPS = "stillthere-gps"
        const val LAYER_POIS = "stillthere-pois"
        const val PROP_ICON = "icon"
        const val PROP_KEY = "key"
        const val PROP_SORT = "sort"
        const val MARKER_SIZE_DP = 26f
        /** A little thinner than the menu's, to leave room for two digits. */
        const val UNTOUCHED_BORDER_DP = 2.5f
        const val TAP_SLOP_DP = 14f
        const val FOLLOW_ANIMATION_MS = 600
        const val FOCUS_ANIMATION_MS = 400
    }
}
