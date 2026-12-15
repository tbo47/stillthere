package io.github.tbo47.stillthere.data.survey

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.tbo47.stillthere.core.survey.Position
import io.github.tbo47.stillthere.core.survey.Report
import io.github.tbo47.stillthere.core.survey.ReportJson
import io.github.tbo47.stillthere.core.survey.WifiSeen
import java.time.LocalDate

/**
 * The scans that wait to be sent, in a database of their own (`survey.db`, version 2), apart
 * from the POIs: nothing in it is needed for longer than until the next upload, or the end of
 * the day. All calls block; use them from a background thread.
 *
 * ```
 * report (id INTEGER PRIMARY KEY AUTOINCREMENT,
 *         kind TEXT,                -- 'cell' or 'wifi'
 *         time INTEGER,             -- when the scan was read, ms since 1970
 *         lat REAL, lon REAL,
 *         accuracy REAL,            -- metres
 *         altitude REAL, speed REAL, heading REAL,   -- NULL when the fix did not have them
 *         age INTEGER,              -- how old the fix was when the scan was read, ms
 *         items TEXT,               -- JSON array of the cells or access points, see ReportJson
 *         beacondb INTEGER,         -- 1 when BeaconDB has it
 *         opencellid INTEGER)       -- 1 when OpenCelliD has it
 * wifi_today (mac TEXT PRIMARY KEY, -- an access point recorded today, without where or when
 *             day TEXT)             -- the day in the phone's time zone, 2026-12-15
 * ```
 *
 * A row is deleted as soon as every database that is to get it has it. At most [MAX_WAITING]
 * rows are kept: beyond that the oldest go, sent or not. Since sent scans are gone, the networks
 * of the day are counted in a table of their own ([wifiSeenOn]).
 */
class SurveyStore(context: Context) : SQLiteOpenHelper(context, "survey.db", null, 2), ReportStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE report (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                time INTEGER NOT NULL,
                lat REAL NOT NULL,
                lon REAL NOT NULL,
                accuracy REAL NOT NULL,
                altitude REAL,
                speed REAL,
                heading REAL,
                age INTEGER NOT NULL DEFAULT 0,
                items TEXT NOT NULL,
                beacondb INTEGER NOT NULL DEFAULT 0,
                opencellid INTEGER NOT NULL DEFAULT 0)"""
        )
        createWifiToday(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createWifiToday(db)
    }

    private fun createWifiToday(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE wifi_today (mac TEXT PRIMARY KEY, day TEXT NOT NULL)")
    }

    /** Stores a scan and makes room for it if the queue is full. */
    fun add(report: Report) {
        val p = report.position
        val values = ContentValues().apply {
            put("kind", if (report.isCells) KIND_CELL else KIND_WIFI)
            put("time", report.timeMs)
            put("lat", p.lat)
            put("lon", p.lon)
            put("accuracy", p.accuracyM)
            p.altitudeM?.let { put("altitude", it) }
            p.speedMps?.let { put("speed", it) }
            p.headingDeg?.let { put("heading", it) }
            put("age", p.ageMs)
            put("items", if (report.isCells) ReportJson.cells(report.cells) else ReportJson.wifi(report.wifi))
        }
        val db = writableDatabase
        db.insert("report", null, values)
        db.execSQL(
            "DELETE FROM report WHERE id <= (SELECT id FROM report ORDER BY id DESC LIMIT 1 OFFSET ?)",
            arrayOf<Any>(MAX_WAITING),
        )
    }

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM report", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    /**
     * Notes the access points of a scan as seen on [day] and returns how many different ones
     * that day has so far. Those of any other day are forgotten, which is what starts the count
     * again at midnight; without [wifi] that and the counting is all it does.
     */
    fun wifiSeenOn(day: LocalDate, wifi: List<WifiSeen> = emptyList()): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("wifi_today", "day <> ?", arrayOf(day.toString()))
            for (point in wifi) {
                db.execSQL("INSERT OR IGNORE INTO wifi_today (mac, day) VALUES (?, ?)", arrayOf(point.mac, day.toString()))
            }
            val count = DatabaseUtils.queryNumEntries(db, "wifi_today").toInt()
            db.setTransactionSuccessful()
            return count
        } finally {
            db.endTransaction()
        }
    }

    fun clear() {
        writableDatabase.delete("report", null, null)
    }

    override fun waiting(target: Target, limit: Int): List<Report> {
        val where = when (target) {
            Target.BEACONDB -> "beacondb = 0"
            // OpenCelliD is a database of cell towers only.
            Target.OPENCELLID -> "opencellid = 0 AND kind = '$KIND_CELL'"
        }
        return readableDatabase.rawQuery(
            "SELECT id, kind, time, lat, lon, accuracy, altitude, speed, heading, age, items FROM report " +
                "WHERE $where ORDER BY id LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            val result = ArrayList<Report>(c.count)
            while (c.moveToNext()) result.add(report(c))
            result
        }
    }

    override fun markSent(target: Target, ids: List<Long>) {
        if (ids.isEmpty()) return
        val column = if (target == Target.BEACONDB) "beacondb" else "opencellid"
        writableDatabase.execSQL("UPDATE report SET $column = 1 WHERE id IN (${ids.joinToString(",")})")
    }

    override fun deleteDone(openCellId: Boolean): Int = writableDatabase.delete(
        "report",
        if (openCellId) "beacondb = 1 AND (kind = '$KIND_WIFI' OR opencellid = 1)" else "beacondb = 1",
        null,
    )

    private fun report(c: Cursor): Report {
        val cells = c.getString(1) == KIND_CELL
        val items = c.getString(10)
        return Report(
            id = c.getLong(0),
            timeMs = c.getLong(2),
            position = Position(
                lat = c.getDouble(3),
                lon = c.getDouble(4),
                accuracyM = c.getFloat(5),
                altitudeM = if (c.isNull(6)) null else c.getDouble(6),
                speedMps = if (c.isNull(7)) null else c.getFloat(7),
                headingDeg = if (c.isNull(8)) null else c.getFloat(8),
                ageMs = c.getLong(9),
            ),
            cells = if (cells) ReportJson.parseCells(items) else emptyList(),
            wifi = if (cells) emptyList() else ReportJson.parseWifi(items),
        )
    }

    companion object {
        /**
         * A scan with thirty access points takes about 2 kB, so this is 40 MB at the very most,
         * and some forty hours of walking: with "Wi-Fi only" scans can wait for days.
         */
        const val MAX_WAITING = 20_000

        private const val KIND_CELL = "cell"
        private const val KIND_WIFI = "wifi"
    }
}
