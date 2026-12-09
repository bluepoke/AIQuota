package eu.schicht8.aiquota.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import eu.schicht8.aiquota.core.UsagePalette
import eu.schicht8.aiquota.core.UsageSection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * Draws a usage ring (android/design/REDESIGN.md 4.3): from 12 o'clock clockwise, the track, the
 * forecast's projection as stripes radiating from the centre, from the value to the projected
 * value in the projected value's colour (butt ends),
 * the value arc with round caps in the level's colour (with the greyscale palette's notch above
 * 80%), segment gaps (5 for the session, 7 for the week) and the pace tick.
 *
 * The ring counterpart of [UsageBarPainter], and like it one drawing code for the app (the
 * Details hero, on a Compose canvas) and the Icon widget (as a bitmap, two rings in one).
 */
object UsageRingPainter {
    /** The segment gaps' length along the ring. */
    private const val SEGMENT_GAP_DP = 2.5f

    /** How far the gaps reach beyond the ring on each side, so no anti-aliased edge remains. */
    private const val SEGMENT_GAP_OVERHANG_DP = 1f

    /** The pace tick: its width along the ring, and how far it sticks out on each side. */
    private const val PACE_TICK_DP = 2.5f
    private const val PACE_OVERHANG_DP = 2f

    /** The greyscale palette's notch: its width, and its distance from the value's end. */
    private const val NOTCH_DP = 2f
    private const val NOTCH_INSET_DP = 4f

    /** The colours that aren't the levels'. [background]: what the ring sits on, for the
     * segment gaps; null cuts them out (a widget bitmap). [dim]: 0 for the level colours as
     * they are, up to 1 for [background]-ward faded ones (the Icon widget's inner ring). */
    data class Colors(
        val track: Int,
        val pace: Int,
        val background: Int?,
        val dimTowards: Int = background ?: track,
        val dim: Float = 0f,
    )

    /**
     * Draws a ring of [radius] (the stroke's centre line) and [stroke] width around ([cx], [cy]).
     * [section] null: no values yet - only the track and its segments ([emptySections]).
     * [paceOverhangDp]: how far the pace tick sticks out on each side of the ring.
     */
    fun draw(
        canvas: Canvas,
        section: UsageSection?,
        cx: Float,
        cy: Float,
        radius: Float,
        stroke: Float,
        density: Float,
        usage: UsagePalette,
        colors: Colors,
        emptySections: Int = 0,
        paceOverhangDp: Float = PACE_OVERHANG_DP,
    ) {
        fun dp(value: Float) = value * density
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val circumference = (2 * PI * radius).toFloat()
        fun degrees(length: Float) = length / circumference * 360f
        fun angleOf(fraction: Double) = START_ANGLE + 360f * fraction.coerceIn(0.0, 1.0).toFloat()
        val outlineOnly = section?.outlineOnly == true

        // Track: a ring, or only its edges while no session has started.
        val track = if (outlineOnly) (usage.notStarted ?: colors.track.toLong()).toInt() else (usage.track?.toInt() ?: colors.track)
        if (outlineOnly) {
            paint.stroke(track, dp(1.5f))
            canvas.drawCircle(cx, cy, radius + stroke / 2 - dp(0.75f), paint)
            canvas.drawCircle(cx, cy, radius - stroke / 2 + dp(0.75f), paint)
        } else {
            paint.stroke(track, stroke)
            canvas.drawCircle(cx, cy, radius, paint)
            usage.trackOutline?.let { outline ->
                paint.stroke(outline.toInt(), dp(1f))
                canvas.drawCircle(cx, cy, radius + stroke / 2 - dp(0.5f), paint)
                canvas.drawCircle(cx, cy, radius - stroke / 2 + dp(0.5f), paint)
            }
        }

        if (section != null) {
            val clamped = section.percent.coerceIn(0, 100)
            val level = dimmed(usage.forPercent(clamped).toInt(), colors)
            val valueSweep = 360f * clamped / 100f

            // Projection: the projected value's colour, in stripes radiating from the centre, from
            // the value to the projected value. Measured along the ring's centre line like the bars'
            // stripes, and anchored at 12 o'clock, so they don't shift as the value changes.
            val projected = section.projectedPercent?.coerceIn(0.0, 100.0)
            if (projected != null && projected > clamped) {
                val projectedSweep = 360f * projected.toFloat() / 100f
                val sector = sector(cx, cy, radius, stroke, START_ANGLE + valueSweep, projectedSweep - valueSweep)
                canvas.withClip(sector) {
                    // A short arc with butt ends is a wedge whose sides point at the centre.
                    paint.stroke(dimmed(usage.forPercent(Math.rint(projected).toInt()).toInt(), colors), stroke + 2 * dp(1f))
                    paint.strokeCap = Paint.Cap.BUTT
                    val period = degrees(dp(UsageBarPainter.STRIPE_PERIOD_DP))
                    val stripe = degrees(dp(UsageBarPainter.STRIPE_DP))
                    var angle = floor((valueSweep - stripe) / period) * period
                    while (angle < projectedSweep) {
                        canvas.drawArc(oval, START_ANGLE + angle, stripe, false, paint)
                        angle += period
                    }
                }
            }

            // Value
            if (clamped > 0) {
                paint.stroke(level, stroke)
                paint.strokeCap = if (clamped >= 100) Paint.Cap.BUTT else Paint.Cap.ROUND
                canvas.drawArc(oval, START_ANGLE, valueSweep, false, paint)
                paint.strokeCap = Paint.Cap.BUTT
                if (usage.marksHighLevel && UsagePalette.isHigh(clamped)) {
                    // As on the bars: a notch just before the value's (rounded) end.
                    val end = valueSweep + degrees(stroke / 2) - degrees(dp(NOTCH_INSET_DP) + dp(NOTCH_DP) / 2)
                    radialTick(canvas, paint, cx, cy, radius, stroke, START_ANGLE + end, dp(NOTCH_DP), usage.highNotch.toInt())
                }
            }
        }

        // Segments: gaps in the background colour, centred on the boundaries, over everything.
        val sections = section?.sections ?: emptySections
        if (sections >= 2) {
            val gapStroke = stroke + 2 * dp(SEGMENT_GAP_OVERHANG_DP)
            val gapSweep = degrees(dp(SEGMENT_GAP_DP))
            when {
                outlineOnly -> paint.stroke(track, gapStroke)
                colors.background != null -> paint.stroke(colors.background, gapStroke)
                else -> paint.cutStroke(gapStroke)
            }
            for (i in 0 until sections) {
                canvas.drawArc(oval, START_ANGLE + 360f * i / sections - gapSweep / 2, gapSweep, false, paint)
            }
        }

        // Pace tick: where even usage over the window would be by now.
        section?.paceFraction?.let { pace ->
            radialTick(canvas, paint, cx, cy, radius, stroke + 2 * dp(paceOverhangDp), angleOf(pace), dp(PACE_TICK_DP), colors.pace)
        }
    }

