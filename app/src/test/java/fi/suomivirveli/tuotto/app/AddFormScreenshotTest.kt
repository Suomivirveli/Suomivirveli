package fi.suomivirveli.tuotto.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import android.app.Application

/** Lisäyslomake ilman dialogia: haku nimellä -> tulokset -> lisäys salkkuun. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-night-xhdpi")
class AddFormScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun searchAndAdd() {
        if (System.getProperty("screenshot") != "true") return
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent {
            TuottoTheme {
                Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                    AddCompanyForm(vm, emptySet()) {}
                }
            }
        }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Wärtsilä")
        rule.waitUntil(timeoutMillis = 120_000) { rule.onAllNodesWithText("Inderes ✓", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(500)
        lateinit var bmp: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
        }
        val dir = File(System.getProperty("screenshotDir")!!).apply { mkdirs() }
        File(dir, "add.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Itse lisäys (CompanyResolver.toHolding) on todennettu ytimen live-testissä.
    }
}
