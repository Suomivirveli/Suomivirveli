// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals

class VixIntervalTest {
    @Test fun intervalTightensNearLimits() {
        // vain HUUTAVA OSTA (50) päällä (oletus)
        assertEquals(60, VixAlert.nextCheckMinutes(18.0, buyEnabled = false, screamingEnabled = true))
        assertEquals(15, VixAlert.nextCheckMinutes(26.0, false, true))      // VIX ≥ 25
        assertEquals(15, VixAlert.nextCheckMinutes(42.0, false, true))      // alle 10 rajasta
        assertEquals(5, VixAlert.nextCheckMinutes(47.5, false, true))       // lähellä 50
        assertEquals(15, VixAlert.nextCheckMinutes(55.0, false, true))      // yli rajan (kohonnut)
        // OSTA (30) päällä
        assertEquals(15, VixAlert.nextCheckMinutes(22.0, true, true))       // alle 10 pistettä 30:stä
        assertEquals(5, VixAlert.nextCheckMinutes(27.0, true, true))        // lähellä 30
        assertEquals(15, VixAlert.nextCheckMinutes(35.0, true, true))       // 30 ylitetty, 50 kaukana
        assertEquals(60, VixAlert.nextCheckMinutes(15.0, true, true))
        // hälytykset pois / ei dataa
        assertEquals(60, VixAlert.nextCheckMinutes(48.0, false, false))
        assertEquals(15, VixAlert.nextCheckMinutes(null, false, true))
    }
}
