package kz.docflow.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class Box(var l: Int, var t: Int, var r: Int, var b: Int) {
    val w get() = r - l + 1
    val h get() = b - t + 1
    val cx get() = (l + r) / 2f
    val cy get() = (t + b) / 2f
    fun add(o: Box) { l = min(l, o.l); t = min(t, o.t); r = max(r, o.r); b = max(b, o.b) }
    fun copy() = Box(l, t, r, b)
}
class Cell(val row: Int, val col: Int, val box: Box)

/** Ищет на снимке таблицу: где строки, столбцы и ячейки. Текст читает уже распознаватель, по одной ячейке. */
class Grid(gray: ByteArray, private val w: Int, private val h: Int) {
    /** Снимок с выровненным светом и без линий таблицы. */
    val clean = ByteArray(w * h)
    val cells: List<Cell>
    /** Обычная высота строчной буквы в точках. */
    var letter = 0f; private set
    private val faint = BooleanArray(w * h)

    init {
        val ink = flatten(gray)
        val mark = IntArray(w * h); val parts = parts(ink, mark)
        val sizes = parts.map { it.h }.filter { it in 6..h / 10 }.sorted()
        letter = if (sizes.isEmpty()) 0f else sizes[sizes.size / 2].toFloat()
        val lines = parts.map { it.w > w * .25f && it.h > 3 * letter || it.w > 8 * letter && it.h < max(letter, it.w * .04f) || it.h > 5 * letter }
        val frame = BooleanArray(w * h) { mark[it] > 0 && lines[mark[it] - 1] }
        val text = parts.filterIndexed { i, b -> !lines[i] && b.h < 4 * letter }
        cells = if (letter == 0f) emptyList() else {
            val more = frame.copyOf().also { runs(it, 1, w, w, h); runs(it, w, h, 1, w); bound(it) }
            val inside = holes(more)
            if (inside.size >= 4) { wipe(more); framed(inside, words(text)) } else { wipe(frame); loose(words(text)) }
        }
    }

    private fun flatten(g: ByteArray): BooleanArray {
        val s = IntArray((w + 1) * (h + 1)) // сумма может переполниться, но разность по окну остаётся верной
        for (y in 0 until h) { var run = 0; for (x in 0 until w) { run += g[y * w + x].toInt() and 255; s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + run } }
        val k = max(12, max(w, h) / 45); val ink = BooleanArray(w * h)
        for (y in 0 until h) { val a = max(0, y - k); val b = min(h, y + k + 1)
            for (x in 0 until w) { val c = max(0, x - k); val d = min(w, x + k + 1)
                val m = (s[b * (w + 1) + d] - s[a * (w + 1) + d] - s[b * (w + 1) + c] + s[a * (w + 1) + c]).toFloat() / ((b - a) * (d - c))
                val v = (g[y * w + x].toInt() and 255) / max(m, 1f)
                ink[y * w + x] = v < .84f; faint[y * w + x] = v < .94f; clean[y * w + x] = (((v - .35f) / .55f).coerceIn(0f, 1f) * 255).toInt().toByte()
            } }
        return ink
    }

    /** Связные пятна. mark получает номер пятна для каждой точки. */
    private fun parts(on: BooleanArray, mark: IntArray, diagonal: Boolean = true): List<Box> {
        val out = ArrayList<Box>(); var stack = IntArray(4096)
        for (p in on.indices) if (on[p] && mark[p] == 0) {
            val b = Box(p % w, p / w, p % w, p / w); out += b; val id = out.size; var n = 0; stack[n++] = p; mark[p] = id
            while (n > 0) {
                val q = stack[--n]; val x = q % w; val y = q / w
                b.l = min(b.l, x); b.r = max(b.r, x); b.t = min(b.t, y); b.b = max(b.b, y)
                for (dy in -1..1) for (dx in -1..1) {
                    if (!diagonal && dx != 0 && dy != 0) continue
                    val i = x + dx; val j = y + dy; if (i < 0 || j < 0 || i >= w || j >= h) continue
                    val z = j * w + i; if (on[z] && mark[z] == 0) { mark[z] = id; if (n == stack.size) stack = stack.copyOf(n * 2); stack[n++] = z }
                }
            }
        }
        return out
    }

