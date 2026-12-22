package kz.docflow.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Распознанный текст: поправить, скопировать, отправить или сохранить в Word. */
@Composable
fun TextScreen(found: String, say: (String) -> Unit, onWord: (String) -> Unit, close: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var t by remember(found) { mutableStateOf(found) }
    var ask by remember { mutableStateOf(false) }
    fun back() { if (t != found) ask = true else close() }
    BackHandler { back() }
    if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; onWord(t) }) { Text("Сохранить в Word") } },
        dismissButton = { TextButton({ ask = false; close() }) { Text("Не сохранять") } }, title = { Text("Сохранить исправленный текст?") })
    Column(Modifier.fillMaxSize().background(cs.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(::back) { Icon(Ic.back, "Назад", tint = cs.onBackground) }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text("Текст", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
                Text("Сверьте цифры и имена", fontSize = 14.sp, color = cs.onSurfaceVariant)
            }
            IconButton({ ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) }) { Icon(Ic.share, "Поделиться", tint = cs.onBackground) }
        }
        Surface(Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), cs.surface) {
            BasicTextField(t, { t = it }, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface, fontSize = 17.sp, lineHeight = 26.sp), cursorBrush = SolidColor(cs.primary))
        }
        Row(Modifier.fillMaxWidth().background(cs.surface).padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("DocFlow", t)); say("Текст скопирован") }, Modifier.weight(1f).height(52.dp), enabled = t.isNotBlank()) { Line("Копировать", 16) }
            Button({ onWord(t) }, Modifier.weight(1.4f).height(52.dp), enabled = t.isNotBlank()) { Line("Сохранить в Word", 16) }
        }
    }
}