    /**
     * The Icon widget's double ring on a 64-unit canvas, scaled to [sizePx]: outer = session
     * (r 28, stroke 6), inner = week (r 19, stroke 5, in faded level colours). Null sections:
     * empty segmented rings (5 / 7), for "no values yet". The centre stays free for the caller's
     * countdown or "?". Each ring has its pace tick in [pace] (both in full colour, as on the
     * bars), when the sections carry one. [dimmed]: faded, for stale values.
     */
    fun doubleRingBitmap(
        sizePx: Int,
        session: UsageSection?,
        week: UsageSection?,
        usage: UsagePalette,
        track: Int,
        pace: Int,
        dimmed: Boolean,
    ): Bitmap {
        val side = max(sizePx, 1)
        val bitmap = createBitmap(side, side)
        val canvas = Canvas(bitmap)
        if (dimmed) canvas.saveLayerAlpha(null, UsageBarPainter.DIMMED_ALPHA)
        drawDoubleRing(canvas, side.toFloat(), session, week, usage, Colors(track, pace = pace, background = null))
        if (dimmed) canvas.restore()
        return bitmap
    }

    /** [doubleRingBitmap]'s drawing, [side] pixels square at the canvas' origin; also for the
     * app's "no account" state. [colors]' dim applies to the inner ring as [innerDim]. */
    fun drawDoubleRing(
        canvas: Canvas,
        side: Float,
        session: UsageSection?,
        week: UsageSection?,
        usage: UsagePalette,
        colors: Colors,
        innerDim: Float = INNER_DIM,
    ) {
        val unit = side / 64f
        // The design's 64-unit icon draws stripes and gaps at about 0.8 of the app's dp sizes.
        val scale = unit * 0.8f
        val c = side / 2
        // The pace ticks stick out half as far as in the app: the outer one stays inside the
        // bitmap, and the two keep clear of each other's ring.
        val overhang = PACE_OVERHANG_DP / 2
        draw(canvas, session, c, c, 28 * unit, 6 * unit, scale, usage, colors, SESSION_SECTIONS, overhang)
        draw(canvas, week, c, c, 19 * unit, 5 * unit, scale, usage, colors.copy(dim = innerDim), WEEK_SECTIONS, overhang)
    }

    /** How much the Icon widget's inner (week) ring is faded - "a lighter shade" of the level. */
    const val INNER_DIM = 0.35f

    const val SESSION_SECTIONS = 5
    const val WEEK_SECTIONS = 7

    /** 12 o'clock in [Canvas]'s angles (0 = 3 o'clock, clockwise). */
    private const val START_ANGLE = -90f

    private fun dimmed(color: Int, colors: Colors) =
        if (colors.dim <= 0f) color else ColorUtils.blendARGB(color, colors.dimTowards, colors.dim)

    /** The ring's part from [startAngle] over [sweep] degrees, with straight (butt) ends. */
    private fun sector(cx: Float, cy: Float, radius: Float, stroke: Float, startAngle: Float, sweep: Float) = Path().apply {
        val outer = radius + stroke / 2
        val inner = radius - stroke / 2
        arcTo(RectF(cx - outer, cy - outer, cx + outer, cy + outer), startAngle, sweep, true)
        arcTo(RectF(cx - inner, cy - inner, cx + inner, cy + inner), startAngle + sweep, -sweep, false)
        close()
    }

    /** A radial tick [width] wide across a ring [length] thick, at [angle]. */
    private fun radialTick(canvas: Canvas, paint: Paint, cx: Float, cy: Float, radius: Float, length: Float, angle: Float, width: Float, color: Int) {
        val rad = Math.toRadians(angle.toDouble())
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        paint.stroke(color, width)
        paint.strokeCap = Paint.Cap.BUTT
        val from = radius - length / 2
        val to = radius + length / 2
        canvas.drawLine(cx + dx * from, cy + dy * from, cx + dx * to, cy + dy * to, paint)
    }
}

/** Erases what's below along a stroke - the segment gaps in a bitmap whose background isn't known. */
internal fun Paint.cutStroke(width: Float) {
    cut(255)
    style = Paint.Style.STROKE
    strokeWidth = width
}
