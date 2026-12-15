package io.github.tbo47.stillthere.core.osm

/**
 * When the app fetches the data of a place without being asked: whenever the place the list is
 * built around has none, or only data that has grown old. Without limits that would mean a request to the OpenStreetMap API for
 * every stop of a finger dragging the map across a country, and again and again where a request
 * fails, so:
 *
 * - while the map follows the device, only once there is a position: the user is standing
 *   there. A map that merely shows where the app was used last is not a reason;
 * - while the user moves the map by hand, only when zoomed in to [MIN_ZOOM] or closer. Further
 *   out they are finding their way, not looking at shops;
 * - not where a download has just failed, or where the user has just removed the data
 *   ([HOLD_RADIUS_M] around that spot). There the user decides, with the "download" button;
 * - not before an OpenStreetMap account is connected: until then the app shows its login
 *   screen and nothing else;
 * - not while a POI is open in the editor: the data is not replaced under it. The download
 *   comes when the editor closes, if it is still wanted then.
 */
object AutoDownload {
    /** A screen of a phone shows about 1.5 km at this zoom, a little more than one download. */
    const val MIN_ZOOM = 15.0

    /** How far from a failed download (or removed data) the next automatic one may start. */
    const val HOLD_RADIUS_M = 200.0

    /**
     * @param needed   no downloaded data covers [center], or none that is fresh
     * @param busy     a download or an upload is running
     * @param ready    the user is looking at the map: past the login screen, no editor open
     * @param tracking the map follows the device
     * @param hasFix   the device's position is known
     * @param zoom     of the map
     * @param heldAt   where the last download failed or data was removed, if that happened
     */
    fun wanted(
        needed: Boolean,
        busy: Boolean,
        ready: Boolean,
        tracking: Boolean,
        hasFix: Boolean,
        zoom: Double,
        center: LatLon,
        heldAt: LatLon?,
    ): Boolean {
        if (!needed || busy || !ready) return false
        if (if (tracking) !hasFix else zoom < MIN_ZOOM) return false
        return heldAt == null || Geo.distanceMeters(heldAt, center) >= HOLD_RADIUS_M
    }
}