    /** Бледная линия под текстом рвётся. Ищем длинные ровные отрезки: в буквах таких не бывает. */
    private fun runs(frame: BooleanArray, step: Int, n: Int, next: Int, m: Int) {
        val need = (3.2f * letter).toInt()
        for (j in 0 until m) { var from = 0
            for (i in 0..n) if (i == n || !faint[j * next + i * step]) { if (i - from >= need) for (k in from until i) frame[j * next + k * step] = true; from = i + 1 }
        }
    }

    /** Рамка всегда большая и связная. Отдельные чёрточки внутри ячеек оказываются частями букв. */
    private fun bound(frame: BooleanArray) {
        val mark = IntArray(w * h); val big = parts(wide(frame, 2), mark).map { it.w > w * .2f && it.h > 3 * letter || it.w > w * .4f }
        for (p in frame.indices) if (frame[p] && !big[mark[p] - 1]) frame[p] = false
    }

    private fun wide(m: BooleanArray, k: Int): BooleanArray {
        val a = BooleanArray(w * h); val o = BooleanArray(w * h)
        for (p in m.indices) if (m[p]) { val x = p % w; for (i in max(0, x - k)..min(w - 1, x + k)) a[p - x + i] = true }
        for (p in a.indices) if (a[p]) { val y = p / w; for (j in max(0, y - k)..min(h - 1, y + k)) o[p + (j - y) * w] = true }
        return o
    }
    private fun wipe(frame: BooleanArray) { val m = wide(frame, 2); for (p in m.indices) if (m[p]) clean[p] = -1 }

    /** Ячейки таблицы с рамкой: замкнутые светлые области внутри линий. */
    private fun holes(frame: BooleanArray): List<Box> {
        val m = wide(frame, 2); for (p in m.indices) m[p] = !m[p]
        return parts(m, IntArray(w * h), false).filter { it.l > 0 && it.t > 0 && it.r < w - 1 && it.b < h - 1 && it.w > letter && it.h > letter }
    }

