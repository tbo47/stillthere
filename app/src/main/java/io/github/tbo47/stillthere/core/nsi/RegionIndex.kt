package io.github.tbo47.stillthere.core.nsi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Answers "which name-suggestion-index location codes apply at this position?".
 *
 * Built from `regions.jsonl` (see tools/build_nsi.py): each region is an area (a country, a
 * territory, or one of NSI's custom areas such as `fr-idf.geojson`) together with every location
 * code that is true inside it. Outlines are kept as text and only decoded for the few regions
 * whose bounding box contains a queried position.
 */
class RegionIndex private constructor(private val regions: List<Region>) {

    private class Region(
        val ids: List<String>,
        val countryCode: String,
        val west: Double, val south: Double, val east: Double, val north: Double,
        private val encoded: String,
    ) {
        /** Polygons, each a list of rings (outer first, then holes), each ring `lon, lat, lon, lat...`. */
        val polygons: List<List<DoubleArray>> by lazy {
            encoded.split('|').map { polygon ->
                polygon.split('/').map { ring ->
                    val numbers = ring.split(' ')
                    DoubleArray(numbers.size) { numbers[it].toDouble() }
                }
            }
        }

        fun contains(lat: Double, lon: Double): Boolean {
            if (lat < south || lat > north || lon < west || lon > east) return false
            return polygons.any { rings ->
                // Inside the outer ring and in none of the holes.
                ringContains(rings[0], lat, lon) && (1 until rings.size).none { ringContains(rings[it], lat, lon) }
            }
        }
    }

    /** Every location code valid at the position. The world code `001` is always among them. */
    fun codesAt(lat: Double, lon: Double): Set<String> {
        val codes = HashSet<String>()
        codes.add(WORLD)
        for (region in regions) {
            if (region.contains(lat, lon)) codes.addAll(region.ids)
        }
        return codes
    }

    /** Lower-case ISO 3166-1 alpha-2 code of the country at the position, or null at sea. */
    fun countryAt(lat: Double, lon: Double): String? =
        regions.firstOrNull { it.countryCode.isNotEmpty() && it.contains(lat, lon) }?.countryCode

    companion object {
        const val WORLD = "001"

        /** @param lines the lines of `regions.jsonl`; the first one is a header. */
        fun load(lines: Sequence<String>): RegionIndex {
            val regions = ArrayList<Region>()
            lines.drop(1).filter { it.isNotBlank() }.forEach { line ->
                val o = Json.parseToJsonElement(line).jsonObject
                val box = o["b"]!!.jsonArray.map { it.jsonPrimitive.double }
                regions.add(
                    Region(
                        ids = o["ids"]!!.jsonArray.map { it.jsonPrimitive.content },
                        countryCode = o["cc"]?.jsonPrimitive?.content.orEmpty(),
                        west = box[0], south = box[1], east = box[2], north = box[3],
                        encoded = o["g"]!!.jsonPrimitive.content,
                    )
                )
            }
            return RegionIndex(regions)
        }

        /** Even-odd ray casting; [ring] is `lon, lat, lon, lat, ...`. */
        internal fun ringContains(ring: DoubleArray, lat: Double, lon: Double): Boolean {
            var inside = false
            val n = ring.size / 2
            var j = n - 1
            for (i in 0 until n) {
                val xi = ring[2 * i]
                val yi = ring[2 * i + 1]
                val xj = ring[2 * j]
                val yj = ring[2 * j + 1]
                if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) {
                    inside = !inside
                }
                j = i
            }
            return inside
        }
    }
}
