package kz.docflow.app

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Новая книга Excel из распознанных таблиц. Каждый снимок ложится на свой лист. */
object Sheets {
    private val number = Regex("-?(\\d{1,3}([ \u00a0]\\d{3})+|\\d{1,11})([.,]\\d{1,4})?")

    /** Число или null. Номера вроде 007 и длинные ИИН остаются текстом: у числа пропали бы нули. */
    fun num(s: String): Double? {
        if (!number.matches(s)) return null
        val n = s.replace(Regex("[ \u00a0]"), "").replace(',', '.')
        return if (n.removePrefix("-").let { it.length > 1 && it[0] == '0' && it[1] != '.' }) null else n.toDoubleOrNull()
    }

    /** Лист: строка и столбец (с нуля) → текст. */
    fun write(f: File, sheets: List<Map<Pair<Int, Int>, String>>) = ZipOutputStream(f.outputStream().buffered()).use { z ->
        fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n$s").toByteArray()); z.closeEntry() }
        val x = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""; val o = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"; val pack = "http://schemas.openxmlformats.org/package/2006"
        val ids = sheets.indices.map { it + 1 }
        put("[Content_Types].xml", "<Types xmlns=\"$pack/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$o.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"$o.styles+xml\"/>${ids.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet$it.xml\" ContentType=\"$o.worksheet+xml\"/>" }}</Types>")
        put("_rels/.rels", "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
        put("xl/workbook.xml", "<workbook $x xmlns:r=\"$rel\"><sheets>${ids.joinToString("") { "<sheet name=\"Страница $it\" sheetId=\"$it\" r:id=\"rId$it\"/>" }}</sheets></workbook>")
        put("xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"$pack/relationships\">${ids.joinToString("") { "<Relationship Id=\"rId$it\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet$it.xml\"/>" }}<Relationship Id=\"rId${ids.size + 1}\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>")
        val line = listOf("left", "right", "top", "bottom").joinToString("") { "<$it style=\"thin\"><color auto=\"1\"/></$it>" }
        fun xf(fmt: Int, border: Int) = "<xf numFmtId=\"$fmt\" fontId=\"0\" fillId=\"0\" borderId=\"$border\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"${if (fmt == 0 || fmt == 49) " wrapText=\"${border}\"" else ""}/></xf>"
        // 0 текст вне таблицы, 1 текст, 2 число, 3 с разрядами, 4 с копейками, 5 с разрядами и копейками
        put("xl/styles.xml", "<styleSheet $x><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border><border>$line<diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"6\">${xf(0, 0)}${xf(49, 1)}${xf(1, 1)}${xf(3, 1)}${xf(2, 1)}${xf(4, 1)}</cellXfs></styleSheet>")
        sheets.forEachIndexed { i, cells ->
            val rows = cells.entries.groupBy { it.key.first }.toSortedMap(); val last = cells.keys.maxOfOrNull { it.second } ?: 0
            val table = rows.filter { it.value.size > 1 }.keys
            val cols = (0..last).joinToString("") { c -> val w = (cells.filter { it.key.second == c && it.key.first in table }.maxOfOrNull { e -> e.value.lines().maxOf { it.length } } ?: 8) * 1.15 + 2; "<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"${w.coerceIn(6.0, 60.0)}\" customWidth=\"1\"/>" }
            val body = rows.entries.joinToString("") { (r, l) ->
                val have = l.associate { it.key.second to it.value }; val inside = r in table
                "<row r=\"${r + 1}\">" + (if (inside) (0..last).toList() else have.keys.sorted()).joinToString("") { c ->
                    val at = "${name(c)}${r + 1}"; val t = have[c].orEmpty(); val n = num(t)
                    when {
                        t.isEmpty() -> "<c r=\"$at\" s=\"1\"/>"
                        n != null && inside -> "<c r=\"$at\" s=\"${2 + (if (t.any { it == ' ' || it == '\u00a0' }) 1 else 0) + (if (t.any { it == ',' || it == '.' }) 2 else 0)}\"><v>${java.math.BigDecimal(n.toString()).stripTrailingZeros().toPlainString()}</v></c>"
                        else -> "<c r=\"$at\" s=\"${if (inside) 1 else 0}\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${t.filter { it == '\n' || it >= ' ' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")}</t></is></c>"
                    }
                } + "</row>"
            }
            put("xl/worksheets/sheet${i + 1}.xml", "<worksheet $x><cols>$cols</cols><sheetData>$body</sheetData></worksheet>")
        }
    }
    private fun name(c: Int): String = if (c < 26) "${'A' + c}" else name(c / 26 - 1) + ('A' + c % 26)
}
