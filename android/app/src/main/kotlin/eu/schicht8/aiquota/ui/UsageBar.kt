package eu.schicht8.aiquota.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import eu.schicht8.aiquota.core.UsageSection
import eu.schicht8.aiquota.render.UsageBarPainter

/**
 * A usage bar, drawn by [UsageBarPainter] - the same drawing code as the widgets' bars (#20).
 * [barHeightDp]: [UsageBarPainter.BAR_HEIGHT_DP] or [UsageBarPainter.COMPACT_BAR_HEIGHT_DP].
 * [background]: what the bar sits on (the card, or a tile), the colour of the segment gaps.
 */
@Composable
fun UsageBar(
    section: UsageSection,
    modifier: Modifier = Modifier,
    barHeightDp: Float = UsageBarPainter.BAR_HEIGHT_DP,
    background: Color = LocalAiQuotaColors.current.tokens.surface,
) {
    val colors = LocalAiQuotaColors.current
    Canvas(modifier.fillMaxWidth().height(UsageBarPainter.heightDp(barHeightDp).dp)) {
        drawIntoCanvas { canvas ->
            UsageBarPainter.draw(
                canvas.nativeCanvas, section, size.width, density, colors.card, colors.usage,
                background.toArgb(), barHeightDp,
            )
        }
    }
}
