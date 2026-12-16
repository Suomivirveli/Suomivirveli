package fi.suomivirveli.tuotto.app

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
        rule.addExamplesIfEmpty()
        rule.waitUntil(timeoutMillis = 90_000) { rule.onAllNodesWithText("Tuotto-odotukset").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("Tankkauspisteet", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // Yhtiökortit (ennusteet) näkyvät, eikä yksikään jää tilaan "odottaa päivitystä"
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("odotus / vuosi", substring = true).fetchSemanticsNodes().size >= 5 }
        rule.waitUntil(timeoutMillis = 60_000) { rule.onAllNodesWithText("odottaa päivitystä", substring = true).fetchSemanticsNodes().isEmpty() &&
            rule.onAllNodesWithText("haetaan ennusteita", substring = true).fetchSemanticsNodes().isEmpty() }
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
        rule.addExamplesIfEmpty()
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
        rule.addExamplesIfEmpty()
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

    @Test fun figureLimits() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.addExamplesIfEmpty()
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("Tankkauspisteet", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Hakuasetukset ▾").performClick()
        rule.onNodeWithText("Tyhjennä").performClick()
        rule.onNodeWithText("Suomi").performClick()
        rule.onNodeWithText("Kaikki yli 50 M$").performClick()
        rule.onNodeWithText("Osinko ≥ %").performTextInput("4")
        rule.onNodeWithText("ROE ≥ %").performTextInput("12")
        rule.onNodeWithText("P/E ≤").performTextInput("15")
        rule.onNodeWithText("P/B ≤").performTextInput("3")
        rule.onNodeWithText("Tuotto-odotus ≥ %").performTextInput("10")
        rule.onNodeWithText("Velkaantumisaste ≤ %").performTextInput("80")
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
        shot("limits_settings.png", 5200)
        // Rajat näkyvät hakurivillä (itse haku testataan LiveLimitCheckissä)
        rule.onNodeWithText("osinko ≥ 4,0 %", substring = true).assertExists()
        rule.onNodeWithText("P/E ≤ 15,0", substring = true).assertExists()
        rule.onNodeWithText("velkaantumisaste ≤ 80 %", substring = true).assertExists()
    }

    @Test fun sortModes() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.addExamplesIfEmpty()
        rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("odotus / vuosi").fetchSemanticsNodes().size >= 3 }
        rule.onNodeWithText("Matalin P/E").performClick()
        rule.waitForIdle()
        // P/E-selitteet nousevassa järjestyksessä
        val pes = rule.onAllNodesWithText("▲ P/E", substring = true, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { n ->
            n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }
                ?.map { it.text }?.firstOrNull { it.startsWith("▲ P/E") }
                ?.removePrefix("▲ P/E ")?.replace(',', '.')?.toDoubleOrNull()
        }
        println("SORTED PE: $pes")
        check(pes.size >= 3 && pes == pes.sorted()) { "P/E ei nousevassa järjestyksessä: $pes" }
        rule.onNodeWithText("Yhdistelmä (kaikki 4)").performClick()
        rule.waitForIdle()
        check(rule.onAllNodesWithText("Yhdistelmäsija", substring = true).fetchSemanticsNodes().isNotEmpty())
        check(rule.onAllNodesWithText("odotus / vuosi").fetchSemanticsNodes().isNotEmpty()) // tuotto-odotus näkyy yhä
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, minOf(v.height, 4200), Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
        }
        File(dir).mkdirs()
        File(dir, "sorted.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun worldScreener() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        rule.acceptDisclaimer()
        rule.addExamplesIfEmpty()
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
