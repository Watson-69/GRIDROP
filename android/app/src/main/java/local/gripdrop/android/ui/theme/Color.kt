package local.gripdrop.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Unified 4-Theme Industrial Design System for GripDrop:
 * Aurora, Ember, Glacier, Verdant — each calibrated for WCAG AA/AAA text & interactive contrast.
 */
enum class GripDropThemePreset(
    val displayName: String,
    val dotColor: Color
) {
    AURORA("Aurora", Color(0xFF2DD4BF)),
    EMBER("Ember", Color(0xFFFB923C)),
    GLACIER("Glacier", Color(0xFF38BDF8)),
    VERDANT("Verdant", Color(0xFF34D399))
}

@Immutable
data class GripDropTokens(
    val preset: GripDropThemePreset,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val fg: Color,
    val fgSecondary: Color,
    val fgTertiary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val onAccent: Color,
    val ctaBg: Color,
    val ctaFg: Color,
    val border: Color,
    val rule: Color,
    val success: Color,
    val error: Color,
    val warning: Color,
    val stageGrad0: Color,
    val stageGrad1: Color,
    val stageGrad2: Color,
    val stageGrad3: Color,
    val cardRadius: Dp = 12.dp,
    val controlRadius: Dp = 8.dp,
    val spacingSm: Dp = 8.dp,
    val spacingMd: Dp = 16.dp,
    val spacingLg: Dp = 24.dp
) {
    val stageColors: List<Color> get() = listOf(stageGrad0, stageGrad1, stageGrad2, stageGrad3)
}

// Aurora: Bioluminescent cyan/violet-teal accents with deep midnight-slate surfaces
val AuroraTokens = GripDropTokens(
    preset = GripDropThemePreset.AURORA,
    bg = Color(0xFF070B12),
    surface = Color(0xFF0D1420),
    surfaceElevated = Color(0xFF142033),
    fg = Color(0xFFF0FDF9),
    fgSecondary = Color(0xFF9EC7D1),
    fgTertiary = Color(0xFF72A3B0),
    accent = Color(0xFF2DD4BF),
    accentSecondary = Color(0xFFA78BFA),
    onAccent = Color(0xFF041A18),
    ctaBg = Color(0xFFE6FFFA),
    ctaFg = Color(0xFF041A18),
    border = Color(0xFF23364F),
    rule = Color(0xFF2D4463),
    success = Color(0xFF34D399),
    error = Color(0xFFF87171),
    warning = Color(0xFFFBBF24),
    stageGrad0 = Color(0xFF09121E),
    stageGrad1 = Color(0xFF134E4A),
    stageGrad2 = Color(0xFF2DD4BF),
    stageGrad3 = Color(0xFF1D1B4B)
)

// Ember: Warm burnt-amber/crimson-orange accents with deep charcoal-obsidian surfaces
val EmberTokens = GripDropTokens(
    preset = GripDropThemePreset.EMBER,
    bg = Color(0xFF0E090A),
    surface = Color(0xFF181012),
    surfaceElevated = Color(0xFF24171A),
    fg = Color(0xFFFAF5F0),
    fgSecondary = Color(0xFFD4B8B0),
    fgTertiary = Color(0xFFAA877E),
    accent = Color(0xFFFB923C),
    accentSecondary = Color(0xFFF43F5E),
    onAccent = Color(0xFF1E0B04),
    ctaBg = Color(0xFFFFF1E6),
    ctaFg = Color(0xFF1A0B08),
    border = Color(0xFF3D262B),
    rule = Color(0xFF523137),
    success = Color(0xFF4ADE80),
    error = Color(0xFFFB7185),
    warning = Color(0xFFFBBF24),
    stageGrad0 = Color(0xFF160B0D),
    stageGrad1 = Color(0xFF6B1D1D),
    stageGrad2 = Color(0xFFFB923C),
    stageGrad3 = Color(0xFF2A1418)
)

// Glacier: Crisp arctic-blue/ice-cyan accents with deep navy-slate surfaces (Default)
val GlacierTokens = GripDropTokens(
    preset = GripDropThemePreset.GLACIER,
    bg = Color(0xFF080C14),
    surface = Color(0xFF0F1624),
    surfaceElevated = Color(0xFF172236),
    fg = Color(0xFFF2F6FC),
    fgSecondary = Color(0xFF9FB3CE),
    fgTertiary = Color(0xFF7991B4),
    accent = Color(0xFF38BDF8),
    accentSecondary = Color(0xFF60A5FA),
    onAccent = Color(0xFF061322),
    ctaBg = Color(0xFFE8F2FF),
    ctaFg = Color(0xFF07111F),
    border = Color(0xFF263654),
    rule = Color(0xFF2E4369),
    success = Color(0xFF34D399),
    error = Color(0xFFF87171),
    warning = Color(0xFFFBBF24),
    stageGrad0 = Color(0xFF0A1220),
    stageGrad1 = Color(0xFF163B6E),
    stageGrad2 = Color(0xFF38BDF8),
    stageGrad3 = Color(0xFF131D30)
)

// Verdant: Sharp emerald/forest-mint accents with deep pine-black surfaces
val VerdantTokens = GripDropTokens(
    preset = GripDropThemePreset.VERDANT,
    bg = Color(0xFF060D09),
    surface = Color(0xFF0C1711),
    surfaceElevated = Color(0xFF13241B),
    fg = Color(0xFFEFFAF3),
    fgSecondary = Color(0xFF9FCAB2),
    fgTertiary = Color(0xFF75A68A),
    accent = Color(0xFF34D399),
    accentSecondary = Color(0xFF10B981),
    onAccent = Color(0xFF031A10),
    ctaBg = Color(0xFFE6FAF0),
    ctaFg = Color(0xFF04170E),
    border = Color(0xFF213D2E),
    rule = Color(0xFF2B4F3B),
    success = Color(0xFF4ADE80),
    error = Color(0xFFF87171),
    warning = Color(0xFFFBBF24),
    stageGrad0 = Color(0xFF09140E),
    stageGrad1 = Color(0xFF14532D),
    stageGrad2 = Color(0xFF34D399),
    stageGrad3 = Color(0xFF102218)
)

fun tokensForPreset(preset: GripDropThemePreset): GripDropTokens = when (preset) {
    GripDropThemePreset.AURORA -> AuroraTokens
    GripDropThemePreset.EMBER -> EmberTokens
    GripDropThemePreset.GLACIER -> GlacierTokens
    GripDropThemePreset.VERDANT -> VerdantTokens
}

// Backwards-compatible static tokens synced with Glacier Midnight baseline
val GlassBackground = GlacierTokens.bg
val GlassSurface = GlacierTokens.surface
val GlassSurfaceElevated = GlacierTokens.surfaceElevated
val GlassBorder = GlacierTokens.border
val GlassBorderFocus = GlacierTokens.accent

val GlassAccentCyan = GlacierTokens.accent
val GlassAccentIndigo = GlacierTokens.accentSecondary
val GlassAccentAmber = EmberTokens.accent
val GlassAccentViolet = AuroraTokens.accentSecondary
val GlassAccentRose = EmberTokens.accentSecondary

val GlassSuccess = GlacierTokens.success
val GlassError = GlacierTokens.error
val GlassWarning = GlacierTokens.warning

val GlassTextPrimary = GlacierTokens.fg
val GlassTextSecondary = GlacierTokens.fgSecondary
val GlassTextTertiary = GlacierTokens.fgTertiary

val AuroraColors = AuroraTokens.stageColors
val EmberColors = EmberTokens.stageColors
val GlacierColors = GlacierTokens.stageColors
val VerdantColors = VerdantTokens.stageColors
