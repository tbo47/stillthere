package io.github.tbo47.stillthere.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GpsNeedTest {
    @Test
    fun onlyThePrecisePositionOnAPhoneWithItsLocationOnLetsTheAppOpen() {
        assertNull(GpsNeed.of(fine = true, coarse = true, on = true))
        assertEquals(GpsNeed.SWITCH, GpsNeed.of(fine = true, coarse = true, on = false))
        assertEquals(GpsNeed.PRECISE, GpsNeed.of(fine = false, coarse = true, on = true))
        assertEquals(GpsNeed.PERMISSION, GpsNeed.of(fine = false, coarse = false, on = true))
    }

    @Test
    fun thePermissionComesBeforeTheSwitch() {
        assertEquals(GpsNeed.PERMISSION, GpsNeed.of(fine = false, coarse = false, on = false))
        assertEquals(GpsNeed.PRECISE, GpsNeed.of(fine = false, coarse = true, on = false))
    }
}
