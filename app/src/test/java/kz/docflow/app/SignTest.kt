package kz.docflow.app

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Готовые файлы остаются в build/made: место подписи проверяет настоящий просмотрщик PDF. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w393dp-h873dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SignTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val dir = File("build/made").apply { mkdirs() }

    @Test fun signsRotatedAndCroppedPages() {
        PDFBoxResourceLoader.init(app)
        val from = File(dir, "tosign.pdf")
        PDDocument().use { d -> for (r in listOf(0, 90, 180, 270)) d.addPage(PDPage(PDRectangle(600f, 800f)).apply { rotation = r; cropBox = PDRectangle(50f, 30f, 500f, 700f) }); d.save(from) }
        val sig = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 200) for (y in 0 until 100) if (x < 100) setPixel(x, y, 0xFFFF0000.toInt()) else if (y < 50) setPixel(x, y, 0xFF0000FF.toInt()) }
        var f = from
        for (i in 0..3) { val to = File(dir, "signed$i.pdf"); Make.sign(app, f, to, sig, Spot(i, .6f, .1f, .3f)); f = to }
    }

    @Test fun opensLockedPdfOnlyWithRightPassword() {
        PDFBoxResourceLoader.init(app)
        val f = File(dir, "locked.pdf"); val to = File(dir, "unlocked.pdf").apply { delete() }
        PDDocument().use { d -> d.addPage(PDPage()); d.protect(StandardProtectionPolicy("owner", "1234", AccessPermission()).apply { encryptionKeyLength = 128 }); d.save(f) }
        assertThrows(InvalidPasswordException::class.java) { Make.unlock(app, f, "0000", to) }; assertFalse(to.exists())
        Make.unlock(app, f, "1234", to); PDDocument.load(to).use { assertFalse(it.isEncrypted); assertEquals(1, it.numberOfPages) }
    }

    @Test fun drawnSignatureIsTransparentAndCropped() {
        val b = ink(listOf(listOf(Offset(100f, 100f), Offset(200f, 60f), Offset(300f, 140f))), 8f)!!
        assertTrue(b.width in 205..220 && b.height in 85..100); assertEquals(0, b.getPixel(0, b.height - 1))
        assertNull(ink(listOf(listOf(Offset(5f, 5f), Offset(6f, 5f))), 8f))
    }

    @Test fun drawPlaceAndSign() {
        // Robolectric не умеет рисовать PDF, поэтому страницы подставные.
        val pdf = File(dir, "plain.pdf")
        val pages = object : Leaves { override val ratio = listOf(1.414f, 1.414f); override suspend fun page(i: Int, w: Int) = null; override fun closeLater() {} }
        var got: Spot? = null
        rule.runOnUiThread { rule.activity.setContent { DocFlowTheme(Look(rule.activity)) { SignScreen(pdf, {}, { pages }) { _, s -> got = s } } } }
        rule.onNodeWithTag("pad").performTouchInput { down(Offset(width * .2f, height * .6f)); for (i in 1..30) moveTo(Offset(width * (.2f + i * .02f), height * (.6f + .06f * kotlin.math.sin(i * .9f)))); up() }
        shot("sign-pad"); rule.onNodeWithText("Готово").performClick(); rule.waitForIdle()
        assertTrue(File(app.filesDir, "signature.png").length() > 100)
        shot("sign-place")
        rule.onNodeWithTag("sign").performTouchInput { swipe(center, center + Offset(-300f, -400f), 300) }
        rule.onNodeWithTag("corner").performTouchInput { swipe(center, center + Offset(5000f, 5000f), 300) }
        rule.onNodeWithContentDescription("Следующая страница").performClick(); shot("sign-moved")
        rule.onNodeWithText("Подписать").performClick()
        got!!.let { assertEquals(1, it.page); assertTrue("$it", it.x >= 0 && it.y >= 0 && it.x + it.w <= 1.001f && it.w > .3f) }
    }
    private fun shot(n: String) {
        rule.waitForIdle(); val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }; File("build/screens").mkdirs(); File("build/screens/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
