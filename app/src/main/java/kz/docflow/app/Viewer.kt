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
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private val Desk = Color(0xFFD6D7DE)

/** Состояние правки. Менять только из главного потока. */
private class Editing {
    var web: WebView? = null
    var can by mutableStateOf(false)
    var on by mutableStateOf(false)
    var dirty by mutableStateOf(false)
    var saving by mutableStateOf(false)
    fun js(s: String) { web?.evaluateJavascript(s, null) }
    var stopped: () -> Unit = {}
    fun start() { on = true; js("DF.edit(true)") }
    fun stop() { on = false; dirty = false; js("DF.edit(false)"); stopped() }
    fun save() { if (!saving) { saving = true; js("DF.save()") } }
    fun drop() { on = false; dirty = false; can = false; stopped() }
}

@Composable
fun Viewer(d: Doc, docs: Docs, draft: Boolean, onText: (File) -> Unit, onSign: (File) -> Unit, onSaved: (Doc) -> Unit, close: () -> Unit) {
    val file by produceState<Result<File>?>(null, d.uri) { value = withContext(Dispatchers.IO) { runCatching { docs.local(d, draft) } } }
    var note by remember { mutableStateOf(d.kind.title) }
    var target by remember { mutableStateOf(d) }
    var ask by remember { mutableStateOf(false) }
    val ed = remember { Editing() }
    val scope = rememberCoroutineScope()
    var restore by remember { mutableStateOf(draft) }
    ed.stopped = { restore = false; docs.dropDraft(d); docs.dropDraft(target) }
    // Черновик открываем сразу в правке: изменения в нём ещё не сохранены.
    LaunchedEffect(ed.can) { if (ed.can && restore) { restore = false; ed.start(); ed.dirty = true } }
    // Телефон может закрыть приложение в фоне, поэтому при сворачивании откладываем черновик.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (ed.dirty && !ed.saving) ed.js("DF.draft()") }
    fun discard() { ed.drop(); scope.launch { withContext(Dispatchers.IO) { runCatching { docs.local(target) } }; ed.web?.reload() } }
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    // PDF с паролем: спрашиваем его и показываем временную копию. Сам файл остаётся защищённым.
    var locked by remember { mutableStateOf(false) }
    var free by remember { mutableStateOf<File?>(null) }
    var wrong by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { free?.delete() } }
    if (locked && free == null) PasswordDialog(wrong, close) { pass -> scope.launch {
        val to = File(ctx.cacheDir, "unlocked.pdf")
        withContext(Dispatchers.IO) { runCatching { Make.unlock(ctx, file!!.getOrThrow(), pass, to) } }.onSuccess { free = to }.onFailure { to.delete(); wrong = true }
    } }
    fun say(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()
    fun back() { when { ed.saving -> {}; ed.dirty -> ask = true; ed.on -> ed.stop(); else -> close() } }
    fun saved(b: ByteArray) { scope.launch {
        withContext(Dispatchers.IO) { runCatching { docs.write(target, b).also { file?.getOrNull()?.writeBytes(b) } } }.onSuccess { (doc, how) ->
            target = doc; onSaved(doc); ed.stop()
            say(when (how) {
                Docs.Saved.SAME -> "Сохранено"
                Docs.Saved.INBOX -> "Сохранено в DocFlow. Файл в чате остался прежним, новый можно отправить через «Поделиться»."
                Docs.Saved.COPY -> "Этот файл нельзя перезаписать. Сохранена копия «${doc.name}»."
            })
        }.onFailure { say("Не удалось сохранить. Проверьте, есть ли место на телефоне.") }
        ed.saving = false
    } }
    BackHandler { back() }
    if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; ed.save() }) { Text("Сохранить") } },
        dismissButton = { TextButton({ ask = false; discard() }) { Text("Не сохранять") } }, title = { Text("Сохранить изменения?") })
    Column(Modifier.fillMaxSize().background(cs.surface).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(::back) { Icon(if (ed.on) Ic.close else Ic.back, if (ed.on) "Закончить правку" else "Назад", tint = cs.onSurface) }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(target.name, color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (ed.on) "Правка" else note, color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
            if (ed.on) {
                IconButton({ ed.js("DF.undo()") }) { Icon(Ic.undo, "Отменить", tint = cs.onSurface) }
                IconButton({ ed.js("DF.redo()") }) { Icon(Ic.redo, "Вернуть", tint = cs.onSurface) }
                Button({ ed.save() }, Modifier.padding(horizontal = 6.dp).height(44.dp), enabled = ed.dirty && !ed.saving, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Сохранить", fontSize = 15.sp) }
            } else {
                if (d.kind == Kind.PDF) IconButton({ (free ?: file?.getOrNull())?.let(onText) }) { Icon(Ic.text, "Извлечь текст", tint = cs.primary) }
                if (d.kind == Kind.PDF) IconButton({ if (locked) say("Этот PDF защищён паролем, подпись в него поставить нельзя") else file?.getOrNull()?.let(onSign) }) { Icon(Ic.sign, "Подписать", tint = cs.primary) }
                if (ed.can) IconButton(ed::start) { Icon(Ic.edit, "Править", tint = cs.primary) }
                IconButton({ file?.getOrNull()?.let { docs.share(it, d.kind) } }) { Icon(Ic.share, "Поделиться", tint = cs.onSurface) }
            }
        }
        Box(Modifier.fillMaxSize().background(Desk)) {
            val r = file
            when {
                r == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                r.isFailure -> Problem("Файл не найден. Возможно, его удалили или перенесли.")
                d.kind == Kind.PDF -> Pdf(free ?: r.getOrThrow(), { locked = true }) { note = it }
                else -> Office(r.getOrThrow(), d.kind, ed, ::saved, { b -> docs.keepDraft(target, b) }, ::say)
            }
        }
    }
}

