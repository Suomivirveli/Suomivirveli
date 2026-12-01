// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import fi.suomivirveli.tuotto.VixAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VixAlertsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val nm get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val day = LocalDate.of(2026, 12, 1)

    @Test fun screamingBuyNotification() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        VixAlerts.resetState(app)
        VixAlerts.setEnabled(app, screaming = true, buy = false)

        assertNull(VixAlerts.check(app, 35.0, day))                  // OSTA-hälytys pois päältä
        assertEquals(0, nm.allNotifications.size)

        assertEquals(VixAlert.Level.SCREAMING, VixAlerts.check(app, 55.0, day))
        assertEquals(1, nm.allNotifications.size)
        val n = nm.allNotifications.first()
        val title = shadowOf(n).contentTitle.toString()
        assertTrue(title, title.contains("HUUTAVA OSTA"))
        assertTrue(shadowOf(n).contentText.toString().contains("55,0"))

        assertNull(VixAlerts.check(app, 57.0, day))                  // sama päivä: ei uutta
        assertEquals(VixAlert.Level.SCREAMING, VixAlerts.check(app, 52.0, day.plusDays(1))) // seuraava päivä: muistutus

        assertNull(VixAlerts.check(app, 20.0, day.plusDays(1)))      // lasku nollaa tilan
        assertEquals(VixAlert.Level.SCREAMING, VixAlerts.check(app, 51.0, day.plusDays(1))) // uusi nousu heti
    }

    @Test fun buyAlertWhenEnabled() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        VixAlerts.resetState(app)
        VixAlerts.setEnabled(app, screaming = true, buy = true)
        assertEquals(VixAlert.Level.BUY, VixAlerts.check(app, 31.0, day))
        assertEquals(VixAlert.Level.SCREAMING, VixAlerts.check(app, 50.5, day)) // nousu 30 -> 50 heti
    }

    @Test fun noPermissionNoCrash() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        VixAlerts.resetState(app)
        VixAlerts.setEnabled(app, screaming = true, buy = false)
        VixAlerts.check(app, 60.0, day)
        assertEquals(0, nm.allNotifications.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackgroundPermissionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun requestsIgnoreBatteryOptimizations() {
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        shadowOf(pm).setIgnoringBatteryOptimizations(app.packageName, false)
        VixAlerts.setEnabled(app, screaming = true, buy = false)
        assertTrue(!VixAlerts.backgroundAllowed(app))
        assertTrue(VixAlerts.shouldAutoAskBackground(app))

        VixAlerts.requestBackground(app)
        val started = shadowOf(app).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, started.action)
        assertEquals("package:" + app.packageName, started.dataString)

        VixAlerts.markBackgroundAsked(app)
        assertTrue(!VixAlerts.shouldAutoAskBackground(app))       // kysytään automaattisesti vain kerran

        shadowOf(pm).setIgnoringBatteryOptimizations(app.packageName, true)
        assertTrue(VixAlerts.backgroundAllowed(app))
    }
}
