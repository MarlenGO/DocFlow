package kz.docflow.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SheetsTest {
    @Test fun numbersAndNotNumbers() {
        assertEquals(1850.0, Sheets.num("1 850")!!, 0.0); assertEquals(95.5, Sheets.num("95,50")!!, 0.0); assertEquals(-1234567.89, Sheets.num("-1 234 567,89")!!, 1e-6); assertEquals(0.5, Sheets.num("0,5")!!, 0.0)
        for (s in listOf("007", "990101300123", "22.12.2026", "7 А", "12 34", "+7 701 000 00 00", "14:30", "")) assertNull(s, Sheets.num(s))
    }
    /** Книгу из build/made потом открывает настоящий Excel. */
    @Test fun writesBook() {
        val t = listOf(listOf("Накладная № 47 от 22.12.2026 на склад"), listOf("№", "Наименование", "Цена", "Сумма"), listOf("1", "Бумага & <А4>", "1 850", "46 250,50"), listOf("2", "Қалам\nкөк", "95,50", "007"), listOf("", "Итого", "", "146 310"))
        val m = t.flatMapIndexed { r, l -> l.mapIndexedNotNull { c, s -> if (s.isEmpty()) null else (r to c) to s } }.toMap()
        File("build/made").mkdirs(); Sheets.write(File("build/made/table.xlsx"), listOf(m, mapOf((0 to 0) to "Второй")))
    }
}
