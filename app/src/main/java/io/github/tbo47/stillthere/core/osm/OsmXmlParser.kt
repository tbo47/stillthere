package io.github.tbo47.stillthere.core.osm

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Streaming parser for OSM API 0.6 XML (`/map`, `/node/#`, `/way/#/full`, ...).
 *
 * The API always sends nodes first, then ways, then relations, so one pass is enough: node
 * coordinates are remembered while reading, and used to give each way and relation a position.
 * Untagged nodes are only kept as coordinates and never returned.
 *
 * Every reference from a way or a relation is remembered too, and the returned elements that
 * are referred to get [OsmElement.isMember]. A `/map` answer contains every way and relation
 * that uses one of its nodes, so for such an answer the flag is complete.
 */
object OsmXmlParser {

    /**
     * @param keep decides which elements are returned, given their tags. Elements without tags
     *             are never offered.
     */
    fun parse(
        input: InputStream,
        keep: (Map<String, String>) -> Boolean = { true },
    ): List<OsmElement> {
        val handler = Handler(keep)
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        factory.newSAXParser().parse(input, handler)
        return handler.result.map { if (it.key in handler.referenced) it.copy(isMember = true) else it }
    }

    private class Handler(private val keep: (Map<String, String>) -> Boolean) : DefaultHandler() {
        val result = ArrayList<OsmElement>()

        /** Keys (`n123`...) of everything some way or relation refers to. */
        val referenced = HashSet<String>()

        private val nodeCoords = HashMap<Long, LatLon>()
        private val wayCentres = HashMap<Long, LatLon>()

        private var type: OsmType? = null
        private var id = 0L
        private var version = 0
        private var timestamp: String? = null
        private var lat = Double.NaN
        private var lon = Double.NaN
        private var tags = LinkedHashMap<String, String>()
        private var refs = ArrayList<Long>()
        private var members = ArrayList<OsmMember>()

        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            when (qName) {
                "node", "way", "relation" -> {
                    type = OsmType.fromApiName(qName)
                    id = a.getValue("id")?.toLongOrNull() ?: 0L
                    version = a.getValue("version")?.toIntOrNull() ?: 0
                    timestamp = a.getValue("timestamp")
                    lat = a.getValue("lat")?.toDoubleOrNull() ?: Double.NaN
                    lon = a.getValue("lon")?.toDoubleOrNull() ?: Double.NaN
                    tags = LinkedHashMap()
                    refs = ArrayList()
                    members = ArrayList()
                }
                "tag" -> {
                    val k = a.getValue("k")
                    val v = a.getValue("v")
                    if (type != null && k != null && v != null) tags[k] = v
                }
                "nd" -> a.getValue("ref")?.toLongOrNull()?.let {
                    refs.add(it)
                    referenced.add(elementKey(OsmType.NODE, it))
                }
                "member" -> {
                    val memberType = a.getValue("type")?.let { OsmType.fromApiName(it) }
                    val ref = a.getValue("ref")?.toLongOrNull()
                    if (memberType != null && ref != null) {
                        members.add(OsmMember(memberType, ref, a.getValue("role") ?: ""))
                        referenced.add(elementKey(memberType, ref))
                    }
                }
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val current = type ?: return
            if (qName != current.apiName) return
            type = null

            val position: LatLon? = when (current) {
                OsmType.NODE -> {
                    if (lat.isNaN() || lon.isNaN()) null
                    else LatLon(lat, lon).also { nodeCoords[id] = it }
                }
                OsmType.WAY -> centreOf(refs.mapNotNull { nodeCoords[it] })?.also { wayCentres[id] = it }
                OsmType.RELATION -> centreOf(members.mapNotNull {
                    when (it.type) {
                        OsmType.NODE -> nodeCoords[it.ref]
                        OsmType.WAY -> wayCentres[it.ref]
                        OsmType.RELATION -> null
                    }
                })
            }

            if (tags.isEmpty() || !keep(tags)) return
            result.add(
                OsmElement(
                    type = current,
                    id = id,
                    version = version,
                    tags = tags,
                    lat = position?.lat ?: Double.NaN,
                    lon = position?.lon ?: Double.NaN,
                    nodeRefs = if (current == OsmType.WAY) refs else emptyList(),
                    members = if (current == OsmType.RELATION) members else emptyList(),
                    timestamp = timestamp,
                )
            )
        }

        /** Centre of the bounding box of the points, or null when there are none. */
        private fun centreOf(points: List<LatLon>): LatLon? {
            if (points.isEmpty()) return null
            var minLat = Double.MAX_VALUE
            var maxLat = -Double.MAX_VALUE
            var minLon = Double.MAX_VALUE
            var maxLon = -Double.MAX_VALUE
            for (p in points) {
                if (p.lat < minLat) minLat = p.lat
                if (p.lat > maxLat) maxLat = p.lat
                if (p.lon < minLon) minLon = p.lon
                if (p.lon > maxLon) maxLon = p.lon
            }
            return LatLon((minLat + maxLat) / 2, (minLon + maxLon) / 2)
        }
    }
}
