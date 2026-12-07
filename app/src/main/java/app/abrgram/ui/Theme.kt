package app.abrgram.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import app.abrgram.R

val Blue = Color(0xFF3978F6)
private val Light = lightColorScheme(primary = Blue, onPrimary = Color.White, primaryContainer = Color(0xFFEDF3FF), onPrimaryContainer = Color(0xFF245BC1), background = Color(0xFFF7F8FC), surface = Color.White, onSurface = Color(0xFF1B2430), onSurfaceVariant = Color(0xFF667184), surfaceVariant = Color(0xFFF0F2F7), outlineVariant = Color(0xFFE9EDF4))
private val Dark = darkColorScheme(primary = Color(0xFF6C9AFF), onPrimary = Color(0xFF102650), primaryContainer = Color(0xFF233552), onPrimaryContainer = Color(0xFFBED2FF), background = Color(0xFF101318), surface = Color(0xFF1B2028), onSurface = Color(0xFFF4F6FA), onSurfaceVariant = Color(0xFFADB7C7), surfaceVariant = Color(0xFF272E39), outlineVariant = Color(0xFF323B49))
@Composable fun AbrgramTheme(mode: String, content: @Composable () -> Unit) {
    val base = Typography(); val font = FontFamily(Font(R.font.vazirmatn))
    val typography = Typography(
        displaySmall = base.displaySmall.copy(fontFamily = font), headlineLarge = base.headlineLarge.copy(fontFamily = font),
        headlineMedium = base.headlineMedium.copy(fontFamily = font), headlineSmall = base.headlineSmall.copy(fontFamily = font),
        titleLarge = base.titleLarge.copy(fontFamily = font), titleMedium = base.titleMedium.copy(fontFamily = font), titleSmall = base.titleSmall.copy(fontFamily = font),
        bodyLarge = base.bodyLarge.copy(fontFamily = font), bodyMedium = base.bodyMedium.copy(fontFamily = font), bodySmall = base.bodySmall.copy(fontFamily = font),
        labelLarge = base.labelLarge.copy(fontFamily = font), labelMedium = base.labelMedium.copy(fontFamily = font), labelSmall = base.labelSmall.copy(fontFamily = font)
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = if(mode == "dark" || mode == "system" && isSystemInDarkTheme()) Dark else Light, typography = typography, content = content)
    }
}
fun digits(text: String, persian: Boolean): String = if(!persian) text else text.map { if(it in '0'..'9') '۰' + (it - '0') else if(it == '.') '٫' else it }.joinToString("")