    /** Буквы собираем в слова и фразы: внутри фразы промежутки меньше, чем между столбцами. */
    private fun words(text: List<Box>): List<Box> {
        val list = text.filter { it.w > 1 && it.h > 1 }.sortedBy { it.l }; val up = IntArray(list.size) { it }
        fun top(i: Int): Int { var k = i; while (up[k] != k) { up[k] = up[up[k]]; k = up[k] }; return k }
        for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]; val b = list[j]; val gap = b.l - a.r; if (gap > w / 8 + letter) {
                if (gap > w / 2) break
                continue
            }
            val over = min(a.b, b.b) - max(a.t, b.t)
            val near = gap < 1.15f * letter && over > .45f * min(a.h, b.h) || gap < .9f * letter && (abs(a.b - b.b) < .5f * letter) || gap < 0 && -over < .45f * letter
            if (near) up[top(j)] = top(i)
        }
        val out = HashMap<Int, Box>()
        list.forEachIndexed { i, b -> val k = top(i); out[k]?.add(b) ?: out.put(k, b.copy()) }
        return out.values.filter { it.w > .5f * letter && it.h > .3f * letter || it.h > .7f * letter }
    }

    /** Наклон листа: насколько сосед справа выше или ниже. */
    private fun slope(list: List<Box>, y: (Box) -> Float): Float {
        val s = list.mapNotNull { a -> list.filter { it.l > a.r && min(a.b, it.b) - max(a.t, it.t) > .5f * min(a.h, it.h) }.minByOrNull { it.l }?.let { (y(it) - y(a)) / (it.cx - a.cx) } }.sorted()
        return if (s.isEmpty()) 0f else s[s.size / 2]
    }
    private fun groups(v: List<Float>, gap: Float): (Float) -> Int {
        val s = v.sorted(); val cuts = s.zipWithNext().filter { (a, b) -> b - a > gap }.map { (a, b) -> (a + b) / 2 }
        return { x -> cuts.count { it < x } }
    }

    private fun framed(boxes: List<Box>, words: List<Box>): List<Cell> {
        val k = slope(boxes) { it.t.toFloat() }
        val down = boxes.mapNotNull { a -> boxes.filter { it.t > a.b && min(a.r, it.r) - max(a.l, it.l) > .6f * max(a.w, it.w) }.minByOrNull { it.t }?.let { (it.l - a.l).toFloat() / (it.cy - a.cy) } }.sorted()
        val q = if (down.isEmpty()) 0f else down[down.size / 2]
        fun y(b: Box) = b.t - k * b.l
        fun x(b: Box) = b.l - q * b.t
        val row = groups(boxes.map(::y), .5f * boxes.minOf { it.h }); val col = groups(boxes.map(::x), .5f * boxes.minOf { it.w })
        val all = Box(boxes.minOf { it.l }, boxes.minOf { it.t }, boxes.maxOf { it.r }, boxes.maxOf { it.b })
        val out = words.filter { it.cy < all.t || it.cy > all.b }
        val above = lines(out.filter { it.cy < all.t }); val below = lines(out.filter { it.cy > all.b })
        val last = above.size + boxes.maxOf { row(y(it)) } + 1
        return above.mapIndexed { i, b -> Cell(i, 0, b) } + boxes.map { Cell(above.size + row(y(it)), col(x(it)), it) } + below.mapIndexed { i, b -> Cell(last + i, 0, b) }
    }
    private fun lines(l: List<Box>): List<Box> {
        if (l.isEmpty()) return l
        val k = slope(l) { it.cy }; val row = groups(l.map { it.cy - k * it.cx }, .9f * letter)
        return l.groupBy { row(it.cy - k * it.cx) }.toSortedMap().values.map { g -> g[0].copy().also { b -> g.forEach(b::add) } }
    }

    /** Таблица без рамки: столбцы разделяет пустое место, общее почти для всех строк. */
    private fun loose(words: List<Box>): List<Cell> {
        if (words.isEmpty()) return emptyList()
        val k = slope(words) { it.cy }; val row = groups(words.map { it.cy - k * it.cx }, .9f * letter)
        val rows = words.groupBy { row(it.cy - k * it.cx) }
        val busy = IntArray(w); val many = rows.values.filter { it.size > 1 }
        many.forEach { r -> r.forEach { b -> for (x in b.l..b.r) busy[x]++ } }
        val free = many.size / 20; val cols = ArrayList<Box>(); var from = -1; var idle = 0
        for (x in 0..w) {
            if (x < w && busy[x] > free) { if (from < 0) from = x; idle = 0 }
            else if (from >= 0 && (++idle > .7f * letter || x == w)) { cols += Box(from, 0, x - idle, 0); from = -1; idle = 0 }
        }
        // Заголовок прижат влево, а числа вправо: это один столбец, раз они ни разу не встретились в строке.
        fun hits(b: Box, c: Box) = min(b.r, c.r) >= max(b.l, c.l)
        var i = 0
        while (i + 1 < cols.size) if (many.none { r -> r.any { hits(it, cols[i]) } && r.any { hits(it, cols[i + 1]) } }) cols[i].add(cols.removeAt(i + 1)) else i++
        fun col(b: Box) = cols.indices.maxByOrNull { min(b.r, cols[it].r) - max(b.l, cols[it].l) } ?: 0
        return rows.toSortedMap().flatMap { (y, r) ->
            if (r.size == 1 && (cols.isEmpty() || r[0].w > cols[col(r[0])].w * 1.2f)) listOf(Cell(y, 0, r[0]))
            else r.groupBy(::col).map { (c, g) -> Cell(y, c, g[0].copy().also { b -> g.forEach(b::add) }) }
        }
    }

    /** Сколько строк текста внутри ячейки. */
    fun lines(c: Cell): Int {
        var n = 0; var run = 0; val b = c.box
        for (y in b.t..b.b + 1) { if (y <= b.b && (b.l..b.r).any { (clean[y * w + it].toInt() and 255) < 110 }) run++ else { if (run > .6f * letter) n++; run = 0 } }
        return n
    }

    /** Есть ли в ячейке что читать. */
    fun blank(c: Cell): Boolean { var n = 0; for (y in c.box.t..c.box.b) for (x in c.box.l..c.box.r) if ((clean[y * w + x].toInt() and 255) < 110) n++; return n < letter * letter * .08f }
}
