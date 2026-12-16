// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import fi.suomivirveli.tuotto.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Maailmanhaun tulos: salkussa oleva löytö näytetään ja merkitään; tyhjä tulos selitetään. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h2600dp-night-xhdpi")
class WorldResultScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun a(name: String, sym: String, total: Double): Analysis {
        val f = Fundamentals(sym, price = 10.0, currency = "EUR", forwardPe = 9.0, dividendYield = 0.05, returnOnEquity = 0.18, priceToBook = 1.5)
        val b = ReturnModel.analyze(Holding(sym, name, sym), f)
        return b.copy(expected = b.expected.copy(total = total))
    }

    @Test fun ownedAndEmpty() {
        val list = listOf(a("Olvi", "OLVAS.HE", 0.214), a("Holmen", "HOLM-B.ST", 0.148))
        val found = ScreenState(results = list, finishedAt = "16.12.2026 15:00",
            result = ScreenResult(list, list.mapIndexed { i, x -> Ranked(i + 1, x) }, 900, 400, 270, 270, 7, false, emptyList()))
        val empty = ScreenState(finishedAt = "16.12.2026 15:05",
            result = ScreenResult(emptyList(), emptyList(), 900, 400, 270, 270, 0, false, emptyList()))
        rule.setContent {
            TuottoTheme {
                Column(Modifier.background(MaterialTheme.colorScheme.background).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorldScreenCard(found, onRun = {}, onCancel = {}, onOpen = {}, owned = setOf("OLVAS.HE"))
                    WorldScreenCard(empty, onRun = {}, onCancel = {}, onOpen = {})
                    WorldScreenCard(ScreenState(settings = ScreenSettings(regions = setOf("fi"), bestMode = true)), onRun = {}, onCancel = {}, onOpen = {})
                }
            }
        }
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithText("📁 Salkussa").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("Ei löytynyt yhtään yhtiötä", substring = true).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("Etsi parhaat 5").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("Koko maailma", substring = true).fetchSemanticsNodes().size)
        val dir = System.getProperty("screenshotDir") ?: return
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
        }
        File(dir).mkdirs()
        File(dir, "world_result.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
