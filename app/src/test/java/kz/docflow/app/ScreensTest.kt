package kz.docflow.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Проходит по настройкам, как пользователь, и сохраняет снимки экранов в build/screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w393dp-h873dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun shot(n: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(Canvas(b)) }
        File("build/screens").mkdirs(); File("build/screens/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun changesColourAndTheme() {
        shot("home")
        rule.onNodeWithText("Настройки").performClick(); shot("settings")
        rule.onNodeWithText("Бирюзовый").performClick(); rule.onNodeWithText("Тёмная").performClick(); shot("settings-dark")
        Look(ApplicationProvider.getApplicationContext<Application>()).run { assertEquals(Tint.TEAL, tint); assertEquals(Night.ON, night) }
        rule.onNodeWithText("Главная").performClick(); shot("home-dark")
    }
}
