package kz.docflow.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val INK = 0xFF1B3A93.toInt()

/** Место подписи на листе в долях его ширины и высоты: левый верхний угол и ширина. */
data class Spot(val page: Int, val x: Float, val y: Float, val w: Float)

/** Линии пальца превращаем в прозрачную картинку, обрезанную по самой подписи. */
internal fun ink(lines: List<List<Offset>>, thick: Float): Bitmap? {
    val all = lines.flatten(); if (all.size < 2) return null
    val l = all.minOf { it.x } - thick; val t = all.minOf { it.y } - thick; val w = all.maxOf { it.x } + thick - l; val h = all.maxOf { it.y } + thick - t
    if (w < 6 * thick && h < 6 * thick) return null // случайное касание
    val b = Bitmap.createBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; style = Paint.Style.STROKE; strokeWidth = thick; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    val c = android.graphics.Canvas(b).apply { translate(-l, -t) }
    lines.forEach { c.drawPath(curve(it).asAndroidPath(), p) }
    return b
}
private fun curve(l: List<Offset>) = Path().apply {
    if (l.isEmpty()) return@apply
    moveTo(l[0].x, l[0].y); if (l.size == 1) lineTo(l[0].x + .1f, l[0].y)
    for (i in 1 until l.size) { val a = l[i - 1]; val b = l[i]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }
    l.last().let { lineTo(it.x, it.y) }
}

@Composable
internal fun SignScreen(file: File, close: () -> Unit, load: (File) -> Leaves = ::PdfFile, done: (Bitmap, Spot) -> Unit) {
    val store = File(LocalContext.current.filesDir, "signature.png")
    var sig by remember { mutableStateOf(BitmapFactory.decodeFile(store.path)) }
    var drawing by remember { mutableStateOf(sig == null) }
    BackHandler { if (drawing && sig != null) drawing = false else close() }
    val s = sig
    if (drawing || s == null) Pad({ if (sig != null) drawing = false else close() }) { b -> store.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; sig = b; drawing = false }
    else Place(file, load, s, close, { drawing = true }, done)
}

@Composable
private fun Head(title: String, about: String, close: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(close) { Icon(Ic.close, "Закрыть", tint = cs.onBackground) }
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
            Text(about, fontSize = 14.sp, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun Pad(close: () -> Unit, save: (Bitmap) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val lines = remember { mutableStateListOf<List<Offset>>() }
    var now by remember { mutableStateOf(emptyList<Offset>()) }
    val thick = with(LocalDensity.current) { 3.5.dp.toPx() }
    Column(Modifier.fillMaxSize().background(cs.background).safeDrawingPadding()) {
        Head("Ваша подпись", "Распишитесь пальцем. Подпись хранится только на телефоне.", close)
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(16.dp, 8.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).testTag("pad").pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown(); now = listOf(d.position)
                drag(d.id) { it.consume(); now = now + it.position }
                lines += now; now = emptyList()
            }
        }) {
            val y = size.height * .68f
            drawLine(Color(0xFFC3C7D1), Offset(size.width * .08f, y), Offset(size.width * .92f, y), 1.dp.toPx())
            (lines + listOf(now)).forEach { drawPath(curve(it), Color(INK), style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ lines.clear() }, Modifier.weight(1f).height(52.dp), enabled = lines.isNotEmpty()) { Line("Стереть", 16) }
            Button({ ink(lines, thick)?.let(save) }, Modifier.weight(1.4f).height(52.dp), enabled = lines.isNotEmpty()) { Line("Готово", 16) }
        }
    }
}

@Composable
private fun Place(file: File, load: (File) -> Leaves, sig: Bitmap, close: () -> Unit, redraw: () -> Unit, done: (Bitmap, Spot) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pdf = remember(file) { runCatching { load(file) }.getOrNull()?.takeIf { it.ratio.isNotEmpty() } }
    DisposableEffect(pdf) { onDispose { pdf?.closeLater() } }
    if (pdf == null) return Head("Не удалось открыть PDF", "Попробуйте другой файл", close)
    var page by remember { mutableIntStateOf(0) }
    var spot by remember { mutableStateOf(Spot(0, .58f, .78f, .3f)) }
    Column(Modifier.fillMaxSize().background(cs.background).safeDrawingPadding()) {
        Head("Поставьте подпись", "Передвиньте на место, размер меняется за угол", close)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(12.dp, 4.dp), Alignment.Center) {
            val ratio = pdf.ratio[page]; val w = minOf(maxWidth, maxHeight / ratio); val h = w * ratio
            val pw = with(LocalDensity.current) { w.toPx() }; val ph = pw * ratio
            val tall = sig.height.toFloat() / sig.width // высота подписи относительно её ширины
            fun fit(s: Spot): Spot { val k = s.w.coerceIn(.08f, minOf(1f, ratio / tall)); return s.copy(w = k, x = s.x.coerceIn(0f, 1 - k), y = s.y.coerceIn(0f, (1 - k * tall / ratio).coerceAtLeast(0f))) }
            val at = fit(spot)
            val img by produceState<ImageBitmap?>(null, page, pw) { value = withContext(Dispatchers.IO) { pdf.page(page, pw.toInt().coerceIn(1, 2000)) } }
            Box(Modifier.size(w, h).background(Color.White).testTag("page")) {
                img?.let { Image(it, "Страница ${page + 1}", Modifier.fillMaxSize()) }
                Box(Modifier.offset(w * at.x, h * at.y).size(w * at.w, w * at.w * tall).border(1.5.dp, cs.primary, RoundedCornerShape(4.dp)).testTag("sign").pointerInput(page, pw) {
                    detectDragGestures { c, d -> c.consume(); spot = fit(spot).let { fit(it.copy(x = it.x + d.x / pw, y = it.y + d.y / ph)) } }
                }) { Image(sig.asImageBitmap(), "Подпись", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                // Ручка крупнее видимой точки, чтобы по ней легко было попасть.
                Box(Modifier.offset(w * (at.x + at.w) - 22.dp, h * at.y + w * at.w * tall - 22.dp).size(44.dp).testTag("corner").pointerInput(page, pw) {
                    detectDragGestures { c, d -> c.consume(); spot = fit(spot).let { fit(it.copy(w = (it.w + d.x / pw).coerceAtMost(1 - it.x))) } }
                }, Alignment.Center) { Box(Modifier.size(18.dp).clip(CircleShape).background(cs.primary)) }
            }
        }
        if (pdf.ratio.size > 1) Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
            IconButton({ page-- }, enabled = page > 0) { Icon(Ic.back, "Предыдущая страница") }
            Text("Страница ${page + 1} из ${pdf.ratio.size}", fontSize = 15.sp, color = cs.onBackground)
            IconButton({ page++ }, enabled = page < pdf.ratio.size - 1) { Icon(Ic.next, "Следующая страница") }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(redraw, Modifier.weight(1f).height(52.dp)) { Line("Другая", 16) }
            Button({ val r = pdf.ratio[page]; val t = sig.height.toFloat() / sig.width; val k = spot.w.coerceIn(.08f, minOf(1f, r / t)); done(sig, Spot(page, spot.x.coerceIn(0f, 1 - k), spot.y.coerceIn(0f, (1 - k * t / r).coerceAtLeast(0f)), k)) }, Modifier.weight(1.4f).height(52.dp)) { Line("Подписать", 16) }
        }
    }
}
