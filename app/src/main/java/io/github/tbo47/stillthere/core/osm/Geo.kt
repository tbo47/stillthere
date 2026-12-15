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
