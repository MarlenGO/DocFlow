package kz.docflow.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface Update {
    data object None : Update
    data class Found(val release: Release) : Update
    data class Loading(val release: Release, val progress: Float) : Update
    data class Ready(val release: Release, val file: File) : Update
}

class MainActivity : ComponentActivity() {
    /** Файл, который прислало другое приложение. */
    private val incoming = Channel<Uri>(Channel.UNLIMITED)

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
                fun open(d: Doc) { docs.remember(d); recents = docs.recents(); opened = d }
                fun say(t: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(t) } }

                val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
                        runCatching { contentResolver.takePersistableUriPermission(uri, read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                            .onFailure { runCatching { contentResolver.takePersistableUriPermission(uri, read) } }
                        docs.describe(uri)?.let(::open) ?: say(UNSUPPORTED)
                    }
                }
                val scanned = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                    val uri = GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pdf?.uri
                    if (uri != null) scope.launch {
                        val name = "Скан " + SimpleDateFormat("dd.MM.yyyy HH-mm", Locale.ROOT).format(Date())
                        withContext(Dispatchers.IO) { runCatching { docs.create(name, Kind.PDF) { f -> contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } } } } }
                            .onSuccess(::open).onFailure { say("Не удалось сохранить скан. Проверьте, есть ли место на телефоне.") }
                    }
                }
                fun scan() {
                    val o = GmsDocumentScannerOptions.Builder().setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                        .setGalleryImportAllowed(true).setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF).build()
                    GmsDocumentScanning.getClient(o).getStartScanIntent(this@MainActivity)
                        .addOnSuccessListener { scanned.launch(IntentSenderRequest.Builder(it).build()) }
                        .addOnFailureListener { say("Сканер не запустился. Проверьте интернет: при первом запуске он скачивается через сервисы Google.") }
                }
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
                if (cur != null) {
                    key(cur.uri) { Viewer(cur, docs, { docs.remember(it); recents = docs.recents() }) { opened = null } }
                } else {
                    Main(docs, recents, snack, ::open, { docs.forget(it); recents = docs.recents() },
                        { pick.launch(Kind.entries.map { it.mime }.toTypedArray()) }, ::scan, ::say, look, update, ::upgrade) { look(true) }
                }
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
