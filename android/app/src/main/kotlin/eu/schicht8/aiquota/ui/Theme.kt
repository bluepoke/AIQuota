package eu.schicht8.aiquota.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import eu.schicht8.aiquota.core.CardPalette
import eu.schicht8.aiquota.core.Heatmap
import eu.schicht8.aiquota.core.UsagePalette

/** A tinted container: its background, text and (where the design has one) secondary text. */
@Immutable
data class Tint(val container: Color, val content: Color, val secondary: Color = content)

/** The warning container (forecast reaches the limit, fetch failed). */
@Immutable
data class WarningTint(val container: Color, val content: Color, val icon: Color, val action: Color)

/**
 * The Android app's colour tokens (android/design/REDESIGN.md 2.1) - its own, not the Windows
 * app's.
 */
@Immutable
data class ColorTokens(
    val background: Color,
    val surface: Color,
    val surfaceBorder: Color,
    val surfaceTile: Color,
    val skeleton: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textMuted: Color,
    val track: Color,
    val ringTrack: Color,
    val outline: Color,
    val accent: Color,
    val onAccent: Color,
    /** Info / login banner and the limit-reset banner. */
    val info: Tint,
    /** The limit-reset chip on the overview card. */
    val resetChip: Tint,
    val warning: WarningTint,
    /** The forecast chip when the forecast stays below the limit. */
    val positive: Tint,
    /** Account avatars, cycling per account. */
    val avatars: List<Tint>,
    /** Heatmap levels 0-4 of the standard palette. */
    val heatmap: List<Color>,
    /** The 7-day chart's past days (today is in the low level's colour). */
    val chartPastDay: Color,
    /** The usage levels of the standard palette, as ARGB values (see [usagePalette]). */
    val low: Long,
    val medium: Long,
    val high: Long,
) {
    /** The tokens for accessibility mode (#12): tinted containers, avatars and the accent are
     * neutral, as in the Windows app's full-screen overview, so nothing is said by hue. */
    private fun neutral(): ColorTokens {
        val tint = Tint(surfaceTile, text, textSecondary)
        return copy(
            accent = text,
            onAccent = background,
            info = tint,
            resetChip = tint,
            warning = WarningTint(surfaceTile, text, icon = text, action = text),
            positive = tint,
            avatars = listOf(Tint(skeleton, textSecondary)),
        )
    }

    companion object {
        val Dark = ColorTokens(
            background = Color(0xFF0E1014),
            surface = Color(0xFF171A20),
            surfaceBorder = Color(0xFF232833),
            surfaceTile = Color(0xFF1F232B),
            skeleton = Color(0xFF262A31),
            text = Color(0xFFF2F3F5),
            textSecondary = Color(0xFFA3A9B5),
            textTertiary = Color(0xFFC9CED8),
            textMuted = Color(0xFF8A909C),
            track = Color(0xFF2E3440),
            ringTrack = Color(0xFF2A2F39),
            outline = Color(0xFF3A404C),
            accent = Color(0xFFA9BCFF),
            onAccent = Color(0xFF10151F),
            info = Tint(Color(0xFF1C2236), Color(0xFFDCE3FF), Color(0xFFAEB9DA)),
            resetChip = Tint(Color(0xFF232B44), Color(0xFFA9BCFF)),
            warning = WarningTint(Color(0xFF2B2418), Color(0xFFF6DDB0), icon = Color(0xFFF5B544), action = Color(0xFFF5B544)),
            positive = Tint(Color(0xFF1B2E24), Color(0xFFBDEFD0)),
            avatars = listOf(
                Tint(Color(0xFF26304D), Color(0xFFA9BCFF)),
                Tint(Color(0xFF3D2F1A), Color(0xFFF5B544)),
                Tint(Color(0xFF262A31), Color(0xFFA3A9B5)),
            ),
            heatmap = listOf(Color(0xFF22262E), Color(0xFF1F4A33), Color(0xFF2E7A50), Color(0xFF45A86F), Color(0xFF7BE0A3)),
            chartPastDay = Color(0xFF3E8F60),
            low = 0xFF5BD08A, medium = 0xFFF5B544, high = 0xFFFF7A6B,
        )

        val Light = ColorTokens(
            background = Color(0xFFF4F5F8),
            surface = Color(0xFFFFFFFF),
            surfaceBorder = Color(0xFFE3E6EC),
            surfaceTile = Color(0xFFEEF0F4),
            skeleton = Color(0xFFE6E9EE),
            text = Color(0xFF15181D),
            textSecondary = Color(0xFF5A616E),
            textTertiary = Color(0xFF3B414C),
            textMuted = Color(0xFF6B717D),
            track = Color(0xFFDDE1E8),
            ringTrack = Color(0xFFE3E6EC),
            outline = Color(0xFFC5CAD3),
            accent = Color(0xFF3050C8),
            onAccent = Color(0xFFFFFFFF),
            info = Tint(Color(0xFFE8EDFF), Color(0xFF1B2A66), Color(0xFF46557F)),
            resetChip = Tint(Color(0xFFE3E9FF), Color(0xFF3050C8)),
            warning = WarningTint(Color(0xFFFDF1DC), Color(0xFF6B4300), icon = Color(0xFFB86E00), action = Color(0xFF8A5200)),
            positive = Tint(Color(0xFFDDF3E6), Color(0xFF0F5A2E)),
            avatars = listOf(
                Tint(Color(0xFFDDE4FF), Color(0xFF3050C8)),
                Tint(Color(0xFFFCEBCF), Color(0xFFB86E00)),
                Tint(Color(0xFFE6E9EE), Color(0xFF5A616E)),
            ),
            heatmap = listOf(Color(0xFFE6E9EE), Color(0xFFBFE8CF), Color(0xFF7FCF9F), Color(0xFF3FAE6E), Color(0xFF1E7F47)),
            chartPastDay = Color(0xFF8FD3AA),
            low = 0xFF1E9B53, medium = 0xFFB86E00, high = 0xFFD23F3F,
        )

        private val NeutralDark = Dark.neutral()
        private val NeutralLight = Light.neutral()

        fun of(light: Boolean, greyscale: Boolean) = when {
            greyscale -> if (light) NeutralLight else NeutralDark
            else -> if (light) Light else Dark
        }
    }
}

