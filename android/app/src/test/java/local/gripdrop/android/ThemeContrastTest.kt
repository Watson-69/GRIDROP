package local.gripdrop.android

import androidx.compose.ui.graphics.Color
import local.gripdrop.android.ui.theme.GripDropThemePreset
import local.gripdrop.android.ui.theme.tokensForPreset
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeContrastTest {

    private fun linearize(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun allFourThemes_meetWcagContrastGuarantees() {
        for (preset in GripDropThemePreset.values()) {
            val t = tokensForPreset(preset)
            val label = preset.displayName

            val fgOnBg = contrastRatio(t.fg, t.bg)
            val fgOnSurface = contrastRatio(t.fg, t.surface)
            val fgOnElevated = contrastRatio(t.fg, t.surfaceElevated)
            val fgSecOnSurface = contrastRatio(t.fgSecondary, t.surface)
            val fgTertOnSurface = contrastRatio(t.fgTertiary, t.surface)
            val accentOnSurface = contrastRatio(t.accent, t.surface)
            val onAccentOnAccent = contrastRatio(t.onAccent, t.accent)
            val ctaContrast = contrastRatio(t.ctaFg, t.ctaBg)

            assertTrue("$label fg/bg ($fgOnBg) < 7.0", fgOnBg >= 7.0)
            assertTrue("$label fg/surface ($fgOnSurface) < 7.0", fgOnSurface >= 7.0)
            assertTrue("$label fg/elevated ($fgOnElevated) < 7.0", fgOnElevated >= 7.0)
            assertTrue("$label fgSecondary/surface ($fgSecOnSurface) < 4.5", fgSecOnSurface >= 4.5)
            assertTrue("$label fgTertiary/surface ($fgTertOnSurface) < 4.5", fgTertOnSurface >= 4.5)
            assertTrue("$label accent/surface ($accentOnSurface) < 4.5", accentOnSurface >= 4.5)
            assertTrue("$label onAccent/accent ($onAccentOnAccent) < 4.5", onAccentOnAccent >= 4.5)
            assertTrue("$label ctaFg/ctaBg ($ctaContrast) < 7.0", ctaContrast >= 7.0)
        }
    }
}
