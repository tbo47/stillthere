package io.github.tbo47.stillthere.core.osm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDownloadTest {

    private val here = LatLon(48.8579, 2.3530)

    private fun wanted(
        needed: Boolean = true,
        busy: Boolean = false,
        ready: Boolean = true,
        tracking: Boolean = true,
        hasFix: Boolean = true,
        zoom: Double = 17.0,
        heldAt: LatLon? = null,
    ) = AutoDownload.wanted(needed, busy, ready, tracking, hasFix, zoom, here, heldAt)

    @Test
    fun aPlaceWithoutFreshDataIsDownloadedWhereTheUserStands() {
        assertTrue(wanted())
        assertFalse(wanted(needed = false))
    }

    @Test
    fun notWhileSomethingElseIsRunningOrBeforeLogin() {
        assertFalse(wanted(busy = true))
        assertFalse(wanted(ready = false))
    }

    @Test
    fun whileFollowingTheDeviceItTakesAPositionAndNoParticularZoom() {
        // Before the first fix the map only shows where the app was used last time.
        assertFalse(wanted(hasFix = false))
        assertTrue(wanted(zoom = 12.0))
    }

    @Test
    fun whileBrowsingItTakesAZoomAndNoPosition() {
        assertTrue(wanted(tracking = false, hasFix = false, zoom = 15.0))
        assertTrue(wanted(tracking = false, zoom = 18.0))
        assertFalse(wanted(tracking = false, zoom = 14.9))
        assertFalse(wanted(tracking = false, hasFix = true, zoom = 12.0))
    }

    @Test
    fun notAgainWhereADownloadFailedUntilTheUserHasMovedOn() {
        assertFalse(wanted(heldAt = here))
        // About 150 m and 220 m further north.
        assertFalse(wanted(heldAt = LatLon(48.85925, 2.3530)))
        assertTrue(wanted(heldAt = LatLon(48.85988, 2.3530)))
    }
}
