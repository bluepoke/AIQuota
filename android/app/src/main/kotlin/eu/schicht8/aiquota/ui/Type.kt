package eu.schicht8.aiquota.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.schicht8.aiquota.R

// The redesign's fonts (REDESIGN.md 2.2), as downloadable fonts from Google Fonts via Google Play
// services. Until they are loaded, or on a device without Play services, the system's sans
// serif stands in.
private val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

private val inter = GoogleFont("Inter")
private val spaceGrotesk = GoogleFont("Space Grotesk")

/** Text: Inter 400 / 500 / 600. */
val TextFontFamily = FontFamily(
    Font(inter, provider, FontWeight.Normal),
    Font(inter, provider, FontWeight.Medium),
    Font(inter, provider, FontWeight.SemiBold),
)

/** Numbers (percentages, countdowns, the app title): Space Grotesk 500-700. */
val NumberFontFamily = FontFamily(
    Font(spaceGrotesk, provider, FontWeight.Medium),
    Font(spaceGrotesk, provider, FontWeight.SemiBold),
    Font(spaceGrotesk, provider, FontWeight.Bold),
)

/** Tabular figures, so countdowns and percentages don't jump while they change. */
private const val TABULAR = "tnum"

/**
 * Material's type scale in Inter, with the redesign's roles: screen title (top bar) =
 * [Typography.titleLarge], card title = [Typography.titleMedium], section heading in a card =
 * [Typography.titleSmall], body = [Typography.bodyLarge] / [Typography.bodyMedium], caption and
 * status = [Typography.bodySmall].
 */
val AiQuotaTypography: Typography = Typography().run {
    fun TextStyle.inter() = copy(fontFamily = TextFontFamily)
    Typography(
        displayLarge = displayLarge.inter(),
        displayMedium = displayMedium.inter(),
        displaySmall = displaySmall.inter(),
        headlineLarge = headlineLarge.inter(),
        headlineMedium = headlineMedium.inter(),
        headlineSmall = headlineSmall.inter(),
        titleLarge = titleLarge.inter().copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.inter().copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.inter().copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.inter().copy(fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = bodyMedium.inter().copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = bodySmall.inter().copy(fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge = labelLarge.inter(),
        labelMedium = labelMedium.inter(),
        labelSmall = labelSmall.inter(),
    )
}

/** The redesign's text roles beyond Material's scale (REDESIGN.md 2.2); colours at the call site. */
object AiQuotaText {
    /** The overview's "AIQuota". */
    val appTitle = TextStyle(
        fontFamily = NumberFontFamily, fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp,
    )

    /** A metric tile's percentage; the `%` sign in [percentSign]. */
    val tileValue = TextStyle(
        fontFamily = NumberFontFamily, fontWeight = FontWeight.SemiBold, fontFeatureSettings = TABULAR,
        fontSize = 32.sp, lineHeight = 1.em,
    )

    /** A ring's percentage in the Details hero. */
    val ringValue = tileValue.copy(fontSize = 34.sp)

    /** The small `%` after [tileValue] and [ringValue] (in `textSecondary`). */
    val percentSign = TextStyle(
        fontFamily = NumberFontFamily, fontWeight = FontWeight.Medium, fontFeatureSettings = TABULAR,
        fontSize = 18.sp,
    )

    /** Smaller numbers; the size at the call site. */
    val number = TextStyle(fontFamily = NumberFontFamily, fontWeight = FontWeight.Medium, fontFeatureSettings = TABULAR)

    /** Numbers next to [bodyCompact]: a ring's countdown, percentages in lists, progress. */
    val numberCompact = number.copy(fontSize = 13.sp)

    /** Text in tight places: warnings, further limits, hints and status in a card. */
    val bodyCompact = AiQuotaTypography.bodyMedium.copy(fontSize = 13.sp)

    /** A text button next to [bodyCompact]. */
    val actionCompact = AiQuotaTypography.titleSmall.copy(fontSize = 13.sp)

    /** Below the [appTitle]. */
    val subtitle = AiQuotaTypography.bodySmall.copy(fontSize = 13.sp)

    /** The smallest text: the heatmap's legend and month names, weekdays, captions of small tiles. */
    val finePrint = AiQuotaTypography.bodySmall.copy(fontSize = 11.sp)

    /** A settings group's label - uppercase it at the call site, in `accent`. */
    val groupLabel = TextStyle(
        fontFamily = TextFontFamily, fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.6.sp,
    )
}
