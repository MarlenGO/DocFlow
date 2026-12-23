package kz.docflow.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class NoTable : Exception()

sealed interface Update {
    data object None : Update
    data class Found(val release: Release) : Update
    data class Loading(val release: Release, val progress: Float) : Update
    data class Ready(val release: Release, val file: File) : Update
}

class MainActivity : ComponentActivity() {
    /** Файл, который прислало другое приложение. */
    private val incoming = Channel<Uri>(Channel.UNLIMITED)

    /** Свой размер текста: подменяем системный до создания экрана, чтобы он действовал и в окнах. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Look(base).size.scale?.let { s -> applyOverrideConfiguration(Configuration().apply { fontScale = s }) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) take(intent)
        val docs = Docs(this)
        val look = Look(this)
        setContent {
            DocFlowTheme(look) {
                var opened by remember { mutableStateOf<Doc?>(null) }
                var recents by remember { mutableStateOf(docs.recents()) }
                val snack = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                var resumed by remember { mutableStateOf(false) }
                fun open(d: Doc) { docs.remember(d); recents = docs.recents(); resumed = false; opened = d }
                fun say(t: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(t) } }

                val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
                        runCatching { contentResolver.takePersistableUriPermission(uri, read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                            .onFailure { runCatching { contentResolver.takePersistableUriPermission(uri, read) } }
                        docs.describe(uri)?.let(::open) ?: say(UNSUPPORTED)
                    }
                }
                fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
                var busy by remember { mutableStateOf<String?>(null) }
                fun make(what: String, wait: String, kind: Kind = Kind.PDF, dated: Boolean = true, fill: (File) -> Unit) { scope.launch {
                    busy = wait
                    val r = withContext(Dispatchers.IO) { runCatching { docs.create(what + if (dated) " " + SimpleDateFormat("dd.MM.yyyy HH-mm", Locale.ROOT).format(Date()) else "", kind, fill) } }
                    busy = null
                    r.onSuccess(::open).onFailure { toast(when (it) {
                        is InvalidPasswordException -> "Один из файлов защищён паролем, его нельзя объединить"
                        is Texts.NoLanguages -> "Не удалось скачать языки. При первом распознавании нужен интернет."
                        is NoTable -> "Таблица не нашлась. Снимите её ровно и целиком."
                        else -> "Не получилось создать файл. Проверьте, что файлы открываются и на телефоне есть место."
                    }) }
                } }
                fun card(uris: List<Uri>) = make("ID-карта", "Собираем лист") { f -> Make.write(f, listOf(Make.card(uris.map { Make.photo(this, it) }))) }
                fun result(r: ActivityResult) = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
                val scanned = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                    result(r)?.pdf?.uri?.let { uri -> make("Скан", "Сохраняем скан") { f -> contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } } } }
                }
                val carded = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                    result(r)?.pages?.map { it.imageUri }?.takeIf { it.isNotEmpty() }?.let(::card)
                }
                var found by remember { mutableStateOf<String?>(null) }
                fun read(get: ((String) -> Unit) -> String) { scope.launch {
                    busy = "Готовим текст"
                    val r = withContext(Dispatchers.IO) { runCatching { get { busy = it } } }
                    busy = null
                    r.onSuccess { if (it.isBlank()) toast("Текст не нашёлся. Снимите ближе и при хорошем свете.") else found = it }.onFailure {
                        toast(when (it) {
                            is Texts.NoLanguages -> "Не удалось скачать языки. При первом распознавании нужен интернет."
                            is InvalidPasswordException -> "Файл защищён паролем"
                            else -> "Не удалось прочитать текст"
                        })
                    }
                } }
                val texted = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                    result(r)?.pages?.map { it.imageUri }?.takeIf { it.isNotEmpty() }?.let { l -> read { say -> Texts.photos(this, l, say) } }
                }
                val tabled = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                    result(r)?.pages?.map { it.imageUri }?.takeIf { it.isNotEmpty() }?.let { l -> make("Таблица", "Готовим таблицу", Kind.EXCEL) { f ->
                        val t = Texts.tables(this, l) { busy = it }.filter { it.isNotEmpty() }
                        if (t.isEmpty()) throw NoTable()
                        Sheets.write(f, t)
                    } }
                }
                var signing by remember { mutableStateOf<Pair<String, File>?>(null) }
                val toSign = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    val d = uri?.let { docs.describe(it) }
                    if (d != null) scope.launch {
                        withContext(Dispatchers.IO) { runCatching { docs.local(d).also { PdfFile(it).close() } } }.onSuccess { signing = d.name to it }
                            .onFailure { toast(if (it is SecurityException) "Этот PDF защищён паролем, подпись в него поставить нельзя" else "Не удалось открыть PDF") }
                    }
                }
                val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { l ->
                    if (l.isNotEmpty()) make("Фото", "Собираем PDF") { f -> Make.write(f, Make.photos(l.map { Make.photo(this, it) })) }
                }
                fun scan(to: ActivityResultLauncher<IntentSenderRequest>) {
                    val o = GmsDocumentScannerOptions.Builder().setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).setGalleryImportAllowed(true)
                        .setResultFormats(if (to == scanned) GmsDocumentScannerOptions.RESULT_FORMAT_PDF else GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    if (to == carded) o.setPageLimit(2)
                    GmsDocumentScanning.getClient(o.build()).getStartScanIntent(this@MainActivity)
                        .addOnSuccessListener { to.launch(IntentSenderRequest.Builder(it).build()) }
                        .addOnFailureListener { say("Сканер не запустился. Проверьте интернет: при первом запуске он скачивается через сервисы Google.") }
                }
                var draft by remember { mutableStateOf(docs.draft()) }
                LaunchedEffect(Unit) {
                    for (uri in incoming) {
                        val d = withContext(Dispatchers.IO) { runCatching { docs.describe(uri)?.let(docs::keep) } }
                        d.getOrNull()?.let(::open) ?: say(if (d.isFailure) "Не удалось прочитать файл" else UNSUPPORTED)
                    }
                }
                var update by remember { mutableStateOf<Update>(Update.None) }
                fun look(manual: Boolean) { scope.launch {
                    val res = withContext(Dispatchers.IO) { runCatching { Updates.check(this@MainActivity) } }
                    res.getOrNull()?.let { update = Update.Found(it) }
                    if (manual && res.isFailure) say("Не удалось проверить обновления. Проверьте интернет.")
                    else if (manual && res.getOrNull() == null) say("У вас последняя версия")
                } }
                fun upgrade() { scope.launch {
                    when (val u = update) {
                        is Update.Found -> {
                            update = Update.Loading(u.release, 0f)
                            withContext(Dispatchers.IO) { runCatching { Updates.download(this@MainActivity, u.release) { p -> update = Update.Loading(u.release, p) } } }
                                .onSuccess { update = Update.Ready(u.release, it); install(it) }
                                .onFailure { update = u; say("Не удалось скачать обновление. Попробуйте ещё раз.") }
                        }
                        is Update.Ready -> install(u.file)
                        else -> {}
                    }
                } }
                LaunchedEffect(Unit) { look(false) }

                val cur = opened
                val text = found
                val sheet = signing
                if (sheet != null) SignScreen(sheet.second, { signing = null }) { sig, spot -> signing = null; make(sheet.first.substringBeforeLast('.') + " (подписан)", "Ставим подпись", dated = false) { f -> Make.sign(this, sheet.second, f, sig, spot) } }
                else if (text != null) TextScreen(text, ::toast, { t -> found = null; make("Текст", "Создаём документ", Kind.WORD) { f -> Texts.word(f, t) } }) { found = null }
                else if (cur != null) {
                    key(cur.uri) { Viewer(cur, docs, resumed, { f -> read { say -> Texts.pdf(this, f, say) } }, { f -> signing = cur.name to f }, { docs.remember(it); recents = docs.recents() }) { opened = null; draft = docs.draft() } }
                } else {
                    Main(docs, recents, snack, ::open, { docs.forget(it); recents = docs.recents() },
                        { pick.launch(Kind.entries.map { it.mime }.toTypedArray()) }, { scan(scanned) }, { scan(carded) }, { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        { l -> make("Объединённый", "Объединяем файлы") { f -> Make.merge(this, l, f) } }, { scan(texted) }, { scan(tabled) }, { toSign.launch(arrayOf(Kind.PDF.mime)) }, { s -> look.size = s; recreate() }, { d, n -> (docs.rename(d, n) != null).also { recents = docs.recents(); if (!it) say("Не удалось переименовать. Возможно, такое имя уже занято.") } }, ::say, look, update, ::upgrade) { look(true) }
                    draft?.let { d -> AlertDialog({ }, { TextButton({ draft = null; open(d); resumed = true }) { Text("Продолжить") } },
                        dismissButton = { TextButton({ docs.dropDraft(d); draft = docs.draft() }) { Text("Удалить изменения") } },
                        title = { Text("Есть несохранённая правка") }, text = { Text("Приложение закрылось раньше, чем вы сохранили «${d.name}».") }) }
                }
                busy?.let { t -> Dialog({ }) { Surface(shape = RoundedCornerShape(24.dp)) { Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Text(t, Modifier.padding(start = 20.dp)) } } } }
            }
        }
    }

    public override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }

    @Suppress("DEPRECATION")
    private fun take(i: Intent?) {
        val uri = when (i?.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        incoming.trySend(uri)
    }

    private fun install(f: File) = runCatching { Updates.install(this, f) }

    private companion object { const val UNSUPPORTED = "DocFlow открывает PDF, DOCX, XLSX и PPTX" }
}
