package kz.docflow.app

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Kind(val title: String, val ext: String, val mime: String) {
    PDF("PDF", "pdf", "application/pdf"),
    WORD("Word", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    EXCEL("Excel", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    SLIDES("PowerPoint", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");

    companion object {
        fun of(name: String, mime: String? = null) =
            entries.find { name.endsWith("." + it.ext, true) } ?: entries.find { it.mime == mime }
    }
}

/** Откуда пришёл файл. Папки: где приложение хранит документы. */
enum class From(val title: String, val mark: String, val word: String) { WHATSAPP("WhatsApp", "w", "whatsapp"), TELEGRAM("Telegram", "t", "telegram") }

data class Doc(val name: String, val uri: String, val kind: Kind, val time: Long) {
    val from: From? by lazy {
        val s = Uri.decode(uri).replace('\\', '/'); val dir = s.substringBeforeLast('/').lowercase(); val file = s.substringAfterLast('/')
        From.entries.find { dir.contains(it.word) } ?: From.entries.find { dir.endsWith("/inbox") && Regex("\\d+${it.mark}_.*").matches(file) }
    }
    /** Файл из папки самого мессенджера: его не меняем, иначе испортится файл в чате. */
    val foreign get() = Uri.decode(uri).replace('\\', '/').contains("/Android/")
}

/** Недавние файлы и доступ к содержимому. Всё хранится только на телефоне. */
class Docs(private val ctx: Context) {
    private val store = File(ctx.filesDir, "recents.json")
    private val inbox = File(ctx.filesDir, "inbox")

    fun recents(): List<Doc> = runCatching {
        val a = JSONArray(store.readText())
        (0 until a.length()).map { a.getJSONObject(it) }
            .map { Doc(it.getString("name"), it.getString("uri"), Kind.valueOf(it.getString("kind")), it.getLong("time")) }
    }.getOrDefault(emptyList())

    private fun save(list: List<Doc>) = store.writeText(JSONArray(list.map {
        JSONObject().put("name", it.name).put("uri", it.uri).put("kind", it.kind.name).put("time", it.time)
    }).toString())

    fun remember(d: Doc) {
        val old = recents().filter { it.uri != d.uri }
        save((listOf(d.copy(time = System.currentTimeMillis())) + old).take(50))
    }

    fun forget(d: Doc) {
        save(recents().filter { it.uri != d.uri })
        val f = Uri.parse(d.uri).path?.let(::File)
        if (f != null && f.parentFile == inbox) f.delete()
    }

    fun describe(uri: Uri): Doc? {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Документ"
        if (uri.scheme == "content") runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.let { n -> name = n }
            }
        }
        val kind = Kind.of(name, runCatching { ctx.contentResolver.getType(uri) }.getOrNull()) ?: return null
        return Doc(name, uri.toString(), kind, System.currentTimeMillis())
    }

    /** Файл из WhatsApp или почты доступен один раз, поэтому сохраняем копию у себя. */
    fun keep(d: Doc): Doc {
        onDisk(d)?.let { return d.copy(uri = Uri.fromFile(it).toString()) }
        inbox.mkdirs()
        val f = File(inbox, "${System.currentTimeMillis()}${From.entries.find { Uri.parse(d.uri).authority.orEmpty().contains(it.word) }?.mark.orEmpty()}_${safe(d.name)}")
        copy(Uri.parse(d.uri), f)
        // Тот же файл открыли ещё раз: вторая копия не нужна.
        val same = inbox.listFiles().orEmpty().find { it != f && it.name.substringAfter('_') == safe(d.name) && it.length() == f.length() && it.readBytes().contentEquals(f.readBytes()) }
        if (same != null) f.delete()
        return d.copy(uri = Uri.fromFile(same ?: f).toString())
    }

    /** Файл из проводника лежит на телефоне: находим его самого, чтобы правка сохранялась в него, а не в копию. */
    private fun onDisk(d: Doc): File? = runCatching {
        if (!hasFiles(ctx)) return null
        val uri = Uri.parse(d.uri); val root = Environment.getExternalStorageDirectory().canonicalFile
        val parts = uri.pathSegments.flatMap { it.split('/') }.filter { it.isNotEmpty() }
        val f = (parts.indices.map { File(root, parts.drop(it).joinToString("/")) } + File(uri.path ?: "")).map { it.canonicalFile }
            .find { it.startsWith(root) && !it.startsWith(File(root, "Android")) && it.isFile } ?: return null
        // Адрес прислало чужое приложение, поэтому сверяем содержимое.
        val same = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.contentEquals(f.readBytes())
        f.takeIf { same }
    }.getOrNull()

    enum class Saved { SAME, INBOX, COPY }

    /** Записать правку. Если исходный файл закрыт от записи, правка не пропадает: сохраняем копию рядом с документами. */
    fun write(d: Doc, b: ByteArray): Pair<Doc, Saved> {
        require(b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte())
        val uri = Uri.parse(d.uri)
        return runCatching {
            if (d.foreign) {
                inbox.mkdirs(); val f = File(inbox, "${System.currentTimeMillis()}${d.from?.mark.orEmpty()}_${safe(d.name)}"); f.writeBytes(b)
                d.copy(uri = Uri.fromFile(f).toString()) to Saved.INBOX
            } else if (uri.scheme == "file") { val f = File(uri.path!!); replace(f, b); d to if (f.parentFile == inbox) Saved.INBOX else Saved.SAME }
            else {
                ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(b) }; d to Saved.SAME }
        }.getOrElse { create(d.name.substringBeforeLast('.') + " (изменён)", d.kind) { o -> o.writeBytes(b) } to Saved.COPY }
    }

    /** Сначала пишем рядом, потом подменяем: сбой посередине не испортит документ. */
    private fun replace(f: File, b: ByteArray) {
        check(f.exists() && f.canWrite())
        val t = File(f.parentFile, ".docflow-${f.name}")
        if (runCatching { t.writeBytes(b); t.renameTo(f) }.getOrDefault(false)) return
        t.delete(); f.writeBytes(b)
    }

    fun canRename(d: Doc) = !d.foreign && Uri.parse(d.uri).scheme == "file"

    /** Переименовать файл на диске. Возвращает null, если имя занято или файл закрыт. */
    fun rename(d: Doc, name: String): Doc? {
        val f = File(Uri.parse(d.uri).path!!); val n = safe(name.trim()).trimStart('.') + "." + d.kind.ext
        val mine = f.parentFile == inbox
        val to = File(f.parentFile, if (mine) f.name.substringBefore('_') + "_" + n else n)
        if (to.exists() && !to.name.equals(f.name, true) || !f.renameTo(to)) return null
        if (!mine) MediaScannerConnection.scanFile(ctx, arrayOf(f.path, to.path), null, null)
        val new = d.copy(name = n, uri = Uri.fromFile(to).toString())
        save(recents().map { if (it.uri == d.uri) it.copy(name = n, uri = new.uri) else it })
        return new
    }

    /* Черновики: несохранённая правка, которая переживёт закрытие приложения системой. */
    private val drafts = File(ctx.filesDir, "drafts")
    private fun slot(d: Doc) = d.uri.hashCode().toUInt().toString(16)
    @Synchronized fun keepDraft(d: Doc, b: ByteArray) {
        drafts.mkdirs(); File(drafts, slot(d) + ".bin").writeBytes(b)
        File(drafts, slot(d) + ".json").writeText(JSONObject().put("name", d.name).put("uri", d.uri).put("kind", d.kind.name).put("time", System.currentTimeMillis()).toString())
    }
    @Synchronized fun dropDraft(d: Doc) { for (x in listOf("json", "bin")) File(drafts, slot(d) + "." + x).delete() }
    @Synchronized fun draft(): Doc? = drafts.listFiles { f -> f.extension == "json" }.orEmpty().firstNotNullOfOrNull { f ->
        runCatching { JSONObject(f.readText()).let { Doc(it.getString("name"), it.getString("uri"), Kind.valueOf(it.getString("kind")), it.getLong("time")) } }.getOrNull()
    }
    fun draftBytes(d: Doc): ByteArray = File(drafts, slot(d) + ".bin").readBytes()

    /** Новый файл в папке «Документы/DocFlow», а если туда нельзя, то внутри приложения. */
    fun create(name: String, k: Kind, fill: (File) -> Unit): Doc {
        val public = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "DocFlow")
        fun put(dir: File): File {
            dir.mkdirs(); val n = safe(name); var f = File(dir, "$n.${k.ext}"); var i = 2
            while (f.exists()) f = File(dir, "$n ${i++}.${k.ext}")
            return f.also(fill)
        }
        val f = runCatching { put(public) }.getOrElse { put(File(ctx.filesDir, "made")) }
        if (f.startsWith(public)) MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf(k.mime), null)
        return Doc(f.name, Uri.fromFile(f).toString(), k, System.currentTimeMillis())
    }

    /** Рабочая копия для показа и отправки. */
    fun local(d: Doc, draft: Boolean = false): File {
        val dir = File(ctx.cacheDir, "open").apply { deleteRecursively(); mkdirs() }
        val name = safe(d.name).let { if (it.endsWith("." + d.kind.ext, true)) it else it + "." + d.kind.ext }
        return File(dir, name).also { if (draft) it.writeBytes(draftBytes(d)) else copy(Uri.parse(d.uri), it) }
    }

    fun share(f: File, k: Kind) {
        val u = FileProvider.getUriForFile(ctx, "kz.docflow.app.files", f)
        val i = Intent(Intent.ACTION_SEND).setType(k.mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(null, u)
        ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private fun safe(n: String) = n.replace(Regex("[\\\\/:*?\"<>|]"), "_").takeLast(100)

    private fun copy(from: Uri, to: File) {
        (ctx.contentResolver.openInputStream(from) ?: error("Файл недоступен")).use { i -> to.outputStream().use { i.copyTo(it) } }
    }

    /** Все документы на телефоне: система уже ведёт их список. */
    fun onPhone(): List<Doc> {
        val c = MediaStore.Files.FileColumns.DISPLAY_NAME
        val out = ArrayList<Doc>()
        ctx.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            arrayOf(c, MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.DATE_MODIFIED),
            Kind.entries.joinToString(" OR ") { "$c LIKE ?" }, Kind.entries.map { "%." + it.ext }.toTypedArray(),
            MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC"
        )?.use { q ->
            while (q.moveToNext()) {
                val name = q.getString(0) ?: continue
                val path = q.getString(1) ?: continue
                if (name.startsWith("~$") || name.startsWith(".")) continue
                out += Doc(name, Uri.fromFile(File(path)).toString(), Kind.of(name) ?: continue, q.getLong(2) * 1000)
            }
        }
        // WhatsApp и Telegram прячут свои папки от общего списка, поэтому обходим их сами.
        val root = Environment.getExternalStorageDirectory()
        val seen = out.mapTo(HashSet()) { it.uri }
        val dirs = listOf(File(root, "WhatsApp"), File(root, "Telegram"), File(root, "Download/Telegram")) +
            File(root, "Android/media").listFiles().orEmpty().filter { f -> From.entries.any { f.name.contains(it.word, true) } }
        dirs.forEach { dir -> dir.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.forEach { f ->
            val u = Uri.fromFile(f).toString(); val k = Kind.of(f.name)
            if (k != null && seen.add(u)) out += Doc(f.name, u, k, f.lastModified())
        } }
        // Файлы, открытые прямо из чата. Если такой же уже найден в папке мессенджера, второй раз не показываем.
        val have = out.mapTo(HashSet()) { it.name to size(it) }
        inbox.listFiles().orEmpty().forEach { f ->
            val name = f.name.substringAfter('_'); val k = Kind.of(name)
            if (k != null && (name to f.length()) !in have) out += Doc(name, Uri.fromFile(f).toString(), k, f.lastModified())
        }
        return out.sortedByDescending { it.time }
    }
    private fun size(d: Doc) = File(Uri.decode(d.uri.removePrefix("file://"))).length()
}

fun whenText(t: Long): String {
    val ru = Locale.forLanguageTag("ru")
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val sameYear = now[Calendar.YEAR] == c[Calendar.YEAR]
    val days = if (sameYear) now[Calendar.DAY_OF_YEAR] - c[Calendar.DAY_OF_YEAR] else 99
    return when (days) {
        0 -> "сегодня, " + SimpleDateFormat("HH:mm", ru).format(Date(t))
        1 -> "вчера"
        else -> SimpleDateFormat(if (sameYear) "d MMMM" else "d MMMM yyyy", ru).format(Date(t))
    }
}
