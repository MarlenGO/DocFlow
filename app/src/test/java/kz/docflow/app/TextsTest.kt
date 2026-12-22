package kz.docflow.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class TextsTest {
    @Test fun joinsWrappedLinesAndKeepsLists() {
        val page = "Настоящий договор вступает в силу с момента подпи-\nсания сторонами и действует до конца календарного\nгода.\n\nИванов А. А.\nг. Алматы\n\u000c"
        assertEquals("Настоящий договор вступает в силу с момента подписания сторонами и действует до конца календарного года.\nИванов А. А.\nг. Алматы", Texts.flow(page))
    }
    @Test fun emptyPageIsEmpty() = assertEquals("", Texts.flow(" \n\u000c"))

    /** Файл из build/made потом открывают настоящий Word и просмотр в приложении. */
    @Test fun writesWord() { val f = File("build/made/text.docx"); f.parentFile!!.mkdirs(); Texts.word(f, "Қазақстан & <Республикасы>\n\nСумма 125 400 тенге\u0001") }
}
