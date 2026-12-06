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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VixScheduleTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun nextCheckIsEnqueuedWithAdaptiveInterval() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val wm = androidx.work.WorkManager.getInstance(app)
        VixAlerts.setEnabled(app, screaming = true, buy = true)

        assertEquals(5, VixAlerts.scheduleNext(app, 28.0))              // lähellä OSTA-rajaa
        val infos = wm.getWorkInfosForUniqueWork("vix_alert_next").get()
        assertEquals(1, infos.size)
        assertEquals(androidx.work.WorkInfo.State.ENQUEUED, infos[0].state)
        assertEquals(5 * 60_000L, infos[0].initialDelayMillis)
        assertEquals(5, VixAlerts.currentIntervalMinutes(app))

        assertEquals(60, VixAlerts.scheduleNext(app, 14.0))             // rauhallinen -> korvataan 60 min ketjulla
        val again = wm.getWorkInfosForUniqueWork("vix_alert_next").get().filter { it.state == androidx.work.WorkInfo.State.ENQUEUED }
        assertEquals(1, again.size)
        assertEquals(60 * 60_000L, again[0].initialDelayMillis)

        // varmistustarkistus (tunnin välein) on myös ajastettu
        VixAlerts.schedule(app)
        assertTrue(wm.getWorkInfosForUniqueWork("vix_alert_check").get().any { it.state == androidx.work.WorkInfo.State.ENQUEUED })

        VixAlerts.setEnabled(app, screaming = false, buy = false)      // hälytykset pois -> molemmat peruttu
        assertTrue(wm.getWorkInfosForUniqueWork("vix_alert_next").get().none { it.state == androidx.work.WorkInfo.State.ENQUEUED })
    }
}
