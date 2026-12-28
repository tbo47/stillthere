package io.github.tbo47.stillthere.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.tbo47.stillthere.core.osm.BBox
import io.github.tbo47.stillthere.core.osm.HouseNumber
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.OsmMember
import io.github.tbo47.stillthere.core.osm.OsmType
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.parseElementKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** A box that was downloaded, and when (epoch milliseconds). */
data class DownloadedArea(val bbox: BBox, val downloaded: Long)

/**
 * Local SQLite database: the downloaded POIs and house numbers, the areas they were downloaded
 * for, and the user's pending edits. All calls block; use them from a background thread.
 *
 * Schema (version 5; version 1 lacked `poi.member` and `edit.deleted`, version 2 `edit.lat` and
 * `edit.lon`, version 3 `edit.base`, version 4 the table `housenumber`):
 * ```
 * poi (key TEXT PRIMARY KEY,   -- n123 / w123 / r123; n-1, n-2... for a node the user added
 *      version INTEGER,        -- 0 for a node the user added
 *      lat REAL, lon REAL,
 *      tags TEXT,              -- JSON object
 *      nodes TEXT,             -- way: node ids joined by ","
 *      members TEXT,           -- relation: JSON array of [type, ref, role]
 *      timestamp TEXT,         -- last edit on the server, ISO-8601
 *      downloaded INTEGER,     -- epoch ms
 *      member INTEGER)         -- 1 when a way or relation refers to the object
 * area(west REAL, south REAL, east REAL, north REAL, downloaded INTEGER)
 * edit(key TEXT PRIMARY KEY,   -- same key as poi
 *      changes TEXT,           -- JSON object: tag key -> new value, or null to remove the key
 *      updated INTEGER,        -- epoch ms
 *      error TEXT,             -- why the last upload attempt failed, if it did
 *      deleted INTEGER,        -- 1 when the user asked for the object to be removed
 *      lat REAL, lon REAL,     -- where the user moved the object to; NULL when it was not moved
 *      base TEXT)              -- JSON object: the server's tags the changes were made on
 * housenumber(key TEXT PRIMARY KEY, -- the object that carries the number: n123 / w123 / r123
 *      lat REAL, lon REAL,
 *      number TEXT)            -- as it is written on the map
 * ```
 *
 * A node the user added is a `poi` row without tags plus an `edit` row with all its tags; it
 * always has that edit row, which is what keeps it through downloads.
 */