/**
 * The bars' levels on Android: the redesign's green / amber / red, with `core`'s thresholds; in
 * accessibility mode (#12) `core`'s greyscale palettes, unchanged (brightness plus the notch).
 */
fun usagePalette(greyscale: Boolean, light: Boolean): UsagePalette {
    if (greyscale) return UsagePalette.of(greyscale = true, light = light)
    val tokens = ColorTokens.of(light, greyscale = false)
    return UsagePalette(
        isGreyscale = false,
        low = tokens.low, medium = tokens.medium, high = tokens.high,
        track = null, trackOutline = null, notStarted = null, highNotch = 0xFF000000,
    )
}

/**
 * The tokens as a [CardPalette], for the drawing code that takes one ([UsageBarPainter],
 * [Heatmap]): the card is [ColorTokens.surface], the even-pace line [ColorTokens.textMuted].
 */
fun cardPalette(light: Boolean): CardPalette {
    // Only the neutral tokens, which accessibility mode leaves as they are.
    val t = ColorTokens.of(light, greyscale = false)
    fun Color.argb() = toArgb().toLong() and 0xFFFFFFFFL
    return CardPalette(
        isLight = light,
        background = t.surface.argb(),
        text = t.text.argb(),
        secondary = t.textSecondary.argb(),
        track = t.track.argb(),
        border = t.surfaceBorder.argb(),
        grid = t.surfaceBorder.argb(),
        pace = t.textMuted.argb(),
    )
}

/** Everything the UI colours with: the tokens, and the bars' and cards' palettes. */
@Immutable
data class AiQuotaColors(val tokens: ColorTokens, val card: CardPalette, val usage: UsagePalette, val isLight: Boolean) {
    /** A heatmap level's colour: the redesign's greens, in accessibility mode `core`'s greys. */
    fun heatmapLevel(level: Int): Color =
        if (usage.isGreyscale) Color(Heatmap.levelColor(level, usage, card)) else tokens.heatmap[level]

    /** The outline of a heatmap day without data. */
    val heatmapNoData: Color
        get() = if (usage.isGreyscale) Color(Heatmap.noDataOutline(usage, card)) else tokens.outline

