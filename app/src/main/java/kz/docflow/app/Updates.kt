package kz.docflow.app

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version: String, val url: String, val size: Long, val sha256: String)

/** Обновления из релизов GitHub и загрузка файлов с проверкой. Только здесь приложение выходит в интернет. */
object Updates {
    private const val LATEST = "https://api.github.com/repos/MarlenGO/DocFlow/releases/latest"

    fun current(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

    /** Новая версия или null, если установлена последняя. */
    fun check(c: Context): Release? {
        val h = connect(LATEST)
        try {
            if (h.responseCode == 404) return null // релизов ещё нет
            check(h.responseCode == 200) { "GitHub ответил ${h.responseCode}" }
            return parse(h.inputStream.bufferedReader().readText())?.takeIf { newer(it.version, current(c)) }
        } finally { h.disconnect() }
    }

    fun parse(json: String): Release? {
        val o = JSONObject(json)
        val a = o.getJSONArray("assets")
        val apk = (0 until a.length()).map { a.getJSONObject(it) }.find { it.getString("name").endsWith(".apk") } ?: return null
        val url = apk.getString("browser_download_url")
        val hash = apk.optString("digest").removePrefix("sha256:")
        if (!url.startsWith("https://github.com/MarlenGO/DocFlow/") || hash.length != 64) return null
        return Release(o.getString("tag_name").removePrefix("v"), url, apk.getLong("size"), hash)
    }

    fun newer(a: String, b: String): Boolean {
        fun parts(s: String) = s.split('.').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    fun download(c: Context, r: Release, progress: (Float) -> Unit): File {
        val f = File(File(c.cacheDir, "update").apply { deleteRecursively(); mkdirs() }, "DocFlow-${r.version}.apk")
        fetch(r.url, r.sha256, f) { progress(it.toFloat() / r.size) }
        return f
    }

    /** Скачать файл и убедиться, что пришло именно то, что ждали. */
    fun fetch(url: String, sha256: String, f: File, progress: (Long) -> Unit) {
        val h = connect(url)
        val sum = MessageDigest.getInstance("SHA-256")
        try {
            check(h.responseCode == 200) { "GitHub ответил ${h.responseCode}" }
            h.inputStream.use { i -> f.outputStream().use { o ->
                val b = ByteArray(65536); var done = 0L
                while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); sum.update(b, 0, n); done += n; progress(done) }
            } }
        } finally { h.disconnect() }
        if (sum.digest().joinToString("") { "%02x".format(it) } != sha256) { f.delete(); error("Скачанный файл повреждён") }
    }

    /** Установку подтверждает сам Android; он же проверяет, что подпись совпадает с установленной версией. */
    fun install(c: Context, f: File) {
        val u = FileProvider.getUriForFile(c, "kz.docflow.app.files", f)
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun connect(u: String) = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15000; readTimeout = 30000; setRequestProperty("User-Agent", "DocFlow"); setRequestProperty("Accept", "application/vnd.github+json, */*")
    }
}
