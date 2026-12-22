package kz.docflow.app

import android.content.Context
import android.content.Intent
import android.net.Uri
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

data class Doc(val name: String, val uri: String, val kind: Kind, val time: Long)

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
        inbox.mkdirs()
        val f = File(inbox, "${System.currentTimeMillis()}_${safe(d.name)}")
        copy(Uri.parse(d.uri), f)
        // Тот же файл открыли ещё раз: вторая копия не нужна.
        val same = inbox.listFiles().orEmpty().find { it != f && it.name.substringAfter('_') == safe(d.name) && it.length() == f.length() && it.readBytes().contentEquals(f.readBytes()) }
        if (same != null) f.delete()
        return d.copy(uri = Uri.fromFile(same ?: f).toString())
    }

    /** Рабочая копия для показа и отправки. */
    fun local(d: Doc): File {
        val dir = File(ctx.cacheDir, "open").apply { deleteRecursively(); mkdirs() }
        val name = safe(d.name).let { if (it.endsWith("." + d.kind.ext, true)) it else it + "." + d.kind.ext }
        return File(dir, name).also { copy(Uri.parse(d.uri), it) }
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
        return out
    }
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
