package fi.suomivirveli.tuotto.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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

/** Ruutukaappaukset dialogeista (ajetaan vain -Pscreenshot=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h2400dp-night-xhdpi")
class DialogScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun enabled() = System.getProperty("screenshot") == "true"

    /** Piirtää ylimmän ikkunan (dialogin). */
    private fun saveTopWindow(name: String, waitIdle: Boolean = true) {
        if (waitIdle) rule.waitForIdle()
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val wmg = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
            val f = wmg.javaClass.getDeclaredField("mViews").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val v = (f.get(wmg) as List<View>).last()
            bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
        }
        val dir = File(System.getProperty("screenshotDir")!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }


    @Test fun disclaimer() {
        if (!enabled()) return
        rule.waitForIdle()
        if (rule.onAllNodesWithText("Ymmärrän ja hyväksyn").fetchSemanticsNodes().isNotEmpty()) {
            saveTopWindow("disclaimer")          // ensimmäinen käynnistys
            rule.acceptDisclaimer()
        rule.addExamplesIfEmpty()
        }
        // Hyväksynnän jälkeen sovellus on käytettävissä eikä ikkuna palaa
        check(rule.onAllNodesWithText("Ymmärrän ja hyväksyn").fetchSemanticsNodes().isEmpty())
        check(rule.onAllNodesWithText("Tuotto-odotukset").fetchSemanticsNodes().isNotEmpty())
        // (Asetukset-ikkunan kautta avaamista ei voi testata Robolectricissa: tekstikenttä dialogissa jumittaa testikehyksen.)
    }

    @Test fun detailDialog() {
        if (!enabled()) return
        rule.acceptDisclaimer()
        rule.addExamplesIfEmpty()
        try {
            rule.waitUntil(timeoutMillis = 180_000) { rule.onAllNodesWithText("odotus / vuosi").fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            val texts = rule.onAllNodes(androidx.compose.ui.test.hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                .mapNotNull { it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString { t -> t.text } }
            println("DEBUG TEXTS: " + texts.take(60))
            saveTopWindow("debug", waitIdle = false)
            throw e
        }
        rule.onAllNodesWithText("odotus / vuosi").onFirst().performClick()
        rule.waitUntil(timeoutMillis = 10_000) { rule.onAllNodesWithText("Yhteenveto").fetchSemanticsNodes().isNotEmpty() }
        saveTopWindow("detail")
    }

}
