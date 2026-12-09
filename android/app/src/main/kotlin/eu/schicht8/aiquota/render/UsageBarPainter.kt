package eu.schicht8.aiquota.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import eu.schicht8.aiquota.core.CardPalette
import eu.schicht8.aiquota.core.UsagePalette
import eu.schicht8.aiquota.core.UsageSection
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a usage bar as the Windows flyout draws it (AIQuota/UsageBarRenderer.cs DrawBar):
 * track, the forecast's projection as a dimmed, hatched extension, the fill in the level's
 * colour (with a notch above 80% in the greyscale palette), scale ticks, and the pace marker.
 * An outline-only track while no session has started.
 *
 * One drawing code for the app's cards (on a Compose canvas) and the home screen widgets (as a
 * bitmap, #20), sized by the caller in pixels for the screen's density, so it stays sharp.
 */
object UsageBarPainter {
    const val BAR_HEIGHT_DP = 8f

    /** Room above and below the bar for the pace marker, which sticks out by 3dp plus its outline. */
    const val MARKER_MARGIN_DP = 4.5f

    /** The whole height, marker included. */
    const val HEIGHT_DP = BAR_HEIGHT_DP + 2 * MARKER_MARGIN_DP

    /**
     * Draws [section] [width] pixels wide at the top of [canvas]. [background]: the colour
     * behind the bar, for the gaps of the scale ticks and around the pace marker; null cuts
     * those out instead (transparent) - for a bitmap whose background isn't known, like a
     * widget's.
     */
    fun draw(canvas: Canvas, section: UsageSection, width: Float, density: Float, card: CardPalette, usage: UsagePalette, background: Int?) {
        fun dp(value: Float) = value * density
        val height = dp(BAR_HEIGHT_DP)
        val top = dp(MARKER_MARGIN_DP)
        val radius = height / 2f
        val clamped = section.percent.coerceIn(0, 100)
        val trackColor = (usage.track ?: card.track).toInt()
        val outlineColor = (usage.notStarted ?: card.track).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Track
        if (section.outlineOnly) {
            val inset = dp(0.75f)
            paint.stroke(outlineColor, dp(1.5f))
            canvas.drawRoundRect(RectF(inset, top + inset, width - inset, top + height - inset), radius - inset, radius - inset, paint)
        } else {
            paint.fill(trackColor)
            canvas.drawRoundRect(RectF(0f, top, width, top + height), radius, radius, paint)
            usage.trackOutline?.let { outline ->
                val inset = dp(0.5f)
                paint.stroke(outline.toInt(), dp(1f))
                canvas.drawRoundRect(RectF(inset, top + inset, width - inset, top + height - inset), radius - inset, radius - inset, paint)
            }
        }

        // Projection: from the start to the projected level, dimmed and striped.
        val projected = section.projectedPercent
        if (projected != null && projected > clamped) {
            val level = projected.coerceIn(0.0, 100.0)
            val projectionWidth = min(max(width * (level / 100).toFloat(), height), width)
            val color = usage.forPercent(ceil(level).toInt()).toInt()
            canvas.withClip(roundRectPath(0f, top, projectionWidth, height, radius)) {
                paint.fill(withAlpha(color, 70))
                canvas.drawRect(0f, top, projectionWidth, top + height, paint)
                paint.stroke(withAlpha(color, 170), dp(1.5f))
                val spacing = dp(9f)
                var x = -height
                while (x < projectionWidth) {
                    canvas.drawLine(x, top + height, x + height, top, paint)
                    x += spacing
                }
            }
        }

        // Fill
        if (clamped > 0) {
            val fillWidth = min(max(width * clamped / 100f, height), width)
            paint.fill(usage.forPercent(clamped).toInt())
            canvas.drawRoundRect(RectF(0f, top, fillWidth, top + height), radius, radius, paint)
            if (usage.marksHighLevel && UsagePalette.isHigh(clamped)) {
                canvas.withClip(roundRectPath(0f, top, fillWidth, height, radius)) {
                    val notch = dp(2f)
                    val left = fillWidth - dp(4f) - notch
                    paint.fill(usage.highNotch.toInt())
                    canvas.drawRect(left, top, left + notch, top + height, paint)
                }
            }
        }

        // Scale ticks: thin gaps in the background colour (on an outline there's nothing to cut
        // a gap into, so they take the outline's colour).
        if (section.sections >= 2) {
            when {
                section.outlineOnly -> paint.fill(outlineColor)
                background != null -> paint.fill(withAlpha(background, 190))
                else -> paint.cut(190)
            }
            val tickWidth = max(1f, dp(1f).roundToInt().toFloat())
            for (i in 1 until section.sections) {
                val x = (width * i / section.sections - tickWidth / 2f).roundToInt().toFloat()
                canvas.drawRect(x, top, x + tickWidth, top + height, paint)
            }
        }

        // Pace marker: where even usage over the window would be by now.
        section.paceFraction?.let { pace ->
            val x = width * pace.coerceIn(0.0, 1.0).toFloat()
            val core = dp(2f)
            val outline = dp(1.5f)
            val markerTop = top - dp(3f)
            val markerHeight = height + dp(6f)
            if (background != null) paint.fill(background) else paint.cut(255)
            canvas.drawRect(x - core / 2 - outline, markerTop - outline, x + core / 2 + outline, markerTop + markerHeight + outline, paint)
            paint.fill(card.text.toInt())
            canvas.drawRect(x - core / 2, markerTop, x + core / 2, markerTop + markerHeight, paint)
        }
    }

    /** The bar as a bitmap [widthPx] wide, its background cut out. [dimmed]: faded, for stale
     * values. */
    fun bitmap(section: UsageSection, widthPx: Int, density: Float, card: CardPalette, usage: UsagePalette, dimmed: Boolean): Bitmap {
        val bitmap = createBitmap(max(widthPx, 1), ceil(HEIGHT_DP * density).toInt())
        val canvas = Canvas(bitmap)
        if (dimmed) canvas.saveLayerAlpha(null, DIMMED_ALPHA)
        draw(canvas, section, bitmap.width.toFloat(), density, card, usage, background = null)
        if (dimmed) canvas.restore()
        return bitmap
    }

    /** How much of stale values remains visible. */
    const val DIMMED_ALPHA = 100

    private fun roundRectPath(left: Float, top: Float, width: Float, height: Float, radius: Float) = Path().apply {
        addRoundRect(RectF(left, top, left + width, top + height), radius, radius, Path.Direction.CW)
    }
}

internal fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

internal fun Paint.fill(color: Int) {
    xfermode = null
    style = Paint.Style.FILL
    this.color = color
}

internal fun Paint.stroke(color: Int, width: Float) {
    xfermode = null
    style = Paint.Style.STROKE
    strokeWidth = width
    this.color = color
}

/** Erases what's below, to [alpha] - a gap that shows whatever is behind the bitmap. */
internal fun Paint.cut(alpha: Int) {
    style = Paint.Style.FILL
    color = withAlpha(0, alpha)
    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
}
