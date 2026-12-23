package kz.docflow.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Цвет приложения: основной и фон для светлой темы, то же для тёмной. */
enum class Tint(val title: String, val light: Color, val lightBack: Color, val dark: Color, val darkBack: Color) {
    BLUE("Синий", Color(0xFF1D5FD0), Color(0xFFE6ECF6), Color(0xFF8DB4FF), Color(0xFF121826)),
    TEAL("Бирюзовый", Color(0xFF00706B), Color(0xFFE2EEED), Color(0xFF5FD4CB), Color(0xFF0F1C1C)),
    GREEN("Зелёный", Color(0xFF2A7038), Color(0xFFE6EFE4), Color(0xFF8ED694), Color(0xFF131C14)),
    ORANGE("Оранжевый", Color(0xFFB4460F), Color(0xFFF4EBE5), Color(0xFFFFB08A), Color(0xFF201713)),
    RASPBERRY("Малиновый", Color(0xFFB3245C), Color(0xFFF5E8ED), Color(0xFFFF9DBD), Color(0xFF211319)),
    GRAPHITE("Графит", Color(0xFF2F3640), Color(0xFFE8EAEC), Color(0xFFD5DAE1), Color(0xFF14161A)),
    VIOLET("Фиолетовый", Color(0xFF3B36C9), Color(0xFFE9E9F2), Color(0xFFA5A1FF), Color(0xFF15162A));

    fun scheme(night: Boolean): ColorScheme {
        fun up(k: Float) = lerp(darkBack, Color.White, k)
        return if (night) darkColorScheme(
            primary = dark, onPrimary = darkBack, background = darkBack, onBackground = up(.94f), surface = up(.07f), onSurface = up(.94f),
            onSurfaceVariant = up(.68f), surfaceContainer = up(.12f), surfaceContainerHigh = up(.12f), secondaryContainer = up(.07f), onSecondaryContainer = up(.94f), surfaceVariant = up(.16f)
        ) else lightColorScheme(
            primary = light, onPrimary = Color.White, background = lightBack, onBackground = darkBack, surface = Color.White, onSurface = darkBack,
            onSurfaceVariant = up(.3f), surfaceContainer = Color.White, surfaceContainerHigh = Color.White, secondaryContainer = Color.White, onSecondaryContainer = darkBack, surfaceVariant = lerp(lightBack, Color.White, .3f)
        )
    }
}
enum class Night(val title: String) { AUTO("Как в телефоне"), OFF("Светлая"), ON("Тёмная") }

/** Размер текста в приложении. На сами документы не влияет. */
enum class Size(val title: String, val scale: Float?) { AUTO("Как в телефоне", null), SMALL("Мелкий", .85f), NORMAL("Обычный", 1f), LARGE("Крупный", 1.15f), HUGE("Очень крупный", 1.3f) }

/** Настройки вида. Меняются сразу и остаются после перезапуска. */
class Look(c: Context) {
    private val p = c.getSharedPreferences("look", Context.MODE_PRIVATE)
    private var tintNow by mutableStateOf(Tint.entries.find { it.name == p.getString("tint", null) } ?: Tint.BLUE)
    private var nightNow by mutableStateOf(Night.entries.find { it.name == p.getString("night", null) } ?: Night.AUTO)
    var tint: Tint get() = tintNow; set(v) { tintNow = v; p.edit().putString("tint", v.name).apply() }
    var size: Size get() = Size.entries.find { it.name == p.getString("size", null) } ?: Size.AUTO; set(v) { p.edit().putString("size", v.name).commit() }
    var night: Night get() = nightNow; set(v) { nightNow = v; p.edit().putString("night", v.name).apply() }
}

private val Onest = FontFamily(Font(R.font.onest_400), Font(R.font.onest_500, FontWeight.Medium), Font(R.font.onest_600, FontWeight.SemiBold), Font(R.font.onest_700, FontWeight.Bold))

