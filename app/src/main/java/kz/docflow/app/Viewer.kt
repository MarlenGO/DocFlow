package kz.docflow.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private val Desk = Color(0xFFD6D7DE)

@Composable
fun Viewer(d: Doc, docs: Docs, close: () -> Unit) {
    val file by produceState<Result<File>?>(null, d.uri) { value = withContext(Dispatchers.IO) { runCatching { docs.local(d) } } }
    var note by remember { mutableStateOf(d.kind.title) }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.surface).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Ic.back, "Назад", tint = cs.onSurface) }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(d.name, color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(note, color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
            IconButton({ file?.getOrNull()?.let { docs.share(it, d.kind) } }) { Icon(Ic.share, "Поделиться", tint = cs.onSurface) }
        }
        Box(Modifier.fillMaxSize().background(Desk)) {
            val r = file
            when {
                r == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                r.isFailure -> Problem("Файл не найден. Возможно, его удалили или перенесли.")
                d.kind == Kind.PDF -> Pdf(r.getOrThrow()) { note = it }
                else -> Office(r.getOrThrow(), d.kind)
            }
        }
    }
}

@Composable
private fun BoxScope.Problem(t: String) = Text(t, Modifier.align(Alignment.Center).padding(32.dp), color = Color(0xFF1B1A3A), fontSize = 17.sp, textAlign = TextAlign.Center)

private class Bridge(private val f: File) {
    @JavascriptInterface fun read(): String = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Suppress("DEPRECATION")
@Composable
private fun Office(f: File, k: Kind) = AndroidView(modifier = Modifier.fillMaxSize(), onRelease = { it.destroy() }, factory = { c ->
    WebView(c).apply {
        settings.apply {
            javaScriptEnabled = true
            allowFileAccess = true
            allowFileAccessFromFileURLs = true // шрифты и библиотеки лежат внутри приложения
            allowContentAccess = false
            blockNetworkLoads = true // документ не может ничего загрузить или отправить
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            textZoom = 100
            minimumFontSize = 1
            minimumLogicalFontSize = 1
        }
        setBackgroundColor(0xFFD6D7DE.toInt())
        addJavascriptInterface(Bridge(f), "DocFlow")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                // Ссылка из документа открывается в браузере, а не внутри просмотра.
                if (r.hasGesture() && r.url.scheme in listOf("http", "https", "mailto", "tel")) runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, r.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return true
            }
        }
        loadUrl("file:///android_asset/viewer/viewer.html?t=" + k.ext)
    }
})

private class PdfFile(f: File) {
    private val r = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY))
    private val lock = Mutex()
    private var closed = false
    val ratio: List<Float> = (0 until r.pageCount).map { i -> r.openPage(i).use { it.height.toFloat() / it.width } }
    suspend fun page(i: Int, w: Int): ImageBitmap? = lock.withLock {
        if (closed) return null
        r.openPage(i).use { p ->
            val b = Bitmap.createBitmap(w, (w * ratio[i]).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b.asImageBitmap()
        }
    }
    suspend fun close() = lock.withLock { if (!closed) { closed = true; r.close() } }
}

@Composable
private fun BoxScope.Pdf(f: File, note: (String) -> Unit) {
    val pdf by produceState<Result<PdfFile>?>(null, f) {
        value = withContext(Dispatchers.IO) { runCatching { PdfFile(f) } }
        awaitDispose { value?.getOrNull()?.let { p -> kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { p.close() } } }
    }
    val r = pdf ?: return CircularProgressIndicator(Modifier.align(Alignment.Center))
    r.exceptionOrNull()?.let { return Problem(if (it is SecurityException) "Файл защищён паролем. Пока DocFlow такие не открывает." else "Не удалось открыть PDF. Похоже, файл повреждён.") }
    val p = r.getOrThrow()
    val list = rememberLazyListState()
    val across = rememberScrollState()
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    val page by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    LaunchedEffect(page) { note("Страница $page из ${p.ratio.size}") }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(p) {
        awaitEachGesture {
            awaitFirstDown(false, PointerEventPass.Initial)
            do {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (e.changes.count { it.pressed } > 1) {
                    val old = zoom
                    zoom = (zoom * e.calculateZoom()).coerceIn(1f, 5f)
                    val k = zoom / old - 1
                    val c = e.calculateCentroid(false)
                    if (k != 0f) {
                        val dy = (list.firstVisibleItemScrollOffset + c.y) * k
                        val dx = (across.value + c.x) * k
                        scope.launch { across.scrollTo((across.value + dx).toInt()) }
                        list.dispatchRawDelta(dy)
                    }
                    e.changes.forEach { it.consume() }
                }
            } while (e.changes.any { it.pressed })
        }
    }) {
        val w = maxWidth
        val px = with(LocalDensity.current) { w.toPx() }
        Box(Modifier.horizontalScroll(across)) {
            LazyColumn(Modifier.width(w * zoom).fillMaxHeight(), list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(p.ratio.size) { i ->
                    var img by remember { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(zoom) {
                        if (img != null) delay(250)
                        // Предел размера бережёт память на большом увеличении.
                        val side = (px * zoom).coerceAtMost(3000f).coerceAtMost(4000f / p.ratio[i]).toInt().coerceAtLeast(1)
                        img = withContext(Dispatchers.IO) { runCatching { p.page(i, side) }.getOrNull() } ?: img
                    }
                    Box(Modifier.fillMaxWidth().aspectRatio(1 / p.ratio[i]).background(Color.White)) { img?.let { Image(it, "Страница ${i + 1}", Modifier.fillMaxSize()) } }
                }
            }
        }
    }
}
