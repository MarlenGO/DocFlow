package kz.docflow.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.googlecode.tesseract.android.TessBaseAPI
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

/** Текст со снимков и из PDF. Распознавание идёт на телефоне, из сети один раз берутся только языки. */
object Texts {
    private class Lang(val name: String, val size: Long, val sha: String)
    private val langs = listOf(
        Lang("kaz", 4734644, "fcc01eed3815a42b9c6321c4c9d3606f39b166cbf95ade98b7d8d12063eae53d"),
        Lang("rus", 3861738, "e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225"),
        Lang("eng", 4113088, "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2")
    )
    private const val FROM = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/87416418657359cb625c412a48b6e1d6d41c29bd/"

    class NoLanguages(e: Throwable) : Exception(e)

    private fun languages(c: Context, say: (String) -> Unit): File {
        val dir = File(c.filesDir, "tessdata").apply { mkdirs() }
        val need = langs.filter { File(dir, it.name + ".traineddata").length() != it.size }
        val all = need.sumOf { it.size }; var done = 0L
        try {
            need.forEach { l ->
                val t = File(dir, l.name + ".part")
                Updates.fetch(FROM + l.name + ".traineddata", l.sha, t) { n -> say("Скачиваем языки, это один раз: ${(done + n) * 100 / all} %") }
                check(t.renameTo(File(dir, l.name + ".traineddata"))); done += l.size
            }
        } catch (e: Exception) { throw NoLanguages(e) }
        return dir.parentFile!!
    }

    private class Reader(c: Context, say: (String) -> Unit) : AutoCloseable {
        private val api = TessBaseAPI()
        init {
            check(api.init(languages(c, say).path, langs.joinToString("+") { it.name }, TessBaseAPI.OEM_LSTM_ONLY))
            api.setVariable("thresholding_method", "2") // Порог подстраивается под тень, иначе тёмный край листа теряется.
        }
        fun read(b: Bitmap): String { api.setImage(b); return api.utF8Text.orEmpty().also { api.clear() } }
        /** Одна ячейка таблицы. Одиночную цифру распознаватель может принять за помеху, тогда читаем её как один знак. */
        fun cell(b: Bitmap, lines: Int): String {
            api.pageSegMode = if (lines > 1) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
            val t = read(b).trim(); if (t.isNotEmpty() || lines > 1) return t
            api.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_CHAR
            return read(b).trim()
        }
        override fun close() = api.recycle()
    }

    fun photos(c: Context, list: List<Uri>, say: (String) -> Unit): String = Reader(c, say).use { r ->
        list.mapIndexed { i, u -> say(step(i, list.size)); flow(r.read(Make.bitmap(c, u, 3000f))) }.joinToString("\n\n").trim()
    }

    /** Таблицы со снимков: каждый снимок отдельно, ячейка → текст. */
    fun tables(c: Context, list: List<Uri>, say: (String) -> Unit): List<Map<Pair<Int, Int>, String>> = Reader(c, say).use { r ->
        list.mapIndexed { i, u ->
            say("Ищем таблицу"); val b = Make.bitmap(c, u, 2600f); val g = grid(b); val w = b.width; val h = b.height; b.recycle()
            val cells = g.cells.filter { !g.blank(it) }; val out = LinkedHashMap<Pair<Int, Int>, String>()
            cells.forEachIndexed { n, x ->
                say((if (list.size > 1) "Снимок ${i + 1} из ${list.size}. " else "") + "Читаем ячейку ${n + 1} из ${cells.size}")
                val p = crop(g, w, h, x); val t = r.cell(p, g.lines(x)).lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"); p.recycle()
                if (t.isNotEmpty()) out.merge(x.row to x.col, t) { a, z -> "$a $z" }
            }
            out
        }
    }

