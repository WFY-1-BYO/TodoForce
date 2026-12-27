package com.todoforce.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = PureWhite,
    secondary = Coral,
    onSecondary = PureWhite,
    background = Cream,
    onBackground = Ink,
    surface = CardWhite,
    onSurface = Ink,
    surfaceVariant = ChipBg,
    onSurfaceVariant = InkSoft,
    outline = LineSoft,
    error = WeekendRed,
)

private val DarkColors = darkColorScheme(
    primary = Teal,
    onPrimary = PureWhite,
    secondary = Coral,
    onSecondary = PureWhite,
    background = DarkBg,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkChip,
    onSurfaceVariant = DarkInkSoft,
    outline = DarkLine,
    error = WeekendRed,
)

@Composable
fun TodoForceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** 供非 Composable 场景/测试直接使用的调色板。 */
object Palette {
    const val CREAM = 0xFFF7F5F1
    const val CARD = 0xFFFFFFFF
    const val INK = 0xFF2B2B2B
    const val INK_SOFT = 0xFF8A8A8A
    const val TEAL = 0xFF6E8B8C
    const val CORAL = 0xFFD98C7A
    const val WEEKEND = 0xFFC96B6B
}
