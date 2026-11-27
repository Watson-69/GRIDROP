package local.gripdrop.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = GlassAccentCyan,
    onPrimary = GlassBackground,
    secondary = GlassAccentIndigo,
    onSecondary = GlassTextPrimary,
    tertiary = GlassAccentAmber,
    background = GlassBackground,
    onBackground = GlassTextPrimary,
    surface = GlassSurface,
    onSurface = GlassTextPrimary,
    surfaceVariant = GlassSurfaceElevated,
    onSurfaceVariant = GlassTextSecondary,
    error = GlassError,
    onError = GlassTextPrimary
)

@Composable
fun GripDropTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