class PoiStore(context: Context) : SQLiteOpenHelper(context, "stillthere.db", null, 5), UploadStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE poi (
                key TEXT PRIMARY KEY NOT NULL,
                version INTEGER NOT NULL,
                lat REAL NOT NULL,
                lon REAL NOT NULL,
                tags TEXT NOT NULL,
                nodes TEXT NOT NULL DEFAULT '',
                members TEXT NOT NULL DEFAULT '',
                timestamp TEXT,
                downloaded INTEGER NOT NULL,
                member INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX poi_lat ON poi (lat)")
        db.execSQL(
            """CREATE TABLE area (
                west REAL NOT NULL, south REAL NOT NULL, east REAL NOT NULL, north REAL NOT NULL,
                downloaded INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE edit (
                key TEXT PRIMARY KEY NOT NULL,
                changes TEXT NOT NULL,
                updated INTEGER NOT NULL,
                error TEXT,
                deleted INTEGER NOT NULL DEFAULT 0,
                lat REAL,
                lon REAL,
                base TEXT)"""
        )
        createHouseNumbers(db)
    }

    private fun createHouseNumbers(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE housenumber (
                key TEXT PRIMARY KEY NOT NULL,
                lat REAL NOT NULL,
                lon REAL NOT NULL,
                number TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX housenumber_lat ON housenumber (lat)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Objects stored before count as "nothing refers to them" until they are downloaded
            // again; the server refuses a wrong deletion, see Uploader.
            db.execSQL("ALTER TABLE poi ADD COLUMN member INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE edit ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE edit ADD COLUMN lat REAL")
            db.execSQL("ALTER TABLE edit ADD COLUMN lon REAL")
        }
        if (oldVersion < 4) {
            // As far as the app can still tell, an edit was made on what is stored now.
            db.execSQL("ALTER TABLE edit ADD COLUMN base TEXT")
            db.execSQL("UPDATE edit SET base = (SELECT tags FROM poi WHERE poi.key = edit.key)")
        }
        if (oldVersion < 5) {
            createHouseNumbers(db)
            // What is stored came without house numbers. Every area counts as downloaded long
            // ago from now on, so it is fetched again when the user gets there.
            db.execSQL("UPDATE area SET downloaded = 0")
        }
    }

    // ---- downloads -------------------------------------------------------------------------

    /**
     * Replaces everything stored inside [bbox] with [elements] and [numbers], so objects deleted
     * on the server disappear, and remembers the box as downloaded now.
     *
     * Objects with a pending edit are never removed here, even when the download no longer
     * contains them: the edit would be lost without a trace. If such an object really is gone,
     * the upload finds out and reports it.
     */
    fun replaceArea(bbox: BBox, elements: List<OsmElement>, numbers: List<HouseNumber>, now: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val inBox = arrayOf(bbox.south.toString(), bbox.north.toString(), bbox.west.toString(), bbox.east.toString())
            db.delete(
                "poi",
                "lat >= ? AND lat <= ? AND lon >= ? AND lon <= ? AND key NOT IN (SELECT key FROM edit)",
                inBox,
            )
            for (e in elements) db.insertWithOnConflict("poi", null, e.toValues(now), SQLiteDatabase.CONFLICT_REPLACE)
            db.delete("housenumber", "lat >= ? AND lat <= ? AND lon >= ? AND lon <= ?", inBox)
            // A building on the edge of the box has its middle outside it and comes with every
            // download of the box: it replaces itself. There are thousands of numbers in a
            // town, so one statement for all of them.
            db.compileStatement("INSERT OR REPLACE INTO housenumber (key, lat, lon, number) VALUES (?, ?, ?, ?)").use { insert ->
                for (n in numbers) {
                    insert.bindString(1, n.key)
                    insert.bindDouble(2, n.lat)
                    insert.bindDouble(3, n.lon)
                    insert.bindString(4, n.text)
                    insert.executeInsert()
                }
            }
            // Boxes that the new one covers completely are superseded.
            db.delete(
                "area", "west >= ? AND south >= ? AND east <= ? AND north <= ?",
                arrayOf(bbox.west.toString(), bbox.south.toString(), bbox.east.toString(), bbox.north.toString()),
            )
            db.insert("area", null, ContentValues().apply {
                put("west", bbox.west); put("south", bbox.south)
                put("east", bbox.east); put("north", bbox.north)
                put("downloaded", now)
            })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Stores a single, freshly fetched object (after an upload or a conflict). */
    override fun putElement(element: OsmElement, now: Long) {
        writableDatabase.insertWithOnConflict("poi", null, element.toValues(now), SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteElement(key: String) {
        writableDatabase.delete("poi", "key = ?", arrayOf(key))
    }

    /**
     * The id for the next node the user adds: one below the lowest id in use, starting at -1.
     * Ids of uploaded nodes are free again, which is fine: nothing else refers to them.
     */
    fun nextNewId(): Long =
        readableDatabase.rawQuery("SELECT key FROM poi WHERE key LIKE 'n-%'", null).use { c ->
            var lowest = 0L
            while (c.moveToNext()) {
                val id = parseElementKey(c.getString(0))?.second ?: continue
                if (id < lowest) lowest = id
            }
            lowest - 1
        }

    fun areas(): List<DownloadedArea> =
        readableDatabase.rawQuery("SELECT west, south, east, north, downloaded FROM area", null).use { c ->
            val list = ArrayList<DownloadedArea>()
            while (c.moveToNext()) {
                list.add(DownloadedArea(BBox(c.getDouble(0), c.getDouble(1), c.getDouble(2), c.getDouble(3)), c.getLong(4)))
            }
            list
        }

    // ---- reading ---------------------------------------------------------------------------

    /**
     * The stored objects inside the box, each with its pending edit if there is one, but no more
     * than [limit]: those nearest to the position, as the server has them, so that a map which
     * cannot show them all shows what is around its middle. An object the user moved is found
     * by both its positions; the caller decides which one counts.
     */
    fun nearestIn(bbox: BBox, lat: Double, lon: Double, limit: Int): List<Poi> {
        // The numbers are written into the statement: handed over as arguments they would be
        // texts, and a text does not take part in a calculation the way a number does.
        fun inBox(table: String) =
            "${table}lat >= ${bbox.south} AND ${table}lat <= ${bbox.north} " +
                "AND ${table}lon >= ${bbox.west} AND ${table}lon <= ${bbox.east}"
        // The order of Geo.nearness: a degree of longitude is shorter than one of latitude by
        // this factor (squared here).
        val squeeze = Math.cos(Math.toRadians(lat)).let { it * it }
        return readableDatabase.rawQuery(
            // The second half goes through the few pending edits, so the index on poi.lat still serves.
            "$SELECT_POI WHERE (${inBox("p.")}) OR p.key IN (SELECT key FROM edit WHERE ${inBox("")}) " +
                "ORDER BY (p.lat - ($lat)) * (p.lat - ($lat)) + (p.lon - ($lon)) * (p.lon - ($lon)) * $squeeze " +
                "LIMIT $limit",
            null,
        ).use { it.readPois() }
    }

    fun poi(key: String): Poi? =
        readableDatabase.rawQuery("$SELECT_POI WHERE p.key = ?", arrayOf(key)).use { it.readPois().firstOrNull() }

    /** The house numbers inside the box, but no more than [limit]: those nearest to the position. */
    fun houseNumbersIn(bbox: BBox, lat: Double, lon: Double, limit: Int): List<HouseNumber> {
        // As in nearestIn: numbers written into the statement, and the same order.
        val squeeze = Math.cos(Math.toRadians(lat)).let { it * it }
        return readableDatabase.rawQuery(
            "SELECT key, lat, lon, number FROM housenumber " +
                "WHERE lat >= ${bbox.south} AND lat <= ${bbox.north} AND lon >= ${bbox.west} AND lon <= ${bbox.east} " +
                "ORDER BY (lat - ($lat)) * (lat - ($lat)) + (lon - ($lon)) * (lon - ($lon)) * $squeeze " +
                "LIMIT $limit",
            null,
        ).use { c ->
            val list = ArrayList<HouseNumber>()
            while (c.moveToNext()) list.add(HouseNumber(c.getString(0), c.getDouble(1), c.getDouble(2), c.getString(3)))
            list
        }
    }

    /** Objects with a pending edit, oldest edit first. */
    fun editedPois(): List<Poi> =
        readableDatabase.rawQuery(
            "$SELECT_POI INNER JOIN edit e2 ON e2.key = p.key ORDER BY e2.updated", null,
        ).use { it.readPois() }

    fun editCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM edit", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    /** When the pending edit that has waited longest was last changed (epoch ms); null without edits. */
    fun oldestEditAt(): Long? =
        readableDatabase.rawQuery("SELECT MIN(updated) FROM edit", null).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }

    // ---- edits -----------------------------------------------------------------------------

    /** Saves what the user has just done to the object; nothing left to upload removes the edit. */
    fun putEdit(poi: Poi, now: Long) {
        if (!poi.isModified) {
            deleteEdit(poi.key)
            return
        }
        writableDatabase.insertWithOnConflict("edit", null, poi.toEditValues().apply {
            put("key", poi.key)
            put("updated", now)
            put("error", null as String?)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /**
     * Stores another version of the object together with what that made of its pending edit (see
     * [io.github.tbo47.stillthere.core.osm.EditMerge]). The user did nothing, so the edit
     * stays as old as it was and keeps its error. Without a pending edit none is created.
     */
    override fun putMerged(poi: Poi, now: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            putElement(poi.element, now)
            if (poi.isModified) db.update("edit", poi.toEditValues(), "key = ?", arrayOf(poi.key))
            else deleteEdit(poi.key)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Forgets that the object was moved. Its other pending changes stay; with none, the edit goes. */
    override fun dropMove(key: String) {
        val db = writableDatabase
        db.execSQL("UPDATE edit SET lat = NULL, lon = NULL WHERE key = ?", arrayOf(key))
        db.delete("edit", "key = ? AND changes = '{}' AND deleted = 0", arrayOf(key))
    }

    override fun setEditError(key: String, error: String?) {
        writableDatabase.update("edit", ContentValues().apply { put("error", error) }, "key = ?", arrayOf(key))
    }

    override fun deleteEdit(key: String) {
        writableDatabase.delete("edit", "key = ?", arrayOf(key))
    }

    /** Forgets all downloaded data. Objects with a pending edit are kept so the edit survives. */
    fun clearDownloads() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("poi", "key NOT IN (SELECT key FROM edit)", null)
            db.delete("housenumber", null, null)
            db.delete("area", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- row mapping -----------------------------------------------------------------------

    private fun Poi.toEditValues() = ContentValues().apply {
        put("changes", buildJsonObject {
            for ((k, v) in changes) put(k, if (v == null) JsonNull else JsonPrimitive(v))
        }.toString())
        put("deleted", if (deleted) 1 else 0)
        put("lat", moved?.lat)
        put("lon", moved?.lon)
        put("base", tagsJson(base))
    }

    private fun tagsJson(tags: Map<String, String>): String =
        JsonObject(tags.mapValues { JsonPrimitive(it.value) }).toString()

    private fun OsmElement.toValues(now: Long) = ContentValues().apply {
        put("key", key)
        put("version", version)
        put("lat", lat)
        put("lon", lon)
        put("tags", tagsJson(tags))
        put("nodes", nodeRefs.joinToString(","))
        put("members", if (members.isEmpty()) "" else buildJsonArray {
            for (m in members) add(buildJsonArray {
                add(JsonPrimitive(m.type.apiName)); add(JsonPrimitive(m.ref)); add(JsonPrimitive(m.role))
            })
        }.toString())
        put("timestamp", timestamp)
        put("downloaded", now)
        put("member", if (isMember) 1 else 0)
    }

    private fun Cursor.readPois(): List<Poi> {
        val list = ArrayList<Poi>()
        while (moveToNext()) {
            val (type, id) = parseElementKey(getString(0)) ?: continue
            val element = OsmElement(
                type = type,
                id = id,
                version = getInt(1),
                lat = getDouble(2),
                lon = getDouble(3),
                tags = parseTags(getString(4)),
                nodeRefs = getString(5).split(',').mapNotNull { it.toLongOrNull() },
                members = parseMembers(getString(6)),
                timestamp = getString(7),
                isMember = getInt(10) != 0,
            )
            val changes = if (isNull(8)) emptyMap() else parseChanges(getString(8))
            // Columns 11 to 14 are null when the object has no edit row at all.
            val moved = if (isNull(12) || isNull(13)) null else LatLon(getDouble(12), getDouble(13))
            val base = if (isNull(14)) element.tags else parseTags(getString(14))
            list.add(
                Poi(element, changes, if (isNull(9)) null else getString(9), deleted = getInt(11) != 0, moved = moved, base = base)
            )
        }
        return list
    }

    private fun parseTags(json: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for ((k, v) in Json.parseToJsonElement(json).jsonObject) result[k] = v.jsonPrimitive.content
        return result
    }

    private fun parseChanges(json: String): Map<String, String?> {
        val result = LinkedHashMap<String, String?>()
        for ((k, v) in Json.parseToJsonElement(json).jsonObject) {
            result[k] = if (v is JsonNull) null else v.jsonPrimitive.content
        }
        return result
    }

    private fun parseMembers(json: String): List<OsmMember> {
        if (json.isEmpty()) return emptyList()
        return Json.parseToJsonElement(json).jsonArray.mapNotNull { m ->
            val parts = m.jsonArray
            val type = OsmType.fromApiName(parts[0].jsonPrimitive.content) ?: return@mapNotNull null
            OsmMember(type, parts[1].jsonPrimitive.long, parts[2].jsonPrimitive.content)
        }
    }

    private companion object {
        const val SELECT_POI =
            "SELECT p.key, p.version, p.lat, p.lon, p.tags, p.nodes, p.members, p.timestamp, e.changes, e.error, " +
                "p.member, e.deleted, e.lat, e.lon, e.base " +
                "FROM poi p LEFT JOIN edit e ON e.key = p.key"
    }
}
