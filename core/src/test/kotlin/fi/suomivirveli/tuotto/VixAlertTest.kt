// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import fi.suomivirveli.tuotto.VixAlert.Level
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VixAlertTest {
    private val d = LocalDate.of(2026, 12, 1)

    @Test fun screamingDefaultOnly() {
        assertNull(VixAlert.decide(35.0, Level.NONE, null, d, buyEnabled = false, screamingEnabled = true))
        assertEquals(Level.SCREAMING, VixAlert.decide(52.0, Level.NONE, null, d, false, true))
    }

    @Test fun escalationAndDailyReminder() {
        assertEquals(Level.BUY, VixAlert.decide(31.0, Level.NONE, null, d, true, true))
        assertNull(VixAlert.decide(33.0, Level.BUY, d, d, true, true))                 // sama päivä, sama taso
        assertEquals(Level.BUY, VixAlert.decide(33.0, Level.BUY, d, d.plusDays(1), true, true)) // seuraava päivä
        assertEquals(Level.SCREAMING, VixAlert.decide(55.0, Level.BUY, d, d, true, true))      // nousu heti
        assertNull(VixAlert.decide(45.0, Level.SCREAMING, d, d, true, true))           // lasku 50 -> 45 ei hälytä
    }

    @Test fun belowThresholds() {
        assertNull(VixAlert.decide(25.0, Level.NONE, null, d, true, true))
        assertEquals(Level.NONE, VixAlert.effective(25.0, true, true))
        assertEquals(Level.BUY, VixAlert.effective(60.0, buyEnabled = true, screamingEnabled = false))
    }
}
