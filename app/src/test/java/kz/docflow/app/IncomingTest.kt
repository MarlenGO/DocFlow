package kz.docflow.app

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Файл, открытый из другого приложения, должен сразу показаться, а не остаться на главном экране. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class IncomingTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    /** Так файл отдают WhatsApp и Telegram: адресом content://, а не путём. */
    private fun view(name: String): Intent {
        val uri = Uri.parse("content://chat/files/" + Uri.encode(name))
        shadowOf(app.contentResolver).registerInputStream(uri, "проба $name".byteInputStream())
        return Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
    }

    @Test fun opensFileOnStart() {
        ActivityScenario.launch<MainActivity>(view("Первый.docx")).use {
            rule.waitUntilAtLeastOneExists(hasText("Первый.docx"), 8000)
        }
    }

    @Test fun opensNextFileWhileRunning() {
        ActivityScenario.launch<MainActivity>(view("Первый.docx")).use { s ->
            rule.waitUntilAtLeastOneExists(hasText("Первый.docx"), 8000)
            s.onActivity { it.onNewIntent(view("Второй.xlsx")) }
            rule.waitUntilAtLeastOneExists(hasText("Второй.xlsx"), 8000)
        }
    }
}
