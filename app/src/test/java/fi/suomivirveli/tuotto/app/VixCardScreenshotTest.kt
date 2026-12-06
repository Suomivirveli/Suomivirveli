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
import androidx.compose.ui.unit.dp
import fi.suomivirveli.tuotto.ReturnModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.sin

/** VIX-kortti synteettisillä lukemilla 35 (OSTA) ja 55 (HUUTAVA OSTA). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1500dp-night-xhdpi")
class VixCardScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun buyZones() {
        val dir = System.getProperty("screenshotDir") ?: return
        if (System.getProperty("screenshot") != "true") return
        val hist = List(250) { 17.0 + 3 * sin(it / 9.0) }
        val v35 = ReturnModel.vixInfo(hist + 35.0, 35.0, 28.0)
        val v55 = ReturnModel.vixInfo(hist + 55.0, 55.0, 41.0)
        rule.setContent {
            TuottoTheme {
                Column(Modifier.background(MaterialTheme.colorScheme.background).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HelsinkiVolCard(fi.suomivirveli.tuotto.MarketVolatility.of(
                        List(300) { 6000.0 * kotlin.math.exp(0.008 * kotlin.math.sin(it / 2.0) + it * 0.0002) })!!)
                    VixBuyBanner(v55)
                    VixCard(v55, null, alertScreaming = true, alertBuy = false, backgroundAllowed = false)
                    KeyFiguresRow(fi.suomivirveli.tuotto.KeyFigures(0.043, 1.77, 0.15, true, 10.6))
                }
            }
        }
        rule.waitForIdle()
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
        }
        File(dir).mkdirs()
        File(dir, "vix_zones.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
