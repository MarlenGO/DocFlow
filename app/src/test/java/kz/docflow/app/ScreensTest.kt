package kz.docflow.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun filtersSortsRenamesAndPicksForMerge() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val media = File(android.os.Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents").apply { mkdirs() }
        val down = File(android.os.Environment.getExternalStorageDirectory(), "Download/Telegram").apply { mkdirs() }
        val day = 86_400_000L; val now = System.currentTimeMillis()
        listOf(File(media, "Договор аренды.docx") to 0, File(media, "Прайс декабрь.xlsx") to 1, File(media, "Счёт на оплату.pdf") to 9, File(down, "Билет.pdf") to 3, File(down, "Презентация.pptx") to 5)
            .forEach { (f, d) -> f.writeText(f.name); f.setLastModified(now - d * day) }
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        rule.onNodeWithText("Файлы").performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithText("Билет").fetchSemanticsNodes().isNotEmpty() }; shot("files")
        rule.onNodeWithText("WhatsApp").performClick(); rule.onNodeWithText("Билет").assertDoesNotExist(); shot("files-whatsapp")
        fun y(t: String) = rule.onNodeWithText(t).fetchSemanticsNode().positionInRoot.y
        assert(y("Договор аренды") < y("Прайс декабрь") && y("Прайс декабрь") < y("Счёт на оплату"))
        rule.onNodeWithText("Сначала новые").performClick(); rule.waitForIdle()
        assert(y("Договор аренды") > y("Счёт на оплату"))
        rule.onNodeWithText("Инструменты").performClick(); rule.onNodeWithText("Объединить PDF").performScrollTo().performClick()
        rule.onNodeWithText("Счёт на оплату").performClick(); rule.onNodeWithText("Билет").performClick()
        rule.onNodeWithText("Объединить файлы: 2").assertIsEnabled(); shot("merge")
    }

    /** Крупный шрифт телефона: подписи внизу должны остаться в одну строку. */
    @Test fun bigFontKeepsTabsInOneLine() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.5f); rule.activityRule.scenario.recreate()
        fun tall(t: String) = rule.onNodeWithText(t, useUnmergedTree = true).fetchSemanticsNode().size.height
        shot("font-1.5"); assertEquals(tall("Файлы"), tall("Главная"))
        for (t in listOf("Главная", "Файлы", "Инструменты", "Настройки", "Скан", "Открыть", "ID-карта", "Подписать")) {
            val l = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            rule.onNodeWithText(t, useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(l) }
            val word = l[0].getLineRight(0) - l[0].getLineLeft(0); val column = (rule.activity.window.decorView.width - 32) / 4f // четыре столбца, поля по 8 dp
            assertEquals(t, 1, l[0].lineCount); assertTrue("$t: $word из $column", word <= column)
        }
        rule.onNodeWithText("Настройки").performClick(); rule.onNodeWithText("Мелкий").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(.85f, rule.activity.resources.configuration.fontScale, .001f); shot("font-small")
        rule.onNodeWithText("Размер текста").assertExists()
    }

    @Test fun textScreenSavesCorrectedText() {
        var saved = ""
        rule.runOnUiThread { rule.activity.setContent { DocFlowTheme(Look(rule.activity)) { TextScreen("Өтініш беруші құжаттарын он жұмыс күні ішінде тапсыруы қажет.\nОбщая сумма к оплате составляет 125 400 тенге.", {}, { saved = it }) {} } } }
        shot("text")
        rule.onNode(hasSetTextAction()).performTextReplacement("Исправлено"); rule.onNodeWithText("Сохранить в Word").performClick()
        assertEquals("Исправлено", saved)
    }
}
