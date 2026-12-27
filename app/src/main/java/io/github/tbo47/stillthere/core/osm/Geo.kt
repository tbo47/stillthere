package io.github.tbo47.stillthere.core.osm

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)

/** West, south, east, north in degrees: the order the OSM API expects for `bbox=`. */
data class BBox(val west: Double, val south: Double, val east: Double, val north: Double) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in south..north && lon in west..east

    fun contains(other: BBox): Boolean =
        other.west >= west && other.east <= east && other.south >= south && other.north <= north

    val center: LatLon get() = LatLon((south + north) / 2, (west + east) / 2)

    /**
     * The box with [share] of its width added on its left and on its right, and as much of its
     * height above and below: with 0.5, twice as wide and twice as high around the same middle.
     */
    fun grown(share: Double): BBox {
        val dLon = (east - west) * share
        val dLat = (north - south) * share
        return BBox(
            west = (west - dLon).coerceAtLeast(-180.0),
            south = (south - dLat).coerceAtLeast(-90.0),
            east = (east + dLon).coerceAtMost(180.0),
            north = (north + dLat).coerceAtMost(90.0),
        )
    }

    fun toApiString(): String = "%.7f,%.7f,%.7f,%.7f".format(java.util.Locale.ROOT, west, south, east, north)
}

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0
    private const val METERS_PER_DEGREE_LAT = 111_320.0

    /** Great-circle distance in metres (haversine). */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun distanceMeters(a: LatLon, b: LatLon): Double = distanceMeters(a.lat, a.lon, b.lat, b.lon)

    /**
     * True when two positions are the same to the seven decimals OSM stores (about a centimetre),
     * so that a position that went to the server and back does not count as moved.
     */
    fun samePosition(a: LatLon, b: LatLon): Boolean =
        Math.abs(a.lat - b.lat) < SAME_POSITION_DEGREES && Math.abs(a.lon - b.lon) < SAME_POSITION_DEGREES

    private const val SAME_POSITION_DEGREES = 0.5e-7

    /** The position as OSM will store it: latitude and longitude rounded to seven decimals. */
    fun rounded(position: LatLon): LatLon =
        LatLon(Math.round(position.lat * 1e7) / 1e7, Math.round(position.lon * 1e7) / 1e7)

    /**
     * How far the point is from [from], as a number that is cheap to work out and good enough to
     * put nearby points in order: degrees squared, with a degree of longitude as short as it is
     * at [from]. The database orders by the same ([io.github.tbo47.stillthere.data.PoiStore.nearestIn]).
     */
    fun nearness(from: LatLon, lat: Double, lon: Double): Double {
        val dLat = lat - from.lat
        val dLon = (lon - from.lon) * cos(Math.toRadians(from.lat))
        return dLat * dLat + dLon * dLon
    }

    /**
     * Whether a list of the points nearest to the middle of [view], cut off after one that is
     * [reach] away from it ([nearness]), holds every point of the view: it does when no corner of
     * the view is further away than that.
     */
    fun reaches(view: BBox, reach: Double): Boolean = nearness(view.center, view.north, view.east) <= reach

    /** The box that extends [radiusMeters] from the centre in each of the four directions. */
    fun boxAround(lat: Double, lon: Double, radiusMeters: Double): BBox {
        val dLat = radiusMeters / METERS_PER_DEGREE_LAT
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.01)
        val dLon = radiusMeters / (METERS_PER_DEGREE_LAT * cosLat)
        return BBox(
            west = (lon - dLon).coerceAtLeast(-180.0),
            south = (lat - dLat).coerceAtLeast(-90.0),
            east = (lon + dLon).coerceAtMost(180.0),
            north = (lat + dLat).coerceAtMost(90.0),
        )
    }
}
