package kz.docflow.app

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class EditTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val docs = Docs(app)
    private val bytes = "PK новое".toByteArray()
    // На Windows путь C:\\ в Uri.fromFile разбирается не так, как на Android.
    private fun file(d: Doc) = File(Uri.decode(d.uri.removePrefix("file://")))

    @Test fun overwritesTheSameFile() {
        val f = File(app.cacheDir, "Счёт.xlsx").apply { writeText("старое") }
        val (d, how) = docs.write(Doc(f.name, "file:///" + f.path.replace('\\', '/'), Kind.EXCEL, 0), bytes)
        assertEquals(Docs.Saved.SAME, how); assertArrayEquals(bytes, f.readBytes())
        assertTrue(f.parentFile!!.listFiles()!!.none { it.name.startsWith(".docflow") })
    }

    @Test fun keepsEditAsCopyWhenOriginalIsReadOnly() {
        val (d, how) = docs.write(Doc("План.docx", "content://chat/files/1", Kind.WORD, 0), bytes)
        assertEquals(Docs.Saved.COPY, how); assertEquals("План (изменён).docx", d.name); assertArrayEquals(bytes, file(d).readBytes())
    }

    @Test fun newFilesNeverReplaceOldOnes() {
        val a = docs.create("Скан", Kind.PDF) { it.writeText("1") }
        val b = docs.create("Скан", Kind.PDF) { it.writeText("2") }
        assertEquals("1", file(a).readText()); assertEquals("Скан 2.pdf", b.name)
    }

    @Test fun everyColourIsReadable() {
        fun k(a: Color, b: Color): Float { val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending(); return (x + .05f) / (y + .05f) }
        for (t in Tint.entries) for (n in listOf(false, true)) t.scheme(n).run {
            listOf(primary to onPrimary, primary to surface, primary to surfaceVariant, onSurface to surface, onSurfaceVariant to surface, onSurfaceVariant to background, onBackground to background)
                .forEachIndexed { i, (a, b) -> assertTrue("$t ночь=$n пара $i: ${k(a, b)}", k(a, b) >= 4.5f) }
        }
    }

    @Test fun lookIsRemembered() {
        Look(app).apply { tint = Tint.TEAL; night = Night.ON }
        Look(app).run { assertEquals(Tint.TEAL, tint); assertEquals(Night.ON, night) }
    }
}