@Composable
private fun PasswordDialog(wrong: Boolean, close: () -> Unit, go: (String) -> Unit) {
    var t by remember { mutableStateOf("") }
    AlertDialog(close, { TextButton({ go(t) }, enabled = t.isNotEmpty()) { Text("Открыть") } }, dismissButton = { TextButton(close) { Text("Закрыть") } }, title = { Text("Файл защищён паролем") },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, label = { Text("Пароль") }, isError = wrong, supportingText = if (wrong) { { Text("Пароль не подошёл") } } else null, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) })
}

@Composable
private fun BoxScope.Problem(t: String) = Text(t, Modifier.align(Alignment.Center).padding(32.dp), color = Color(0xFF1B1A3A), fontSize = 17.sp, textAlign = TextAlign.Center)

/** Вызывается из потока просмотра, поэтому всё переносим в главный. */
private class Bridge(private val f: File, private val v: WebView, private val ed: Editing, private val saved: (ByteArray) -> Unit, private val draft: (ByteArray) -> Unit, private val say: (String) -> Unit) {
    @JavascriptInterface fun ready(can: Boolean) { v.post { ed.can = can } }
    @JavascriptInterface fun changed() { v.post { if (ed.on) ed.dirty = true } }
    @JavascriptInterface fun note(t: String) { v.post { say(t) } }
    @JavascriptInterface fun failed() { v.post { ed.saving = false; say("Не удалось сохранить изменения.") } }
    @JavascriptInterface fun draft(b: String) { if (ed.dirty) runCatching { draft(Base64.decode(b, Base64.DEFAULT)) } }
    @JavascriptInterface fun save(b: String) { val x = Base64.decode(b, Base64.DEFAULT); v.post { if (ed.saving) saved(x) } }
    @JavascriptInterface fun read(): String = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Suppress("DEPRECATION")
@Composable
private fun Office(f: File, k: Kind, ed: Editing, saved: (ByteArray) -> Unit, draft: (ByteArray) -> Unit, say: (String) -> Unit) = AndroidView(modifier = Modifier.fillMaxSize(), onRelease = { ed.web = null; it.destroy() }, factory = { c ->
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
        ed.web = this
        addJavascriptInterface(Bridge(f, this, ed, saved, draft, say), "DocFlow")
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

/** Страницы документа: отношение высоты к ширине и картинка нужной ширины. */
internal interface Leaves { val ratio: List<Float>; suspend fun page(i: Int, w: Int): ImageBitmap?; fun closeLater() }

internal class PdfFile(f: File) : Leaves {
    private val r = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY))
    private val lock = Mutex()
    private var closed = false
    override val ratio: List<Float> = (0 until r.pageCount).map { i -> r.openPage(i).use { it.height.toFloat() / it.width } }
    override suspend fun page(i: Int, w: Int): ImageBitmap? = lock.withLock {
        if (closed) return null
        r.openPage(i).use { p ->
            val b = Bitmap.createBitmap(w, (w * ratio[i]).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b.asImageBitmap()
        }
    }
    override fun closeLater() { kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { close() } }
    suspend fun close() = lock.withLock { if (!closed) { closed = true; r.close() } }
}

@Composable
private fun BoxScope.Pdf(f: File, onLock: () -> Unit, note: (String) -> Unit) {
    val pdf by produceState<Result<PdfFile>?>(null, f) {
        value = withContext(Dispatchers.IO) { runCatching { PdfFile(f) } }
        awaitDispose { value?.getOrNull()?.let { p -> kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { p.close() } } }
    }
    val r = pdf ?: return CircularProgressIndicator(Modifier.align(Alignment.Center))
    r.exceptionOrNull()?.let {
        if (it !is SecurityException) return Problem("Не удалось открыть PDF. Похоже, файл повреждён.")
        LaunchedEffect(Unit) { onLock() }
        return Problem("Файл защищён паролем")
    }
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
