package local.gripdrop.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Refined Overcut-Inspired Tri-Theme Design System for GripDrop.
 * Disciplined dark charcoal surfaces, subtle 1px hairlines, crisp Bone primary CTAs,
 * and restrained cobalt sapphire accents (#4F7DF3) for status & metrics.
 */
enum class OvercutThemeMode(val label: String, val dotColor: Color) {
    GRAPHITE("Charcoal", Color(0xFF13151A)),
    INK_BONE("Bone Ink", Color(0xFFE8E4DC)),
    SIGNAL("Cobalt", Color(0xFF1E3A8A))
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
    val ctaBg: Color,
    val ctaFg: Color,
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
    bg = Color(0xFF0B0C0F),
    surface = Color(0xFF13151A),
    surfaceElevated = Color(0xFF1B1E26),
    fg = Color(0xFFF1EFEA),
    fgSecondary = Color(0xFF9CA3AF),
    fgTertiary = Color(0xFF6B7280),
    accent = Color(0xFF4F7DF3),
    onAccent = Color(0xFFF1EFEA),
    ctaBg = Color(0xFFF1EFEA),
    ctaFg = Color(0xFF0B0C0F),
    border = Color(0xFF252934),
    rule = Color(0xFF2B303D),
    success = Color(0xFF22C55E),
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
    accent = Color(0xFF2554E8),
    onAccent = Color(0xFFF8FAFC),
    ctaBg = Color(0xFF111112),
    ctaFg = Color(0xFFE8E4DC),
    border = Color(0xFFC3BDB1),
    rule = Color(0xFF111112),
    success = Color(0xFF059669),
    error = Color(0xFFDC2626),
    warning = Color(0xFFD97706)
)

val SignalBlueTokens = GripDropTokens(
    mode = OvercutThemeMode.SIGNAL,
    bg = Color(0xFF0F1E46),
    surface = Color(0xFF16285A),
    surfaceElevated = Color(0xFF1E3470),
    fg = Color(0xFFF1EFEA),
    fgSecondary = Color(0xFFBAC8F0),
    fgTertiary = Color(0xFF889EDB),
    accent = Color(0xFF60A5FA),
    onAccent = Color(0xFF0B132B),
    ctaBg = Color(0xFFF1EFEA),
    ctaFg = Color(0xFF0F1E46),
    border = Color(0xFF2C468C),
    rule = Color(0xFF3E5EB0),
    success = Color(0xFF34D399),
    error = Color(0xFFFCA5A5),
    warning = Color(0xFFFCD34D)
)

// Backwards-compatible static tokens synced with refined dark charcoal system
val GlassBackground = Color(0xFF0B0C0F)
val GlassSurface = Color(0xFF13151A)
val GlassSurfaceElevated = Color(0xFF1B1E26)
val GlassBorder = Color(0xFF252934)
val GlassBorderFocus = Color(0xFF4F7DF3)

val GlassAccentCyan = Color(0xFF4F7DF3)
val GlassAccentIndigo = Color(0xFF3B66DF)
val GlassAccentAmber = Color(0xFFF59E0B)
val GlassAccentViolet = Color(0xFF818CF8)
val GlassAccentRose = Color(0xFFF43F5E)

val GlassSuccess = Color(0xFF22C55E)
val GlassError = Color(0xFFEF4444)
val GlassWarning = Color(0xFFF59E0B)

val GlassTextPrimary = Color(0xFFF1EFEA)
val GlassTextSecondary = Color(0xFF9CA3AF)
val GlassTextTertiary = Color(0xFF6B7280)

// Disciplined atmospheric accent tints for stage lighting
val AuroraColors = listOf(Color(0xFF11151E), Color(0xFF133A36), Color(0xFF24497A), Color(0xFF1B1E26))
val EmberColors = listOf(Color(0xFF161113), Color(0xFF4E1D1D), Color(0xFF8C3D18), Color(0xFF1B1E26))
val GlacierColors = listOf(Color(0xFF0F131B), Color(0xFF1B3A6B), Color(0xFF3B66DF), Color(0xFF1B1E26))
val VerdantColors = listOf(Color(0xFF101512), Color(0xFF163D2B), Color(0xFF1E6E4A), Color(0xFF1B1E26))