    /** The 7-day chart's past days: dimmed green, in accessibility mode the dimmed low grey. */
    val chartPastDay: Color
        get() = if (usage.isGreyscale) lerp(tokens.surface, Color(usage.low), 0.6f) else tokens.chartPastDay

    /** The avatar colours of the account at [index]. */
    fun avatar(index: Int): Tint = tokens.avatars[Math.floorMod(index, tokens.avatars.size)]

    companion object {
        fun of(light: Boolean, greyscale: Boolean) =
            AiQuotaColors(ColorTokens.of(light, greyscale), cardPalette(light), usagePalette(greyscale, light), light)
    }
}

val LocalAiQuotaColors = staticCompositionLocalOf { AiQuotaColors.of(light = false, greyscale = false) }

/** The redesign's radii (REDESIGN.md 2.3). */
object AiQuotaShapes {
    val card = RoundedCornerShape(24.dp)
    val hero = RoundedCornerShape(28.dp)
    val settingsGroup = RoundedCornerShape(22.dp)
    val banner = RoundedCornerShape(20.dp)
    val tile = RoundedCornerShape(16.dp)
    val avatar = RoundedCornerShape(12.dp)
    val chip = RoundedCornerShape(10.dp)
    val pill = CircleShape
}

/** The redesign's spacing (REDESIGN.md 2.3). */
object AiQuotaSpacing {
    val screen = 16.dp
    val cardGap = 12.dp
    val cardPadding = 16.dp
    val tileHorizontal = 14.dp
    val tileVertical = 12.dp
    val tileGap = 8.dp
    /** Touch targets, also of the round icon buttons. */
    val touchTarget = 48.dp
}

/** Light or dark (by default following the system, #19), and neutral colours with the greyscale
 * palette in accessibility mode (#12). */
@Composable
fun AiQuotaTheme(dark: Boolean, greyscale: Boolean, content: @Composable () -> Unit) {
    val colors = AiQuotaColors.of(light = !dark, greyscale = greyscale)
    val t = colors.tokens
    val inversePrimary = ColorTokens.of(light = dark, greyscale = greyscale).accent
    val error = Color(colors.usage.high)
    val scheme = if (dark) {
        darkColorScheme(
            primary = t.accent, onPrimary = t.onAccent,
            primaryContainer = t.resetChip.container, onPrimaryContainer = t.resetChip.content,
            secondaryContainer = t.resetChip.container, onSecondaryContainer = t.resetChip.content,
            background = t.background, onBackground = t.text,
            surface = t.surface, onSurface = t.text,
            surfaceVariant = t.surfaceTile, onSurfaceVariant = t.textSecondary,
            surfaceContainerLowest = t.background, surfaceContainerLow = t.surface,
            surfaceContainer = t.surface, surfaceContainerHigh = t.surfaceTile, surfaceContainerHighest = t.surfaceTile,
            inverseSurface = t.text, inverseOnSurface = t.background, inversePrimary = inversePrimary,
            outline = t.outline, outlineVariant = t.surfaceBorder,
            error = error, onError = t.onAccent,
        )
    } else {
        lightColorScheme(
            primary = t.accent, onPrimary = t.onAccent,
            primaryContainer = t.resetChip.container, onPrimaryContainer = t.resetChip.content,
            secondaryContainer = t.resetChip.container, onSecondaryContainer = t.resetChip.content,
            background = t.background, onBackground = t.text,
            surface = t.surface, onSurface = t.text,
            surfaceVariant = t.surfaceTile, onSurfaceVariant = t.textSecondary,
            surfaceContainerLowest = t.surface, surfaceContainerLow = t.surface,
            surfaceContainer = t.surface, surfaceContainerHigh = t.surfaceTile, surfaceContainerHighest = t.surfaceTile,
            inverseSurface = t.text, inverseOnSurface = t.background, inversePrimary = inversePrimary,
            outline = t.outline, outlineVariant = t.surfaceBorder,
            error = error, onError = t.onAccent,
        )
    }
    val shapes = Shapes(
        extraSmall = AiQuotaShapes.chip,
        small = RoundedCornerShape(12.dp),
        medium = AiQuotaShapes.tile,
        large = AiQuotaShapes.card,
        extraLarge = AiQuotaShapes.hero,
    )
    CompositionLocalProvider(LocalAiQuotaColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = AiQuotaTypography, shapes = shapes, content = content)
    }
}
