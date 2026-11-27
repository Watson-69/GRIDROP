package local.gripdrop.android.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

val LocalGripDropTokens = staticCompositionLocalOf { GraphiteTokens }

@Composable
fun GripDropTheme(
    themeMode: OvercutThemeMode = OvercutThemeMode.GRAPHITE,
    content: @Composable () -> Unit
) {
    val target = when (themeMode) {
        OvercutThemeMode.GRAPHITE -> GraphiteTokens
        OvercutThemeMode.INK_BONE -> InkBoneTokens
        OvercutThemeMode.SIGNAL -> SignalBlueTokens
    }

    val spec = tween<androidx.compose.ui.graphics.Color>(durationMillis = 260)
    val animatedTokens = GripDropTokens(
        mode = themeMode,
        bg = animateColorAsState(target.bg, spec, label = "bg").value,
        surface = animateColorAsState(target.surface, spec, label = "surface").value,
        surfaceElevated = animateColorAsState(target.surfaceElevated, spec, label = "surfaceElevated").value,
        fg = animateColorAsState(target.fg, spec, label = "fg").value,
        fgSecondary = animateColorAsState(target.fgSecondary, spec, label = "fgSecondary").value,
        fgTertiary = animateColorAsState(target.fgTertiary, spec, label = "fgTertiary").value,
        accent = animateColorAsState(target.accent, spec, label = "accent").value,
        onAccent = animateColorAsState(target.onAccent, spec, label = "onAccent").value,
        ctaBg = animateColorAsState(target.ctaBg, spec, label = "ctaBg").value,
        ctaFg = animateColorAsState(target.ctaFg, spec, label = "ctaFg").value,
        border = animateColorAsState(target.border, spec, label = "border").value,
        rule = animateColorAsState(target.rule, spec, label = "rule").value,
        success = animateColorAsState(target.success, spec, label = "success").value,
        error = animateColorAsState(target.error, spec, label = "error").value,
        warning = animateColorAsState(target.warning, spec, label = "warning").value
    )

    val colorScheme = if (themeMode == OvercutThemeMode.INK_BONE) {
        lightColorScheme(
            primary = animatedTokens.accent,
            onPrimary = animatedTokens.onAccent,
            secondary = animatedTokens.fg,
            onSecondary = animatedTokens.bg,
            background = animatedTokens.bg,
            onBackground = animatedTokens.fg,
            surface = animatedTokens.surface,
            onSurface = animatedTokens.fg,
            surfaceVariant = animatedTokens.surfaceElevated,
            onSurfaceVariant = animatedTokens.fgSecondary,
            error = animatedTokens.error,
            onError = animatedTokens.onAccent
        )
    } else {
        darkColorScheme(
            primary = animatedTokens.accent,
            onPrimary = animatedTokens.onAccent,
            secondary = animatedTokens.fg,
            onSecondary = animatedTokens.bg,
            background = animatedTokens.bg,
            onBackground = animatedTokens.fg,
            surface = animatedTokens.surface,
            onSurface = animatedTokens.fg,
            surfaceVariant = animatedTokens.surfaceElevated,
            onSurfaceVariant = animatedTokens.fgSecondary,
            error = animatedTokens.error,
            onError = animatedTokens.onAccent
        )
    }

    CompositionLocalProvider(LocalGripDropTokens provides animatedTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
