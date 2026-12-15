package io.github.tbo47.stillthere.core.osm

import java.util.Locale

/** Builds the XML request bodies of the OSM API 0.6 write calls. */
object OsmXmlWriter {

    /** Body of `PUT /api/0.6/changeset/create`. */
    fun changeset(tags: Map<String, String>): String = buildString {
        append("<osm><changeset>")
        appendTags(tags)
        append("</changeset></osm>")
    }

    /**
     * Body of `PUT /api/0.6/[node|way|relation]/#id` (update) or `.../create` (when the id is
     * negative, in which case id and version are left out).
     *
     * The API replaces the whole object, so node refs and relation members have to be sent back
     * exactly as they were downloaded even though the app only edits tags.
     */
    fun element(e: OsmElement, changesetId: Long): String = buildString {
        val name = e.type.apiName
        append("<osm><").append(name)
        append(" changeset=\"").append(changesetId).append('"')
        if (e.id > 0) {
            append(" id=\"").append(e.id).append('"')
            append(" version=\"").append(e.version).append('"')
        }
        if (e.type == OsmType.NODE) {
            append(" lat=\"").append(coordinate(e.lat)).append('"')
            append(" lon=\"").append(coordinate(e.lon)).append('"')
        }
        append('>')
        for (ref in e.nodeRefs) append("<nd ref=\"").append(ref).append("\"/>")
        for (m in e.members) {
            append("<member type=\"").append(m.type.apiName)
            append("\" ref=\"").append(m.ref)
            append("\" role=\"").append(escape(m.role)).append("\"/>")
        }
        appendTags(e.tags)
        append("</").append(name).append("></osm>")
    }

    /** OSM stores coordinates with seven decimals; more would be rounded by the server anyway. */
    fun coordinate(value: Double): String = String.format(Locale.ROOT, "%.7f", value)

    private fun StringBuilder.appendTags(tags: Map<String, String>) {
        for ((k, v) in tags) {
            append("<tag k=\"").append(escape(k)).append("\" v=\"").append(escape(v)).append("\"/>")
        }
    }

    /** Escapes a string for use inside a double-quoted XML attribute. */
    fun escape(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\n' -> sb.append("&#10;")
                '\r' -> sb.append("&#13;")
                '\t' -> sb.append("&#9;")
                else -> if (c >= ' ') sb.append(c) // other control characters are not valid XML 1.0
            }
        }
        return sb.toString()
    }
}
