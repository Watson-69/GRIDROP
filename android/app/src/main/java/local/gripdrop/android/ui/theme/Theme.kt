package local.gripdrop.android.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalGripDropTokens = staticCompositionLocalOf { GraphiteTokens }

@Composable
fun GripDropTheme(
    themePreset: GripDropThemePreset = GripDropThemePreset.GRAPHITE,
    content: @Composable () -> Unit
) {
    val activeTokens = remember(themePreset) { tokensForPreset(themePreset) }

    // Seamlessly tint system navigation & status bars with active theme surface & light icons
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = activeTokens.surface.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    val colorScheme = remember(activeTokens) {
        darkColorScheme(
            primary = activeTokens.accent,
            onPrimary = activeTokens.onAccent,
            secondary = activeTokens.accentSecondary,
            onSecondary = activeTokens.onAccent,
            background = activeTokens.bg,
            onBackground = activeTokens.fg,
            surface = activeTokens.surface,
            onSurface = activeTokens.fg,
            surfaceVariant = activeTokens.surfaceElevated,
            onSurfaceVariant = activeTokens.fgSecondary,
            outline = activeTokens.border,
            error = activeTokens.error,
            onError = activeTokens.onAccent
        )
    }

    CompositionLocalProvider(LocalGripDropTokens provides activeTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
