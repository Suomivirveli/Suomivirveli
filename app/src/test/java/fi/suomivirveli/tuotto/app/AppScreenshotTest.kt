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

    @Test fun worldScreener() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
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
