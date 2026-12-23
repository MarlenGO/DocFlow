package kz.docflow.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Снимки таблиц с наклоном, тенью и размытием. Вырезанные ячейки остаются в build/made/cells для проверки распознавателем. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GridTest {
    private fun check(name: String, rows: Int, cols: Int) {
        val b = javaClass.getResourceAsStream("/tables/$name.png")!!.use { BitmapFactory.decodeStream(it) }
        val g = Texts.grid(b); val dir = File("build/made/cells/$name").apply { deleteRecursively(); mkdirs() }
        g.cells.filter { !g.blank(it) }.forEach { c -> File(dir, "${c.row}_${c.col}.png").outputStream().use { Texts.crop(g, b.width, b.height, c).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val m = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        for (y in 0 until b.height) for (x in 0 until b.width) m.setPixel(x, y, -0x1000000 or ((g.clean[y * b.width + x].toInt() and 255) * 0x10101))
        val pen = android.graphics.Paint().apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f; textSize = 18f }
        android.graphics.Canvas(m).run { g.cells.forEach { c -> pen.color = if ((c.row + c.col) % 2 == 0) 0xFFDD0000.toInt() else 0xFF0044DD.toInt(); drawRect(c.box.l.toFloat(), c.box.t.toFloat(), c.box.r.toFloat(), c.box.b.toFloat(), pen); drawText("${c.row},${c.col}", c.box.l + 3f, c.box.t + 14f, pen) } }
        File("build/made/$name.png").outputStream().use { m.compress(Bitmap.CompressFormat.PNG, 90, it) }
        assertEquals("$name: строки", rows, g.cells.maxOf { it.row } + 1); assertEquals("$name: столбцы", cols, g.cells.maxOf { it.col } + 1)
    }
    @Test fun priceRuled() = check("price-ruled", 8, 5)
    @Test fun priceClean() = check("price-clean", 8, 5)
    @Test fun pricePlain() = check("price-plain", 8, 5)
    @Test fun classRuled() = check("class-ruled", 6, 4)
    @Test fun classPlain() = check("class-plain", 6, 4)
}
