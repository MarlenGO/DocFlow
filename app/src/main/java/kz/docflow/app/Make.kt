package kz.docflow.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class Pic(val jpeg: ByteArray, val w: Int, val h: Int)
/** Место снимка на листе, в пунктах. Отсчёт от левого нижнего угла, как принято в PDF. */
class Placed(val pic: Pic, val x: Float, val y: Float, val w: Float, val h: Float)
class Page(val w: Float, val h: Float, val pics: List<Placed>)

/** Сборка новых PDF из снимков и готовых файлов. Всё происходит на телефоне. */
object Make {
    private const val A4W = 595f
    private const val A4H = 842f

    fun bitmap(c: Context, uri: Uri, side: Float = SIDE): Bitmap {
        val b = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = min(1f, side / max(info.size.width, info.size.height))
            d.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
        } else old(c, uri)
        // У прозрачной картинки фон должен стать белым, а не чёрным.
        return if (!b.hasAlpha()) b else Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).run { drawColor(-1); drawBitmap(b, 0f, 0f, null) } }
    }

    fun photo(c: Context, uri: Uri): Pic {
        val flat = bitmap(c, uri)
        val o = ByteArrayOutputStream(); check(flat.compress(Bitmap.CompressFormat.JPEG, 85, o))
        return Pic(o.toByteArray(), flat.width, flat.height)
    }

    private fun old(c: Context, uri: Uri): Bitmap {
        fun <T> read(f: (InputStream) -> T) = c.contentResolver.openInputStream(uri)!!.use(f)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; read { BitmapFactory.decodeStream(it, null, o) }
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (max(o.outWidth, o.outHeight) / o.inSampleSize > SIDE * 1.5f) o.inSampleSize *= 2
        val b = read { BitmapFactory.decodeStream(it, null, o) } ?: error("Не картинка")
        val turn = when (read { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> return b }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
    }

    /** Каждый снимок на своём листе А4. Широкий снимок кладём на лист боком. */
    fun photos(pics: List<Pic>) = pics.map { p -> val (w, h) = if (p.w > p.h) A4H to A4W else A4W to A4H; Page(w, h, listOf(put(p, 0f, 0f, w, h))) }

    /** Две стороны карты на одном листе в настоящем размере, 85,6 мм в ширину. */
    fun card(pics: List<Pic>): Page {
        val w = 85.6f * 72 / 25.4f
        return Page(A4W, A4H, pics.take(2).mapIndexed { i, p -> put(p, (A4W - w) / 2, A4H - (i + 1) * 380f, w, 340f) })
    }

    private fun put(p: Pic, x: Float, y: Float, w: Float, h: Float): Placed { val k = min(w / p.w, h / p.h); return Placed(p, x + (w - p.w * k) / 2, y + (h - p.h * k) / 2, p.w * k, p.h * k) }

    /** Снимки идут в PDF как есть, в JPEG: системный способ раздул бы файл в несколько раз. */
    fun write(f: File, pages: List<Page>) = f.outputStream().buffered().use { out ->
        var at = 0; val marks = ArrayList<Int>()
        fun raw(b: ByteArray) { out.write(b); at += b.size }
        fun text(s: String) = raw(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(s: String, data: ByteArray? = null) { marks += at; text("${marks.size} 0 obj\n$s\n"); if (data != null) { text("stream\n"); raw(data); text("\nendstream\n") }; text("endobj\n") }
        var n = 3; val first = pages.map { p -> n.also { n += 2 + p.pics.size } }
        text("%PDF-1.4\n"); raw(byteArrayOf(37, -30, -29, -49, -45, 10))
        obj("<</Type/Catalog/Pages 2 0 R>>")
        obj("<</Type/Pages/Count ${pages.size}/Kids[${first.joinToString(" ") { "$it 0 R" }}]>>")
        pages.forEachIndexed { i, p ->
            val id = first[i]; val names = p.pics.indices.joinToString("") { "/I$it ${id + 2 + it} 0 R" }
            obj("<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${p.w} ${p.h}]/Contents ${id + 1} 0 R/Resources<</XObject<<$names>>>>>>")
            val draw = p.pics.mapIndexed { k, q -> "q ${q.w} 0 0 ${q.h} ${q.x} ${q.y} cm /I$k Do Q" }.joinToString("\n").toByteArray()
            obj("<</Length ${draw.size}>>", draw)
            p.pics.forEach { q -> obj("<</Type/XObject/Subtype/Image/Width ${q.pic.w}/Height ${q.pic.h}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${q.pic.jpeg.size}>>", q.pic.jpeg) }
        }
        val x = at
        text("xref\n0 ${marks.size + 1}\n0000000000 65535 f \n"); marks.forEach { text(it.toString().padStart(10, '0') + " 00000 n \n") }
        text("trailer\n<</Size ${marks.size + 1}/Root 1 0 R>>\nstartxref\n$x\n%%EOF\n")
    }

    /** Страницы переносятся целиком: текст остаётся текстом. */
    fun merge(c: Context, list: List<Doc>, to: File) {
        PDFBoxResourceLoader.init(c)
        val open = ArrayList<InputStream>()
        try {
            PDFMergerUtility().apply {
                destinationFileName = to.path
                list.forEach { d -> addSource(c.contentResolver.openInputStream(Uri.parse(d.uri))!!.also { open += it }) }
            }.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        } finally { open.forEach { runCatching { it.close() } } }
    }

    /** Кладёт подпись на страницу. Учитывает поворот и обрезку листа: место задано так, как его видно на экране. */
    fun sign(c: Context, from: File, to: File, sig: Bitmap, s: Spot) {
        PDFBoxResourceLoader.init(c)
        PDDocument.load(from).use { d ->
            val p = d.getPage(s.page); val b = p.cropBox; val turn = ((p.rotation % 360) + 360) % 360
            val side = turn == 90 || turn == 270; val vw = if (side) b.height else b.width; val vh = if (side) b.width else b.height
            val w = s.w * vw; val h = w * sig.height / sig.width; val x = s.x * vw; val y = vh - s.y * vh - h
            val l = b.lowerLeftX; val t = b.lowerLeftY; val r = b.upperRightX; val u = b.upperRightY
            PDPageContentStream(d, p, PDPageContentStream.AppendMode.APPEND, true, true).use { o ->
                o.transform(when (turn) { 90 -> PdfMatrix(0f, 1f, -1f, 0f, r, t); 180 -> PdfMatrix(-1f, 0f, 0f, -1f, r, u); 270 -> PdfMatrix(0f, -1f, 1f, 0f, l, u); else -> PdfMatrix(1f, 0f, 0f, 1f, l, t) })
                o.drawImage(LosslessFactory.createFromImage(d, sig), x, y, w, h)
            }
            d.save(to)
        }
    }

    /** Временная копия без пароля, только для показа. */
    fun unlock(c: Context, from: File, password: String, to: File) {
        PDFBoxResourceLoader.init(c)
        PDDocument.load(from, password).use { it.isAllSecurityToBeRemoved = true; it.save(to) }
    }

    private const val SIDE = 2200f
}
