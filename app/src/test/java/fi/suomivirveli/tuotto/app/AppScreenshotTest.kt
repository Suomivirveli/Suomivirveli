package fi.suomivirveli.tuotto.app

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Käynnistää oikean MainActivityn (Robolectric) ja tallentaa ruutukaappauksen.
 * Hakee datan verkosta, joten ajetaan vain: ./gradlew :app:testDebugUnitTest -Pscreenshot=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h5200dp-night-xhdpi")
class AppScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun mainScreen() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.waitUntil(timeoutMillis = 90_000) { rule.onAllNodesWithText("Tuotto-odotukset").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("Tankkauspisteet", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
        }
        File(dir).mkdirs()
        File(dir, "main.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun hideWarned() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("Piilota ⚠", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(timeoutMillis = 60_000) { rule.onAllNodesWithText("Valmet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Piilota ⚠", substring = true).performClick()
        rule.waitForIdle()
        check(rule.onAllNodesWithText("Valmet").fetchSemanticsNodes().isEmpty()) { "Valmet (varoitus) ei piiloutunut" }
        check(rule.onAllNodesWithText("Kalmar").fetchSemanticsNodes().isNotEmpty()) { "Kalmar (ei varoitusta) katosi" }
        check(rule.onAllNodesWithText("Näytä ⚠", substring = true).fetchSemanticsNodes().isNotEmpty())
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, minOf(v.height, 3400), Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
        }
        File(dir, "hidden.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // takaisin näkyviin
        rule.onNodeWithText("Näytä ⚠", substring = true).performClick()
        rule.waitForIdle()
        check(rule.onAllNodesWithText("Valmet").fetchSemanticsNodes().isNotEmpty()) { "Valmet ei palannut" }
    }

    @Test fun screenSettingsSmallCaps() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("Tankkauspisteet", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Hakuasetukset ▾").performClick()
        rule.onNodeWithText("Tyhjennä").performClick()
        rule.onNodeWithText("Suomi").performClick()
        rule.onNodeWithText("Pienet+keski 50 M–10 mrd$").performClick()
        rule.onNodeWithText("vähintään 1").performClick()
        rule.waitForIdle()
        fun shot(name: String, h: Int) {
            lateinit var bmp: Bitmap
            rule.runOnUiThread {
                val v = rule.activity.window.decorView
                bmp = Bitmap.createBitmap(v.width, minOf(v.height, h), Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(bmp))
            }
            File(dir).mkdirs()
            File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        shot("settings.png", 3600)
        rule.onNodeWithText("Hakuasetukset ▴").performClick()
        rule.onNodeWithText("Etsi 4 parasta").performClick()
        rule.waitUntil(timeoutMillis = 400_000) { rule.onAllNodesWithText("Hae uudelleen").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        shot("smallcaps.png", 2400)
    }

    @Test fun worldScreener() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("Tankkauspisteet", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Etsi 4 parasta").performClick()
        rule.waitUntil(timeoutMillis = 240_000) { rule.onAllNodesWithText("Hae uudelleen").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, minOf(v.height, 1700), Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
        }
        File(dir).mkdirs()
        File(dir, "world.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
