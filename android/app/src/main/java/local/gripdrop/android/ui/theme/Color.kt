package local.gripdrop.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Overcut-inspired Tri-Theme Design System for GripDrop.
 * Supports:
 * - GRAPHITE: Deep obsidian dark (#111112 bg, #E8E4DC ink, #0032FF signal accent)
 * - INK_BONE: Warm Swiss editorial bone (#E8E4DC bg, #111112 ink, #0032FF signal accent)
 * - SIGNAL: Electric Signal Blue (#0032FF bg, #E8E4DC ink, #111112 dark accent)
 */
enum class OvercutThemeMode(val label: String, val dotColor: Color) {
    GRAPHITE("Graphite", Color(0xFF111112)),
    INK_BONE("Bone Ink", Color(0xFFE8E4DC)),
    SIGNAL("Signal Blue", Color(0xFF0032FF))
}

@Immutable
data class GripDropTokens(
    val mode: OvercutThemeMode,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val fg: Color,
    val fgSecondary: Color,
    val fgTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val border: Color,
    val rule: Color,
    val success: Color,
    val error: Color,
    val warning: Color,
    val cardRadius: Dp = 12.dp,
    val controlRadius: Dp = 8.dp,
    val spacingSm: Dp = 8.dp,
    val spacingMd: Dp = 16.dp,
    val spacingLg: Dp = 24.dp
)

val GraphiteTokens = GripDropTokens(
    mode = OvercutThemeMode.GRAPHITE,
    bg = Color(0xFF111112),
    surface = Color(0xFF18181A),
    surfaceElevated = Color(0xFF222226),
    fg = Color(0xFFE8E4DC),
    fgSecondary = Color(0xFFA6A29A),
    fgTertiary = Color(0xFF706D67),
    accent = Color(0xFF0032FF),
    onAccent = Color(0xFFE8E4DC),
    border = Color(0xFF2C2C30),
    rule = Color(0xFFE8E4DC),
    success = Color(0xFF10B981),
    error = Color(0xFFEF4444),
    warning = Color(0xFFF59E0B)
)

val InkBoneTokens = GripDropTokens(
    mode = OvercutThemeMode.INK_BONE,
    bg = Color(0xFFE8E4DC),
    surface = Color(0xFFDFDBD2),
    surfaceElevated = Color(0xFFD5D0C5),
    fg = Color(0xFF111112),
    fgSecondary = Color(0xFF4B4944),
    fgTertiary = Color(0xFF75716A),
    accent = Color(0xFF0032FF),
    onAccent = Color(0xFFE8E4DC),
    border = Color(0xFFBFB9AD),
    rule = Color(0xFF111112),
    success = Color(0xFF059669),
    error = Color(0xFFDC2626),
    warning = Color(0xFFD97706)
)

val SignalBlueTokens = GripDropTokens(
    mode = OvercutThemeMode.SIGNAL,
    bg = Color(0xFF0032FF),
    surface = Color(0xFF0029D6),
    surfaceElevated = Color(0xFF0021B0),
    fg = Color(0xFFE8E4DC),
    fgSecondary = Color(0xFFC8D4FF),
    fgTertiary = Color(0xFF93ACFF),
    accent = Color(0xFF111112),
    onAccent = Color(0xFFE8E4DC),
    border = Color(0xFF335BFF),
    rule = Color(0xFFE8E4DC),
    success = Color(0xFF34D399),
    error = Color(0xFFFCA5A5),
    warning = Color(0xFFFCD34D)
)

// Backwards-compatible static tokens synced with the Overcut palette
val GlassBackground = Color(0xFF111112)
val GlassSurface = Color(0xFF18181A)
val GlassSurfaceElevated = Color(0xFF222226)
val GlassBorder = Color(0xFF2C2C30)
val GlassBorderFocus = Color(0xFF0032FF)

val GlassAccentCyan = Color(0xFF3B66FF)
val GlassAccentIndigo = Color(0xFF0032FF)
val GlassAccentAmber = Color(0xFFF59E0B)
val GlassAccentViolet = Color(0xFF6366F1)
val GlassAccentRose = Color(0xFFF43F5E)

val GlassSuccess = Color(0xFF10B981)
val GlassError = Color(0xFFEF4444)
val GlassWarning = Color(0xFFF59E0B)

val GlassTextPrimary = Color(0xFFE8E4DC)
val GlassTextSecondary = Color(0xFFA6A29A)
val GlassTextTertiary = Color(0xFF706D67)

// Art presets colors
val AuroraColors = listOf(Color(0xFF0D2818), Color(0xFF0F766E), Color(0xFF0032FF), Color(0xFFE8E4DC))
val EmberColors = listOf(Color(0xFF2A0A0A), Color(0xFF7F1D1D), Color(0xFFDC2626), Color(0xFFF59E0B))
val GlacierColors = listOf(Color(0xFF090D16), Color(0xFF0032FF), Color(0xFF3B82F6), Color(0xFFE8E4DC))
val VerdantColors = listOf(Color(0xFF111112), Color(0xFF14532D), Color(0xFF10B981), Color(0xFFE8E4DC))
