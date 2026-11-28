package local.gripdrop.android.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalGripDropTokens = staticCompositionLocalOf { GlacierTokens }

@Composable
fun GripDropTheme(
    themePreset: GripDropThemePreset = GripDropThemePreset.GLACIER,
    content: @Composable () -> Unit
) {
    val target = tokensForPreset(themePreset)
    val morphEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val spec = tween<Color>(durationMillis = 320, easing = morphEase)

    val animatedTokens = GripDropTokens(
        preset = themePreset,
        bg = animateColorAsState(target.bg, spec, label = "bg").value,
        surface = animateColorAsState(target.surface, spec, label = "surface").value,
        surfaceElevated = animateColorAsState(target.surfaceElevated, spec, label = "surfaceElevated").value,
        fg = animateColorAsState(target.fg, spec, label = "fg").value,
        fgSecondary = animateColorAsState(target.fgSecondary, spec, label = "fgSecondary").value,
        fgTertiary = animateColorAsState(target.fgTertiary, spec, label = "fgTertiary").value,
        accent = animateColorAsState(target.accent, spec, label = "accent").value,
        accentSecondary = animateColorAsState(target.accentSecondary, spec, label = "accentSecondary").value,
        onAccent = animateColorAsState(target.onAccent, spec, label = "onAccent").value,
        ctaBg = animateColorAsState(target.ctaBg, spec, label = "ctaBg").value,
        ctaFg = animateColorAsState(target.ctaFg, spec, label = "ctaFg").value,
        border = animateColorAsState(target.border, spec, label = "border").value,
        rule = animateColorAsState(target.rule, spec, label = "rule").value,
        success = animateColorAsState(target.success, spec, label = "success").value,
        error = animateColorAsState(target.error, spec, label = "error").value,
        warning = animateColorAsState(target.warning, spec, label = "warning").value,
        stageGrad0 = animateColorAsState(target.stageGrad0, spec, label = "sg0").value,
        stageGrad1 = animateColorAsState(target.stageGrad1, spec, label = "sg1").value,
        stageGrad2 = animateColorAsState(target.stageGrad2, spec, label = "sg2").value,
        stageGrad3 = animateColorAsState(target.stageGrad3, spec, label = "sg3").value
    )

    // Seamlessly tint system navigation & status bars with active theme surface & light icons
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = target.surface.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    val colorScheme = darkColorScheme(
        primary = animatedTokens.accent,
        onPrimary = animatedTokens.onAccent,
        secondary = animatedTokens.accentSecondary,
        onSecondary = animatedTokens.onAccent,
        background = animatedTokens.bg,
        onBackground = animatedTokens.fg,
        surface = animatedTokens.surface,
        onSurface = animatedTokens.fg,
        surfaceVariant = animatedTokens.surfaceElevated,
        onSurfaceVariant = animatedTokens.fgSecondary,
        outline = animatedTokens.border,
        error = animatedTokens.error,
        onError = animatedTokens.onAccent
    )

    CompositionLocalProvider(LocalGripDropTokens provides animatedTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
