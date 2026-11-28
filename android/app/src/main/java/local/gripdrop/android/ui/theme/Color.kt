package local.gripdrop.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Soft Matte Low-Fatigue 4-Theme Design System for GripDrop:
 * Graphite (default), Mist, Sandstone, Sage — engineered for dark-room eye comfort
 * with zero pure-#FFFFFF glare while preserving WCAG AA/AAA readability.
 */
enum class GripDropThemePreset(
    val displayName: String,
    val dotColor: Color
) {
    GRAPHITE("Graphite", Color(0xFF8AB4F8)),
    MIST("Mist", Color(0xFF88C0D0)),
    SANDSTONE("Sandstone", Color(0xFFE0A96D)),
    SAGE("Sage", Color(0xFF94BFA7))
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

// Graphite (default): Soft charcoal background + muted periwinkle/steel-blue accent
val GraphiteTokens = GripDropTokens(
    preset = GripDropThemePreset.GRAPHITE,
    bg = Color(0xFF16181D),
    surface = Color(0xFF1E2128),
    surfaceElevated = Color(0xFF262A33),
    fg = Color(0xFFE4E7EC),
    fgSecondary = Color(0xFF9AA1AE),
    fgTertiary = Color(0xFF848C9B),
    accent = Color(0xFF8AB4F8),
    accentSecondary = Color(0xFF7197D9),
    onAccent = Color(0xFF141820),
    ctaBg = Color(0xFFD8DEE8),
    ctaFg = Color(0xFF16181D),
    border = Color(0xFF323744),
    rule = Color(0xFF3B4150),
    success = Color(0xFF7BC49D),
    error = Color(0xFFE08B8B),
    warning = Color(0xFFE0B472),
    stageGrad0 = Color(0xFF181B22),
    stageGrad1 = Color(0xFF212938),
    stageGrad2 = Color(0xFF8AB4F8),
    stageGrad3 = Color(0xFF1E2128)
)

// Mist: Cool slate-fog background + soft frosted-teal accent
val MistTokens = GripDropTokens(
    preset = GripDropThemePreset.MIST,
    bg = Color(0xFF171C21),
    surface = Color(0xFF1F262D),
    surfaceElevated = Color(0xFF273038),
    fg = Color(0xFFE4E7EC),
    fgSecondary = Color(0xFF9AA1AE),
    fgTertiary = Color(0xFF8592A0),
    accent = Color(0xFF88C0D0),
    accentSecondary = Color(0xFF6EA5B8),
    onAccent = Color(0xFF141B20),
    ctaBg = Color(0xFFD7E1E6),
    ctaFg = Color(0xFF171C21),
    border = Color(0xFF333E4A),
    rule = Color(0xFF3E4B59),
    success = Color(0xFF7EC2A4),
    error = Color(0xFFE08B8B),
    warning = Color(0xFFE0B87A),
    stageGrad0 = Color(0xFF181E24),
    stageGrad1 = Color(0xFF21313B),
    stageGrad2 = Color(0xFF88C0D0),
    stageGrad3 = Color(0xFF1F262D)
)

// Sandstone: Warm espresso-charcoal background + low-glare amber-sand accent
val SandstoneTokens = GripDropTokens(
    preset = GripDropThemePreset.SANDSTONE,
    bg = Color(0xFF1C1917),
    surface = Color(0xFF25211E),
    surfaceElevated = Color(0xFF2E2925),
    fg = Color(0xFFE4E7EC),
    fgSecondary = Color(0xFF9AA1AE),
    fgTertiary = Color(0xFF948B82),
    accent = Color(0xFFE0A96D),
    accentSecondary = Color(0xFFC68E55),
    onAccent = Color(0xFF1F1711),
    ctaBg = Color(0xFFE0D9D0),
    ctaFg = Color(0xFF1C1917),
    border = Color(0xFF3D3631),
    rule = Color(0xFF4A413B),
    success = Color(0xFF88BF96),
    error = Color(0xFFDE8B86),
    warning = Color(0xFFE0A96D),
    stageGrad0 = Color(0xFF1E1A17),
    stageGrad1 = Color(0xFF362B22),
    stageGrad2 = Color(0xFFE0A96D),
    stageGrad3 = Color(0xFF25211E)
)

// Sage: Deep muted-moss background + desaturated dusty-sage accent
val SageTokens = GripDropTokens(
    preset = GripDropThemePreset.SAGE,
    bg = Color(0xFF161B18),
    surface = Color(0xFF1E2521),
    surfaceElevated = Color(0xFF262F2A),
    fg = Color(0xFFE4E7EC),
    fgSecondary = Color(0xFF9AA1AE),
    fgTertiary = Color(0xFF84938B),
    accent = Color(0xFF94BFA7),
    accentSecondary = Color(0xFF7AA38C),
    onAccent = Color(0xFF141C17),
    ctaBg = Color(0xFFD7E2DC),
    ctaFg = Color(0xFF161B18),
    border = Color(0xFF323E37),
    rule = Color(0xFF3D4B43),
    success = Color(0xFF94BFA7),
    error = Color(0xFFE08B8B),
    warning = Color(0xFFDDBA7B),
    stageGrad0 = Color(0xFF171D1A),
    stageGrad1 = Color(0xFF22332A),
    stageGrad2 = Color(0xFF94BFA7),
    stageGrad3 = Color(0xFF1E2521)
)

fun tokensForPreset(preset: GripDropThemePreset): GripDropTokens = when (preset) {
    GripDropThemePreset.GRAPHITE -> GraphiteTokens
    GripDropThemePreset.MIST -> MistTokens
    GripDropThemePreset.SANDSTONE -> SandstoneTokens
    GripDropThemePreset.SAGE -> SageTokens
}

// Backwards-compatible static tokens synced with Matte Graphite baseline
val GlassBackground = GraphiteTokens.bg
val GlassSurface = GraphiteTokens.surface
val GlassSurfaceElevated = GraphiteTokens.surfaceElevated
val GlassBorder = GraphiteTokens.border
val GlassBorderFocus = GraphiteTokens.accent

val GlassAccentCyan = GraphiteTokens.accent
val GlassAccentIndigo = GraphiteTokens.accentSecondary
val GlassAccentAmber = SandstoneTokens.accent
val GlassAccentViolet = MistTokens.accent
val GlassAccentRose = GraphiteTokens.error

val GlassSuccess = GraphiteTokens.success
val GlassError = GraphiteTokens.error
val GlassWarning = GraphiteTokens.warning

val GlassTextPrimary = GraphiteTokens.fg
val GlassTextSecondary = GraphiteTokens.fgSecondary
val GlassTextTertiary = GraphiteTokens.fgTertiary

val GraphiteColors = GraphiteTokens.stageColors
val MistColors = MistTokens.stageColors
val SandstoneColors = SandstoneTokens.stageColors
val SageColors = SageTokens.stageColors
