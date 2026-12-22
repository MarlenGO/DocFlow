package kz.docflow.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF3B36C9), onPrimary = Color.White, background = Color(0xFFE9E9F2), onBackground = Color(0xFF1B1A3A),
    surface = Color.White, onSurface = Color(0xFF1B1A3A), onSurfaceVariant = Color(0xFF5A5978), surfaceContainer = Color.White,
    secondaryContainer = Color.White, surfaceVariant = Color(0xFFEEEEF6)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFA5A1FF), onPrimary = Color(0xFF15162A), background = Color(0xFF15162A), onBackground = Color(0xFFF2F2FA),
    surface = Color(0xFF24253D), onSurface = Color(0xFFF2F2FA), onSurfaceVariant = Color(0xFFAEAFC8), surfaceContainer = Color(0xFF2E2F4A),
    secondaryContainer = Color(0xFF24253D), surfaceVariant = Color(0xFF34355A)
)
private val Onest = FontFamily(Font(R.font.onest_400), Font(R.font.onest_500, FontWeight.Medium), Font(R.font.onest_600, FontWeight.SemiBold), Font(R.font.onest_700, FontWeight.Bold))

@Composable
fun DocFlowTheme(content: @Composable () -> Unit) {
    val t = Typography()
    fun TextStyle.o() = copy(fontFamily = Onest)
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, typography = Typography(
        bodyLarge = t.bodyLarge.o(), bodyMedium = t.bodyMedium.o(), bodySmall = t.bodySmall.o(), titleLarge = t.titleLarge.o(),
        titleMedium = t.titleMedium.o(), titleSmall = t.titleSmall.o(), labelLarge = t.labelLarge.o(), labelMedium = t.labelMedium.o(), labelSmall = t.labelSmall.o()
    ), content = content)
}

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
    val share = icon("M12 15V4M8 7l4-4 4 4M5 12v8h14v-8")
    val close = icon("M6 6l12 12M18 6L6 18")
    val merge = icon("M5 4h9v11H5zM10 15v5h9V9h-5")
}