    /** Если в PDF уже есть текст, берём его. Распознаём только страницы-картинки. */
    fun pdf(c: Context, f: File, say: (String) -> Unit): String {
        PDFBoxResourceLoader.init(c)
        val pages = PDDocument.load(f).use { d -> (1..d.numberOfPages).map { n -> PDFTextStripper().run { startPage = n; endPage = n; getText(d) } } }
        if (pages.all { it.isNotBlank() }) return pages.joinToString("\n\n") { flow(it) }.trim()
        return Reader(c, say).use { r -> PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { p ->
            pages.mapIndexed { i, t ->
                if (t.isNotBlank()) return@mapIndexed flow(t)
                say(step(i, pages.size))
                flow(p.openPage(i).use { g ->
                    val k = 2800f / max(g.width, g.height)
                    val b = Bitmap.createBitmap((g.width * k).toInt().coerceAtLeast(1), (g.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    b.eraseColor(-1); g.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT); r.read(b).also { b.recycle() }
                })
            }.joinToString("\n\n").trim()
        } }
    }

    private const val LETTER = 24f
    fun grid(b: Bitmap): Grid {
        val w = b.width; val h = b.height; val g = ByteArray(w * h); val line = IntArray(w)
        for (y in 0 until h) { b.getPixels(line, 0, w, 0, y, w, 1); for (x in 0 until w) { val c = line[x]; g[y * w + x] = (((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8).toByte() } }
        return Grid(g, w, h)
    }

    /** Одна ячейка на белом поле: у самого края картинки распознаватель теряет буквы. */
    fun crop(g: Grid, w: Int, h: Int, c: Cell): Bitmap {
        val e = 6; val m = 24; val l = max(0, c.box.l - e); val t = max(0, c.box.t - e); val r = minOf(w - 1, c.box.r + e); val b = minOf(h - 1, c.box.b + e)
        val o = Bitmap.createBitmap(r - l + 1 + 2 * m, b - t + 1 + 2 * m, Bitmap.Config.ARGB_8888); o.eraseColor(-1)
        val row = IntArray(r - l + 1)
        for (y in t..b) { for (x in l..r) { val v = g.clean[y * w + x].toInt() and 255; row[x - l] = -0x1000000 or (v * 0x10101) }; o.setPixels(row, 0, row.size, m, y - t + m, row.size, 1) }
        val k = (LETTER / g.letter).coerceIn(1f, 3f) // мелкие цифры читаются увереннее, если увеличить
        return if (k < 1.1f) o else Bitmap.createScaledBitmap(o, (o.width * k).toInt(), (o.height * k).toInt(), true)
    }

    private fun step(i: Int, n: Int) = if (n == 1) "Читаем текст" else "Читаем страницу ${i + 1} из $n"

    /** На бумаге строка рвётся у края листа. Собираем такие строки обратно в абзац, а короткие (списки, адреса) оставляем. */
    fun flow(page: String): String {
        val wide = page.lines().maxOf { it.trim().length }
        return page.replace("\r", "").replace("\u000c", "").trim().split(Regex("\n\\s*\n")).joinToString("\n") { para ->
            val out = StringBuilder(); var last = ""
            para.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { l ->
                when {
                    last.isEmpty() -> {}
                    wide >= 40 && last.length >= wide * .75 ->
                        if (last.endsWith("-") && last.getOrNull(last.length - 2)?.isLetter() == true && l[0].isLowerCase()) out.setLength(out.length - 1) else out.append(' ')
                    else -> out.append('\n')
                }
                out.append(l); last = l
            }
            out
        }
    }

    /** Простой документ Word: каждый абзац текста отдельно, Times New Roman 12. */
    fun word(f: File, text: String) = ZipOutputStream(f.outputStream().buffered()).use { z ->
        fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n$s").toByteArray()); z.closeEntry() }
        val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""; val o = "application/vnd.openxmlformats-officedocument.wordprocessingml"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"; val pack = "http://schemas.openxmlformats.org/package/2006"
        put("[Content_Types].xml", "<Types xmlns=\"$pack/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"$o.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"$o.styles+xml\"/></Types>")
        put("_rels/.rels", "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
        put("word/_rels/document.xml.rels", "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>")
        put("word/styles.xml", "<w:styles $w><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\" w:cs=\"Times New Roman\" w:eastAsia=\"Times New Roman\"/><w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style></w:styles>")
        val body = text.lines().joinToString("") { l ->
            val s = l.filter { it == '\t' || it >= ' ' && it != '\uFFFE' && it != '\uFFFF' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            if (s.isBlank()) "<w:p/>" else "<w:p><w:r><w:t xml:space=\"preserve\">$s</w:t></w:r></w:p>"
        }
        put("word/document.xml", "<w:document $w><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"850\" w:bottom=\"1134\" w:left=\"1701\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>")
    }
}