@Composable
fun DocFlowTheme(look: Look, content: @Composable () -> Unit) {
    val night = when (look.night) { Night.AUTO -> isSystemInDarkTheme(); Night.ON -> true; Night.OFF -> false }
    val act = LocalActivity.current as? ComponentActivity
    LaunchedEffect(night) { SystemBarStyle.auto(0, 0) { night }.let { act?.enableEdgeToEdge(it, it) } }
    val scheme = remember(look.tint, night) { look.tint.scheme(night) }
    val t = Typography()
    fun TextStyle.o() = copy(fontFamily = Onest)
    MaterialTheme(scheme, typography = Typography(
        bodyLarge = t.bodyLarge.o(), bodyMedium = t.bodyMedium.o(), bodySmall = t.bodySmall.o(), titleLarge = t.titleLarge.o(),
        titleMedium = t.titleMedium.o(), titleSmall = t.titleSmall.o(), labelLarge = t.labelLarge.o(), labelMedium = t.labelMedium.o(), labelSmall = t.labelSmall.o()
    ), content = content)
}

/** Подпись в одну строку: если не помещается, шрифт уменьшается, а не переносится. */
@Composable
fun Line(t: String, size: Int, m: Modifier = Modifier, color: Color = Color.Unspecified, weight: FontWeight = FontWeight.SemiBold) =
    Text(t, m, color = color, fontWeight = weight, maxLines = 1, softWrap = false, textAlign = TextAlign.Center, autoSize = TextAutoSize.StepBased(6.sp, size.sp, .25.sp))

/** Размер подписи под значком: растёт вместе со шрифтом, но не больше max, чтобы слова в узких столбцах не рвались. */
@Composable
fun label(size: Int, max: Float) = with(LocalDensity.current) { size.sp.toDp().coerceAtMost(max.dp).toSp() }

private fun icon(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

object Ic {
    val search = icon("M18 11a7 7 0 1 1-14 0a7 7 0 1 1 14 0M16 16l5 5")
    val scan = icon("M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M4 12h16")
    val file = icon("M6 3h9l4 4v14H6zM9 11h7M9 15h7")
    val image = icon("M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4")
    val folder = icon("M3 6h6l2 3h10v10H3z")
    val id = icon("M3 6h18v12H3zM13 10h5M13 14h5M10.5 12a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0")
    val text = icon("M5 7V5h14v2M12 5v14M9 19h6")
    val sign = icon("M4 19h16M5 14c4-9 7-10 7-6s-5 7-2 7 4-4 5-3 0 3 4 2")
    val apps = icon("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z")
    val home = icon("M4 11l8-7 8 7v9h-5v-6H9v6H4z")
    val camera = icon("M4 8h4l2-3h4l2 3h4v11H4zM15.5 13a3.500 3.500 0 1 1-7 0a3.500 3.500 0 1 1 7 0")
    val more = icon("M12 5v.1M12 12v.1M12 19v.1")
    val back = icon("M15 5l-7 7 7 7")
    val next = icon("M9 5l7 7-7 7")
    val table = icon("M4 5h16v14H4zM4 10h16M4 14.5h16M10 5v14")
    val share = icon("M12 15V4M8 7l4-4 4 4M5 12v8h14v-8")
    val close = icon("M6 6l12 12M18 6L6 18")
    val settings = icon("M4 7h9M17 7h3M4 17h3M11 17h9M17 7a2 2 0 1 1-4 0a2 2 0 1 1 4 0M11 17a2 2 0 1 1-4 0a2 2 0 1 1 4 0")
    val edit = icon("M4 20l1-5L16 4l4 4L9 19zM13 7l4 4")
    val undo = icon("M8 5L4 9l4 4M4 9h10a5 5 0 0 1 0 10h-4")
    val redo = icon("M16 5l4 4-4 4M20 9H10a5 5 0 0 0 0 10h4")
    val check = icon("M5 13l5 5L19 7")
    val sort = icon("M7 5v14M4 16l3 3 3-3M13 7h7M13 12h5M13 17h3")
    val merge = icon("M5 4h9v11H5zM10 15v5h9V9h-5")
}
