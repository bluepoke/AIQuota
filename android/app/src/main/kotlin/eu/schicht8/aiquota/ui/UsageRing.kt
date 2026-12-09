package eu.schicht8.aiquota.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.schicht8.aiquota.core.UsageSection
import eu.schicht8.aiquota.render.UsageRingPainter

/**
 * A usage ring (REDESIGN.md 4.3), drawn by [UsageRingPainter] - the same drawing code as the
 * Icon widget's rings. In the centre the percentage with a small `%` and, if given,
 * [countdown] below it. [description]: what TalkBack reads instead (see
 * [eu.schicht8.aiquota.core.Strings.ringDescription]). [background]: what the ring sits on,
 * the colour of the segment gaps.
 */
@Composable
fun UsageRing(
    section: UsageSection,
    description: String,
    modifier: Modifier = Modifier,
    countdown: String? = null,
    size: Dp = 140.dp,
    stroke: Dp = 12.dp,
    background: Color = LocalAiQuotaColors.current.tokens.surface,
) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    Box(modifier.size(size).clearAndSetSemantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            // As in the design: r 58 in 140, which leaves room for the pace tick sticking out.
            val radius = this.size.minDimension / 2 - strokePx / 2 - 6.dp.toPx()
            drawIntoCanvas { canvas ->
                UsageRingPainter.draw(
                    canvas.nativeCanvas, section, center.x, center.y, radius, strokePx, density, colors.usage,
                    UsageRingPainter.Colors(track = t.ringTrack.toArgb(), pace = t.text.toArgb(), background = background.toArgb()),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                buildAnnotatedString {
                    append(section.percent.toString())
                    withStyle(SpanStyle(fontSize = AiQuotaText.percentSign.fontSize, color = t.textSecondary)) { append("%") }
                },
                style = AiQuotaText.ringValue,
                color = t.text,
            )
            countdown?.let { Text(it, style = AiQuotaText.number.copy(fontSize = 13.sp), color = t.textTertiary) }
        }
    }
}
