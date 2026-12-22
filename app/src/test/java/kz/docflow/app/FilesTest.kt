package kz.docflow.app

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val docs = Docs(app)
    private val root = Environment.getExternalStorageDirectory()
    private fun put(p: String, t: Long, s: String = p) = File(root, p).apply { parentFile!!.mkdirs(); writeText(s); setLastModified(t) }
    private fun chat(who: String, name: String, s: String): Doc {
        val u = Uri.parse("content://$who/x/" + Uri.encode(name)); shadowOf(app.contentResolver).registerInputStream(u, s.byteInputStream())
        return docs.keep(Doc(name, u.toString(), Kind.of(name)!!, 0))
    }

    @Test fun findsMessengerFilesNewestFirst() {
        val w = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"
        put("$w/старый.pdf", 1_000_000); put("$w/Sent/новый.docx", 3_000_000); put("$w/фото.jpg", 9_000_000)
        put("Android/media/com.whatsapp.w4b/WhatsApp Business/Media/рабочий.xlsx", 2_000_000)
        put("Download/Telegram/план.pdf", 2_500_000)
        chat("com.whatsapp.provider.media", "старый.pdf", "$w/старый.pdf") // тот же файл, открытый из чата
        chat("org.telegram.messenger.provider", "из чата.docx", "текст")
        val all = docs.onPhone()
        assertEquals(listOf("новый.docx", "рабочий.xlsx", "старый.pdf"), all.filter { it.from == From.WHATSAPP }.map { it.name })
        assertEquals(setOf("план.pdf", "из чата.docx"), all.filter { it.from == From.TELEGRAM }.map { it.name }.toSet())
        assertEquals(all.sortedByDescending { it.time }, all)
    }

    @Test fun fileNamedLikeMessengerIsNotFromIt() = assertNull(Doc("telegram.pdf", "file:///storage/emulated/0/Download/telegram.pdf", Kind.PDF, 0).from)

    @Test fun editNeverTouchesFileInChat() {
        val f = put("Android/media/com.whatsapp/WhatsApp/Media/счёт.xlsx", 1000, "старое")
        val (d, how) = docs.write(Doc(f.name, Uri.fromFile(f).toString(), Kind.EXCEL, 0), "PK новое".toByteArray())
        assertEquals(Docs.Saved.INBOX, how); assertEquals("старое", f.readText()); assertEquals(From.WHATSAPP, d.from)
    }

    @Test fun draftSurvivesRestartUntilDropped() {
        val d = Doc("Акт.docx", "file:///a/Акт.docx", Kind.WORD, 0)
        docs.keepDraft(d, "черновик".toByteArray())
        val again = Docs(app); val x = again.draft()!!
        assertEquals(d.uri, x.uri); assertEquals("черновик", String(again.draftBytes(x))); assertEquals("черновик", again.local(x, true).readText())
        again.dropDraft(x); assertNull(docs.draft())
    }

    /** Файлы остаются в build/made, их потом проверяет настоящий просмотрщик PDF. */
    @Test fun makesAndMergesPdf() {
        fun pic(w: Int, h: Int, c: Int): Pic {
            val f = File(app.cacheDir, "$w$h.png"); f.outputStream().use { android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
            return android.graphics.BitmapFactory.decodeFile(f.path).let { b -> val o = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o); Pic(o.toByteArray(), b.width, b.height) }
        }
        val dir = File("build/made").apply { deleteRecursively(); mkdirs() }
        val a = pic(1200, 750, 0xFFCC2222.toInt()); val b = pic(600, 900, 0xFF2255CC.toInt())
        val one = File(dir, "photos.pdf"); val two = File(dir, "card.pdf")
        Make.write(one, Make.photos(listOf(a, b))); Make.write(two, listOf(Make.card(listOf(a, a))))
        val list = listOf(two, one).map { f -> val u = Uri.parse("content://t/" + f.name); shadowOf(app.contentResolver).registerInputStream(u, f.inputStream()); Doc(f.name, u.toString(), Kind.PDF, 0) }
        Make.merge(app, list, File(dir, "merged.pdf"))
        assertTrue(File(dir, "merged.pdf").length() > 1000)
    }
}
