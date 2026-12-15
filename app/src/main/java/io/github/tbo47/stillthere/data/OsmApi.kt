package io.github.tbo47.stillthere.data

import io.github.tbo47.stillthere.core.osm.BBox
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.OsmType
import io.github.tbo47.stillthere.core.osm.OsmXmlParser
import io.github.tbo47.stillthere.core.osm.OsmXmlWriter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/** A non-2xx answer from the OSM API. [message] is the plain-text explanation the API sends. */
class OsmApiException(val code: Int, message: String) : IOException("HTTP $code: $message") {
    /** The object was changed on the server since it was downloaded. */
    val isConflict get() = code == 409
    /** The object no longer exists. */
    val isGone get() = code == 410 || code == 404
    val isUnauthorized get() = code == 401 || code == 403
    /** The object cannot be deleted because a way or a relation still refers to it. */
    val isInUse get() = code == 412
}

data class OsmUser(val id: Long, val displayName: String)

/**
 * Blocking client for the parts of the OSM API 0.6 the app uses. Call from a background thread.
 *
 * @param token returns the OAuth2 bearer token, or null when the user is not logged in. Reading
 *              never needs it; every write does.
 */
class OsmApi(
    private val http: OkHttpClient,
    private val server: OsmServer,
    private val token: () -> String?,
) {
    private val xml = "text/xml; charset=utf-8".toMediaType()

    /**
     * Everything inside the box, filtered by [keep]. The API refuses boxes that hold more than
     * 50 000 nodes; such a box is split in four and each quarter fetched on its own.
     */
    fun downloadMap(
        bbox: BBox,
        keep: (Map<String, String>) -> Boolean,
        depth: Int = 0,
    ): List<OsmElement> {
        val request = get("/api/0.6/map?bbox=${bbox.toApiString()}")
        try {
            return http.newCall(request).execute().use { response ->
                response.check()
                OsmXmlParser.parse(response.body!!.byteStream(), keep)
            }
        } catch (e: OsmApiException) {
            val tooBig = e.code == 400 && e.message.orEmpty().contains("too many", ignoreCase = true)
            if (!tooBig || depth >= 3) throw e
        }
        val midLon = (bbox.west + bbox.east) / 2
        val midLat = (bbox.south + bbox.north) / 2
        val quarters = listOf(
            BBox(bbox.west, bbox.south, midLon, midLat),
            BBox(midLon, bbox.south, bbox.east, midLat),
            BBox(bbox.west, midLat, midLon, bbox.north),
            BBox(midLon, midLat, bbox.east, bbox.north),
        )
        // An object that straddles two quarters comes back twice.
        return quarters.flatMap { downloadMap(it, keep, depth + 1) }.distinctBy { it.key }
    }

    /**
     * The current server version of one object, or null if it was deleted. Ways and relations are
     * fetched with their nodes so that they get a position.
     */
    fun fetchElement(type: OsmType, id: Long): OsmElement? {
        val suffix = if (type == OsmType.NODE) "" else "/full"
        val request = get("/api/0.6/${type.apiName}/$id$suffix")
        return try {
            http.newCall(request).execute().use { response ->
                response.check()
                OsmXmlParser.parse(response.body!!.byteStream())
                    .firstOrNull { it.type == type && it.id == id }
            }
        } catch (e: OsmApiException) {
            if (e.isGone) null else throw e
        }
    }

    /**
     * True when at least one way uses the node, as a corner of a building, a point of a road...
     * Moving such a node would bend the way.
     */
    fun nodeIsInWay(id: Long): Boolean {
        val request = get("/api/0.6/node/$id/ways")
        return http.newCall(request).execute().use { response ->
            response.check()
            // The parser only returns objects with tags, and a way may have none.
            response.body!!.string().contains("<way")
        }
    }

    fun userDetails(): OsmUser {
        val request = get("/api/0.6/user/details.json", authenticated = true)
        return http.newCall(request).execute().use { response ->
            response.check()
            val user = Json.parseToJsonElement(response.body!!.string()).jsonObject["user"]!!.jsonObject
            OsmUser(
                id = user["id"]!!.jsonPrimitive.long,
                displayName = user["display_name"]!!.jsonPrimitive.content,
            )
        }
    }

    /** Opens a changeset and returns its id. */
    fun createChangeset(tags: Map<String, String>): Long =
        put("/api/0.6/changeset/create", OsmXmlWriter.changeset(tags)).trim().toLong()

    fun closeChangeset(id: Long) {
        put("/api/0.6/changeset/$id/close", "")
    }

    /**
     * Uploads the object as its next version and returns the new version number.
     * @throws OsmApiException with [OsmApiException.isConflict] when [element]'s version is not
     *         the server's current one, or [OsmApiException.isGone] when it was deleted.
     */
    fun updateElement(element: OsmElement, changesetId: Long): Int =
        put(
            "/api/0.6/${element.type.apiName}/${element.id}",
            OsmXmlWriter.element(element, changesetId),
        ).trim().toInt()

    /**
     * Deletes the object and returns the version number the deletion got.
     * @throws OsmApiException with [OsmApiException.isConflict] when [element]'s version is not
     *         the server's current one, [OsmApiException.isGone] when it is already deleted, or
     *         [OsmApiException.isInUse] when a way or relation still refers to it.
     */
    fun deleteElement(element: OsmElement, changesetId: Long): Int =
        send(
            "DELETE",
            "/api/0.6/${element.type.apiName}/${element.id}",
            // The API only looks at id, version, changeset and position; tags need not be sent.
            OsmXmlWriter.element(element.copy(tags = emptyMap()), changesetId),
        ).trim().toIntOrNull() ?: (element.version + 1)

    /** Creates a new object (the id of [element] is ignored) and returns the id it was given. */
    fun createElement(element: OsmElement, changesetId: Long): Long =
        put(
            "/api/0.6/${element.type.apiName}/create",
            OsmXmlWriter.element(element.copy(id = -1), changesetId),
        ).trim().toLong()

    private fun get(path: String, authenticated: Boolean = false): Request {
        val builder = Request.Builder().url(server.apiBase + path)
        if (authenticated) builder.authorize()
        return builder.build()
    }

    private fun put(path: String, body: String): String = send("PUT", path, body)

    private fun send(method: String, path: String, body: String): String {
        val request = Request.Builder()
            .url(server.apiBase + path)
            .authorize()
            .method(method, body.toRequestBody(xml))
            .build()
        return http.newCall(request).execute().use { response ->
            response.check()
            response.body?.string().orEmpty()
        }
    }

    private fun Request.Builder.authorize(): Request.Builder {
        val t = token() ?: throw OsmApiException(401, "Not logged in")
        return header("Authorization", "Bearer $t")
    }

    private fun Response.check() {
        if (isSuccessful) return
        val text = runCatching { body?.string() }.getOrNull()?.trim().orEmpty()
        val error = text.ifEmpty { header("Error").orEmpty() }.ifEmpty { message }
        throw OsmApiException(code, error.take(500))
    }
}
