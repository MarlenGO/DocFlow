package kz.docflow.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Tool(val icon: ImageVector, val name: String, val about: String, val ready: Boolean = false)

private val scan = Tool(Ic.scan, "Скан", "Снять документ камерой", true)
private val pdf = Tool(Ic.file, "PDF", "Все файлы PDF на телефоне", true)
private val photo = Tool(Ic.image, "Фото в PDF", "Собрать снимки в один файл", true)
private val open = Tool(Ic.folder, "Открыть", "Выбрать файл в памяти или в облаке", true)
private val id = Tool(Ic.id, "ID-карта", "Две стороны на одном листе", true)
private val text = Tool(Ic.text, "Извлечь текст", "Снять бумагу и получить текст или Word", true)
private val sign = Tool(Ic.sign, "Подписать", "Поставить подпись в PDF", true)
private val table = Tool(Ic.table, "Таблица в Excel", "Снять таблицу и получить файл Excel", true)
private val merge = Tool(Ic.merge, "Объединить PDF", "Сложить несколько файлов в один", true)
private val all = Tool(Ic.apps, "Все", "", true)

fun hasFiles(c: Context) = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

@Composable
fun Main(docs: Docs, recents: List<Doc>, snack: SnackbarHostState, onOpen: (Doc) -> Unit, onForget: (Doc) -> Unit, onPick: () -> Unit, onScan: () -> Unit, onCard: () -> Unit, onPhotos: () -> Unit, onMerge: (List<Doc>) -> Unit, onText: () -> Unit, onTable: () -> Unit, onSign: () -> Unit, onSize: (Size) -> Unit, onRename: (Doc, String) -> Boolean, say: (String) -> Unit, look: Look, update: Update, onUpdate: () -> Unit, onCheck: () -> Unit) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf<Kind?>(null) }
    var from by rememberSaveable { mutableStateOf<From?>(null) }
    var oldFirst by rememberSaveable { mutableStateOf(false) }
    var merging by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptyList<Doc>()) }
    var naming by remember { mutableStateOf<Doc?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var allowed by remember { mutableStateOf(hasFiles(ctx)) }
    var phone by remember { mutableStateOf<List<Doc>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { allowed = hasFiles(ctx); tick++; onPauseOrDispose { } }
    LaunchedEffect(allowed, tick) { if (allowed) phone = withContext(Dispatchers.IO) { runCatching { docs.onPhone() }.getOrDefault(emptyList()) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    val grant: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName)))
        }.onFailure { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        else ask.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    val use: (Tool) -> Unit = { t ->
        when (t) {
            open -> onPick()
            scan -> onScan()
            id -> onCard()
            photo -> onPhotos()
            text -> onText()
            table -> onTable()
            sign -> onSign()
            merge -> { picked = emptyList(); merging = true }
            pdf -> { filter = Kind.PDF; from = null; tab = 1 }
            all -> tab = 2
            else -> say("«${t.name}» появится в следующих версиях")
        }
    }
    BackHandler(tab != 0 && !merging || query.isNotEmpty()) { if (query.isNotEmpty()) query = "" else tab = 0 }
    BackHandler(merging) { merging = false }

    val cs = MaterialTheme.colorScheme
    if (merging) return MergeScreen(phone, allowed, docs, picked, { d -> picked = if (d in picked) picked - d else picked + d }, grant, { merging = false }) { merging = false; onMerge(picked) }
    naming?.let { d -> RenameDialog(d, { naming = null }) { n -> if (onRename(d, n)) { naming = null; tick++ } } }
    Scaffold(
        containerColor = cs.background,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Row(Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                listOf(Ic.home to "Главная", Ic.folder to "Файлы", Ic.apps to "Инструменты", Ic.settings to "Настройки").forEachIndexed { i, (icon, name) ->
                    val c = if (tab == i) cs.primary else cs.onSurfaceVariant
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { tab = i; if (i == 1) { filter = null; from = null } }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, null, tint = c); Text(name, color = c, fontSize = label(13, 13.5f), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        floatingActionButton = {
            if (tab == 0 && query.isEmpty()) FloatingActionButton({ use(scan) }, Modifier.size(64.dp), CircleShape, cs.primary, cs.onPrimary) { Icon(Ic.camera, "Сканировать", Modifier.size(30.dp)) }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (tab < 2) Search(query) { query = it }
            if (tab != 1 && query.isEmpty()) UpdateCard(update, onUpdate)
            val found = remember(query, recents, phone) {
                (recents + phone.orEmpty()).distinctBy { it.uri }.filter { it.name.contains(query.trim(), true) }
            }
            when {
                query.isNotBlank() && tab < 2 -> Sheet {
                    if (found.isEmpty()) Empty("Ничего не нашлось", if (allowed) "Проверьте название файла." else "Поиск идёт только по недавним. Разрешите доступ к файлам, чтобы искать по всему телефону.", if (allowed) null else "Разрешить доступ", grant)
                    else Files(found, docs, onOpen, null, { naming = it })
                }
                tab == 0 -> {
                    val grid = listOf(scan, pdf, photo, open, id, text, sign, all)
                    grid.chunked(4).forEach { row -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { row.forEach { t -> ToolButton(t, Modifier.weight(1f)) { use(t) } } } }
                    Spacer(Modifier.height(8.dp))
                    Sheet {
                        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Недавние", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            TextButton({ filter = null; from = null; tab = 1 }) { Text("Все файлы", fontSize = 15.sp) }
                        }
                        if (recents.isEmpty()) Empty("Здесь будут ваши документы", "Откройте файл, и он появится в этом списке.", "Открыть файл", onPick)
                        else Files(recents, docs, onOpen, onForget, { naming = it })
                    }
                }
                tab == 1 -> Sheet {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 14.dp, 16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Все", filter == null && from == null) { filter = null; from = null }
                        From.entries.forEach { f -> Chip(f.title, from == f) { from = if (from == f) null else f } }
                        Kind.entries.forEach { k -> Chip(k.title, filter == k) { filter = if (filter == k) null else k } }
                    }
                    val list = remember(phone, filter, from, oldFirst) {
                        phone?.filter { (filter == null || it.kind == filter) && (from == null || it.from == from) }?.let { l -> if (oldFirst) l.sortedBy { it.time } else l.sortedByDescending { it.time } }
                    }
                    if (allowed && !list.isNullOrEmpty()) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Файлов: ${list.size}", Modifier.weight(1f), fontSize = 14.sp, color = cs.onSurfaceVariant)
                        TextButton({ oldFirst = !oldFirst }) { Icon(Ic.sort, null, Modifier.size(20.dp)); Text(if (oldFirst) "Сначала старые" else "Сначала новые", Modifier.padding(start = 8.dp), fontSize = 15.sp) }
                    }
                    when {
                        !allowed -> Empty("Показать документы на телефоне", "Разрешите доступ к файлам, и DocFlow соберёт здесь все PDF, Word, Excel и PowerPoint. Файлы остаются на телефоне.", "Разрешить доступ", grant)
                        list == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        list.isEmpty() && from == From.TELEGRAM -> Empty("Файлов из Telegram пока нет", "Telegram хранит документы в закрытой папке. Откройте файл в Telegram через DocFlow или сохраните его там в загрузки, и он появится здесь.", null) {}
                        list.isEmpty() -> Empty("Таких файлов нет", "Можно выбрать документ в другой папке или в облаке.", "Открыть файл", onPick)
                        else -> key(filter, from, oldFirst) { Files(list, docs, onOpen, null, { naming = it }) }
                    }
                }
                tab == 2 -> {
                    Text("Инструменты", Modifier.padding(20.dp, 18.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
                    Sheet {
                        LazyColumn(contentPadding = PaddingValues(vertical = 10.dp)) {
                            items(listOf(open, pdf, scan, photo, id, text, table, sign, merge)) { t ->
                                Row(Modifier.fillMaxWidth().clickable { use(t) }.padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceVariant), Alignment.Center) { Icon(t.icon, null, tint = cs.primary) }
                                    Column(Modifier.weight(1f)) { Text(t.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(t.about, fontSize = 14.sp, color = cs.onSurfaceVariant) }
                                    if (!t.ready) Text("Скоро", fontSize = 14.sp, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                else -> {
                    Text("Настройки", Modifier.padding(20.dp, 18.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
                    Sheet { Settings(look, Updates.current(ctx), onSize, onCheck) }
                }
            }
        }
    }
}

@Composable
private fun Chip(name: String, on: Boolean, go: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Text(name, Modifier.clip(CircleShape).background(if (on) cs.primary else cs.surfaceVariant).selectable(on, onClick = go).padding(16.dp, 11.dp), color = if (on) cs.onPrimary else cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun RenameDialog(d: Doc, close: () -> Unit, go: (String) -> Unit) {
    var t by remember(d) { mutableStateOf(d.name.substringBeforeLast('.')) }
    AlertDialog(close, { TextButton({ go(t) }, enabled = t.isNotBlank()) { Text("Переименовать") } }, dismissButton = { TextButton(close) { Text("Отмена") } },
        title = { Text("Новое имя") }, text = { OutlinedTextField(t, { t = it }, singleLine = true, suffix = { Text("." + d.kind.ext) }) })
}

/** Порядок страниц в новом файле равен порядку нажатий. */
@Composable
private fun MergeScreen(phone: List<Doc>?, allowed: Boolean, docs: Docs, picked: List<Doc>, tap: (Doc) -> Unit, grant: () -> Unit, close: () -> Unit, go: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Ic.close, "Закрыть", tint = cs.onBackground) }
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text("Объединить PDF", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
                Text("Нажимайте на файлы в нужном порядке", fontSize = 14.sp, color = cs.onSurfaceVariant)
            }
        }
        Surface(Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), cs.surface) { Column {
            val list = phone?.filter { it.kind == Kind.PDF }
            when {
                !allowed -> Empty("Показать PDF на телефоне", "Разрешите доступ к файлам, чтобы выбрать, что объединить.", "Разрешить доступ", grant)
                list == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> Empty("На телефоне нет PDF", "Сначала отсканируйте или сохраните файлы.", null) {}
                else -> Files(list, docs, tap, null, null, picked)
            }
        } }
        if (allowed) Box(Modifier.fillMaxWidth().background(cs.surface).padding(16.dp, 10.dp)) {
            Button(go, Modifier.fillMaxWidth().height(52.dp), enabled = picked.size > 1) { Text(if (picked.size > 1) "Объединить файлы: ${picked.size}" else "Выберите хотя бы два файла", fontSize = 16.sp) }
        }
    }
}

@Composable
private fun Choice(name: String, on: Boolean, size: Float = 16f, go: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton, onClick = go).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(on, null, Modifier.padding(end = 14.dp)); Text(name, fontSize = size.sp)
    }

@Composable
private fun Settings(look: Look, version: String, onSize: (Size) -> Unit, onCheck: () -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
    val cs = MaterialTheme.colorScheme
    val night = cs.background == look.tint.darkBack
    Text("Цвет", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(10.dp))
    Tint.entries.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { t ->
                val on = look.tint == t; val c = if (night) t.dark else t.light
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { look.tint = t }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(52.dp).border(2.dp, if (on) c else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(c), Alignment.Center) {
                        if (on) Icon(Ic.check, null, tint = if (night) t.darkBack else Color.White)
                    }
                    Line(t.title, 13, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), weight = FontWeight.Normal)
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Spacer(Modifier.height(20.dp))
    Text("Тема", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Night.entries.forEach { n -> Choice(n.title, look.night == n) { look.night = n } }
    Spacer(Modifier.height(20.dp))
    Text("Размер текста", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Text("Меняет меню и списки. Документы остаются как есть.", fontSize = 14.sp, color = cs.onSurfaceVariant)
    Size.entries.forEach { s -> Choice(s.title, look.size == s, 16f * (s.scale ?: 1f)) { onSize(s) } }
    Spacer(Modifier.height(20.dp))
    Text("Приложение", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Версия $version", Modifier.weight(1f), fontSize = 16.sp)
        TextButton(onCheck) { Text("Проверить обновления", fontSize = 15.sp) }
    }
}

@Composable
private fun UpdateCard(u: Update, go: () -> Unit) {
    val r = when (u) { is Update.Found -> u.release; is Update.Loading -> u.release; is Update.Ready -> u.release; Update.None -> return }
    val cs = MaterialTheme.colorScheme
    Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surface).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (u is Update.Ready) "Версия ${r.version} скачана" else "Вышла версия ${r.version}", color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (u is Update.Loading) LinearProgressIndicator({ u.progress }, Modifier.padding(top = 8.dp).fillMaxWidth())
        }
        if (u !is Update.Loading) Button(go, Modifier.padding(start = 12.dp).height(48.dp)) { Text(if (u is Update.Ready) "Установить" else "Обновить", fontSize = 15.sp) }
    }
}

@Composable
private fun Search(q: String, set: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.padding(16.dp, 12.dp).fillMaxWidth().height(50.dp).clip(CircleShape).background(cs.surface).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.search, null, tint = cs.onSurfaceVariant); Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text("Поиск по файлам", color = cs.onSurfaceVariant, fontSize = 16.sp)
            BasicTextField(q, set, Modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface, fontSize = 16.sp), cursorBrush = SolidColor(cs.primary))
        }
        if (q.isNotEmpty()) IconButton({ set("") }) { Icon(Ic.close, "Очистить", tint = cs.onSurfaceVariant) }
    }
}

