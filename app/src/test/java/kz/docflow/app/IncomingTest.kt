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
import org.robolectric.annotation.Config
import java.io.File

/** Файл, открытый из другого приложения, должен сразу показаться, а не остаться на главном экране. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class IncomingTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun view(name: String) = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
        .setData(Uri.fromFile(File(app.cacheDir, name).apply { writeText("проба $name") }))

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
