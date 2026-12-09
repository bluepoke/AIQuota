package eu.schicht8.aiquota.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import eu.schicht8.aiquota.core.UsageSection
import eu.schicht8.aiquota.render.UsageBarPainter

/**
 * A usage bar, drawn by [UsageBarPainter] - the same drawing code as the widgets' bars (#20).
 */
@Composable
fun UsageBar(section: UsageSection, modifier: Modifier = Modifier) {
    val colors = LocalAiQuotaColors.current
    Canvas(modifier.fillMaxWidth().height(UsageBarPainter.HEIGHT_DP.dp)) {
        drawIntoCanvas { canvas ->
            UsageBarPainter.draw(canvas.nativeCanvas, section, size.width, density, colors.card, colors.usage, colors.card.background.toInt())
        }
    }
}