@Composable
private fun ToolButton(t: Tool, m: Modifier, go: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(m.clip(RoundedCornerShape(18.dp)).clickable(onClick = go).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(cs.surface), Alignment.Center) { Icon(t.icon, null, Modifier.size(26.dp), cs.primary) }
        Text(t.name, Modifier.padding(top = 6.dp).heightIn(min = 34.dp), color = cs.onBackground, fontSize = label(13, 15.5f), lineHeight = label(16, 19f), fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Sheet(content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxSize(), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), MaterialTheme.colorScheme.surface) { Column(content = content) }

@Composable
private fun Empty(title: String, about: String, action: String?, go: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(32.dp, 36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
) {
    Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, textAlign = TextAlign.Center)
    if (action != null) Button(go, Modifier.padding(top = 8.dp).height(50.dp)) { Text(action, fontSize = 16.sp) }
}

@Composable
private fun Files(list: List<Doc>, docs: Docs, onOpen: (Doc) -> Unit, onForget: ((Doc) -> Unit)?, onRename: ((Doc) -> Unit)?, picked: List<Doc>? = null) = LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
    items(list, key = { it.uri }) { d ->
        var menu by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().clickable { onOpen(d) }.padding(start = 20.dp, top = 7.dp, bottom = 7.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Preview(d); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name.substringBeforeLast('.'), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(d.kind.title, d.from?.title, whenText(d.time)).joinToString(", "), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val can = onRename != null && docs.canRename(d)
            if (onForget != null || can) Box {
                IconButton({ menu = true }) { Icon(Ic.more, "Действия с файлом ${d.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(menu, { menu = false }) {
                    if (can) DropdownMenuItem({ Text("Переименовать") }, { menu = false; onRename?.invoke(d) })
                    if (onForget != null) DropdownMenuItem({ Text("Убрать из недавних") }, { menu = false; onForget(d) })
                }
            }
            if (picked != null) {
                val i = picked.indexOf(d); val cs = MaterialTheme.colorScheme
                Box(Modifier.padding(end = 14.dp).size(30.dp).clip(CircleShape).background(if (i < 0) Color.Transparent else cs.primary).border(2.dp, if (i < 0) cs.onSurfaceVariant else cs.primary, CircleShape), Alignment.Center) {
                    if (i >= 0) Text("${i + 1}", color = cs.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private val thumbs = android.util.LruCache<String, ImageBitmap>(60)

/** Мини-страница: у PDF настоящая первая страница, у остальных рисунок по типу файла. */
@Composable
private fun Preview(d: Doc) {
    val ctx = LocalContext.current
    val key = d.uri
    val img by produceState(thumbs[key], key) {
        if (value == null && d.kind == Kind.PDF) value = withContext(Dispatchers.IO) {
            runCatching {
                ctx.contentResolver.openFileDescriptor(Uri.parse(d.uri), "r")!!.use { fd ->
                    PdfRenderer(fd).use { r -> r.openPage(0).use { p ->
                        val w = 140; val b = Bitmap.createBitmap(w, (w.toLong() * p.height / p.width).toInt().coerceIn(40, 400), Bitmap.Config.ARGB_8888)
                        b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b.asImageBitmap()
                    } }
                }
            }.getOrNull()?.also { thumbs.put(key, it) }
        }
    }
    val shape = RoundedCornerShape(3.dp)
    val m = Modifier.size(46.dp, 60.dp).clip(shape).background(Color.White).border(1.dp, Color(0x29000000), shape)
    img?.let { Image(it, null, m, Alignment.TopCenter, ContentScale.Crop); return }
    Canvas(m) {
        val u = size.width / 46
        fun bar(x: Float, y: Float, w: Float, h: Float, c: Color) = drawRect(c, Offset(x * u, y * u), Area(w * u, h * u))
        val grey = Color(0xFFA9AABD)
        when (d.kind) {
            Kind.EXCEL -> {
                bar(0f, 0f, 46f, 10f, Color(0xFF1B7A46))
                for (y in 20..50 step 10) bar(0f, y.toFloat(), 46f, 1f, Color(0xFFB9CDBF))
                bar(15f, 10f, 1f, 50f, Color(0xFFB9CDBF)); bar(30f, 10f, 1f, 50f, Color(0xFFB9CDBF))
            }
            Kind.SLIDES -> { bar(0f, 14f, 46f, 32f, Color(0xFFB04E0C)); bar(6f, 23f, 22f, 3f, Color.White); bar(6f, 31f, 14f, 3f, Color.White) }
            else -> {
                bar(0f, 0f, 46f, 4f, if (d.kind == Kind.WORD) Color(0xFF2459B8) else Color(0xFFC4352B)); bar(12f, 11f, 22f, 3f, Color(0xFF33334D))
                listOf(32f, 32f, 22f, 32f, 28f).forEachIndexed { i, w -> bar(7f, 20f + i * 7, w, 2f, grey) }
            }
        }
    }
}
