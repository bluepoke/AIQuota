package eu.schicht8.aiquota.ui

import android.graphics.Paint
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.annotation.DrawableRes
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import eu.schicht8.aiquota.core.Strings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.render.UsageBarPainter
import kotlinx.coroutines.delay
import java.time.Instant

// Small pieces of the redesign (REDESIGN.md 4.4), shared by the screens.

/** A 48dp round tonal icon button (`surfaceTile`) - the overview's add and settings buttons. */
@Composable
fun TonalIconButton(@DrawableRes icon: Int, contentDescription: String, onClick: () -> Unit, enabled: Boolean = true) {
    val t = LocalAiQuotaColors.current.tokens
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(AiQuotaSpacing.touchTarget),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = t.surfaceTile, contentColor = t.text,
            disabledContainerColor = t.surfaceTile, disabledContentColor = t.text.copy(alpha = 0.38f),
        ),
    ) {
        Icon(painterResource(icon), contentDescription = contentDescription, modifier = Modifier.size(20.dp))
    }
}

/** An account's avatar: the name's first letter on the account's tint, 38dp, 12dp radius. */
@Composable
fun Avatar(name: String, tint: Tint, modifier: Modifier = Modifier) {
    Box(
        modifier.size(38.dp).clip(AiQuotaShapes.avatar).background(tint.container),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            style = AiQuotaText.number.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = tint.content,
        )
    }
}

/**
 * A chip: 10dp radius, 12sp, 7×10dp padding, an optional leading 14dp icon or [leading] content
 * (e.g. [HatchSwatch]). With [onClick] it's tappable, with a 48dp touch target.
 */
@Composable
fun InfoChip(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    // Tappable: the visible chip stays small, the touch target around it is 48dp high; the
    // ripple shows on the chip itself.
    val interaction = remember { MutableInteractionSource() }
    val outer = if (onClick != null) {
        modifier.minimumInteractiveComponentSize()
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    } else {
        modifier
    }
    Box(outer, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.clip(AiQuotaShapes.chip).background(container)
                .let { if (onClick != null) it.indication(interaction, ripple()) else it }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            icon?.let { Icon(painterResource(it), contentDescription = null, tint = content, modifier = Modifier.size(14.dp)) }
            leading?.invoke()
            Text(text, style = MaterialTheme.typography.bodySmall, color = content)
        }
    }
}

/**
 * A warning in the warning container (REDESIGN.md 2.1): an icon, [text] and, if given, an
 * [action] button at the end. [roomy]: the settings' larger box, with the icon at the top.
 */
@Composable
fun WarningBox(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = R.drawable.ic_warning,
    roomy: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val warning = LocalAiQuotaColors.current.tokens.warning
    val radius = if (roomy) 14.dp else 12.dp
    val side = if (roomy) 14.dp else 12.dp
    val vertical = if (roomy) 6.dp else 4.dp
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(radius)).background(warning.container)
            .padding(start = side, end = if (action != null) 4.dp else side, top = vertical, bottom = vertical),
        verticalAlignment = if (roomy) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = warning.icon, modifier = Modifier.padding(vertical = 6.dp).size(18.dp))
        Text(text, Modifier.weight(1f).padding(vertical = 6.dp), style = AiQuotaText.bodyCompact, color = warning.content)
        action?.invoke()
    }
}

/** The forecast's stripes as a swatch (16×8dp by default), for legends and chips. */
@Composable
fun HatchSwatch(color: Color, modifier: Modifier = Modifier, width: Dp = 16.dp, height: Dp = 8.dp, radius: Dp = 2.dp) {
    Canvas(modifier.size(width, height).clip(RoundedCornerShape(radius))) {
        // Clipped by the modifier's rounded shape.
        drawIntoCanvas { canvas ->
            UsageBarPainter.drawStripes(
                canvas.nativeCanvas, Paint(Paint.ANTI_ALIAS_FLAG),
                0f, size.width, 0f, size.height, color.toArgb(), density,
            )
        }
    }
}

/** A dashed border in [color] along a rounded rectangle of [radius] - the login-required card's. */
fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp, dash: Dp = 4.dp, gap: Dp = 3.dp): Modifier = drawBehind {
    val stroke = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(radius.toPx() - stroke / 2),
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx()))),
    )
}

/** The current time, updated every second on the second - for countdowns with seconds. */
@Composable
fun rememberSecondTicker(): State<Instant> = produceState(Instant.now()) {
    while (true) {
        val now = Instant.now()
        value = now
        delay(1_000L - now.toEpochMilli() % 1_000L)
    }
}

/** A sub-screen's top bar (Details, Heatmap): back, title (20sp) with a status or subtitle line
 * below it, and optional [actions] on the right. */
@Composable
fun ScreenTopBar(
    title: String,
    subtitle: String?,
    strings: Strings,
    onBack: () -> Unit,
    actions: (@Composable () -> Unit)? = null,
) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BackButton(strings, onBack)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge, color = t.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = t.textSecondary) }
        }
        actions?.invoke()
    }
}

/** The skeletons' pulse (REDESIGN.md 5): opacity 1 → 0.45 → 1 over 1.6 s. */
@Composable
fun rememberPulse(): State<Float> =
    rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )

/** Fades with [pulse] - a skeleton while something loads. */
fun Modifier.pulsing(pulse: State<Float>): Modifier = graphicsLayer { alpha = pulse.value }

/** A placeholder block in the track colour; without [width] it fills the row. */
@Composable
fun SkeletonBlock(height: Dp, radius: Dp, width: Dp? = null) {
    val t = LocalAiQuotaColors.current.tokens
    Box(
        (if (width != null) Modifier.size(width, height) else Modifier.fillMaxWidth().height(height))
            .clip(RoundedCornerShape(radius)).background(t.track),
    )
}

/** A small indeterminate spinner - an account being refreshed, a login waiting. */
@Composable
fun Spinner(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp, stroke: Dp = 2.5.dp, track: Color = Color.Transparent) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        strokeWidth = stroke,
        trackColor = track,
        strokeCap = StrokeCap.Round,
    )
}
