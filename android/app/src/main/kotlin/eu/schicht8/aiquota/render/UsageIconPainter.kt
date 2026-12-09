package eu.schicht8.aiquota.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import eu.schicht8.aiquota.core.TrayPalette
import eu.schicht8.aiquota.core.UsagePalette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the icon shows: the usage, "?" (no values: login required, no account) or a warning
 * triangle (offline). */
sealed interface IconContent {
    /** [creditPercent]: a third bar, when credits are reported. [sessionRemaining]: the
     * countdown ring (fraction of the 5 hours left); null draws none. [weeklyPace]: the week
     * bar's pace marker; null draws none. */
    data class Usage(
        val sessionPercent: Int,
        val weeklyPercent: Int,
        val creditPercent: Int?,
        val sessionRemaining: Double?,
        val sessionNotStarted: Boolean,
        val weeklyPace: Double?,
    ) : IconContent

    data object Unavailable : IconContent
    data object Warning : IconContent
}

/**
 * The Windows tray icon (AIQuota/TrayIconFactory.cs), drawn by the same rules for the Icon
 * widget (#20): session, week and (if reported) credit bars stacked, the session countdown
 * ring around them and the weekly pace marker. Drawn on the tray icon's 32-unit canvas,
 * scaled to the bitmap's size, so it's sharp at any size.
 */
object UsageIconPainter {
    private const val SIZE = 32f

    fun bitmap(sizePx: Int, content: IconContent, palette: TrayPalette, dimmed: Boolean): Bitmap {
        val bitmap = createBitmap(max(sizePx, 1), max(sizePx, 1))
        val canvas = Canvas(bitmap)
        if (dimmed) canvas.saveLayerAlpha(null, UsageBarPainter.DIMMED_ALPHA)
        canvas.scale(bitmap.width / SIZE, bitmap.height / SIZE)
        when (content) {
            is IconContent.Usage -> {
                drawBars(canvas, content, palette)
                content.sessionRemaining?.let { drawSessionRing(canvas, it, palette, content.sessionNotStarted) }
            }
            IconContent.Unavailable -> drawUnavailable(canvas, palette)
            IconContent.Warning -> drawWarning(canvas, palette)
        }
        if (dimmed) canvas.restore()
        return bitmap
    }

    /** Session and week bars - and credits, as a third, thinner one - inset far enough from the
     * edge to leave room for the countdown ring. */
    private fun drawBars(canvas: Canvas, usage: IconContent.Usage, palette: TrayPalette) {
        val weekRect: RectF
        val credit = usage.creditPercent
        if (credit != null) {
            weekRect = RectF(4f, 12f, SIZE - 4f, 19f)
            drawBar(canvas, usage.sessionPercent, RectF(4f, 4f, SIZE - 4f, 11f), palette, usage.sessionNotStarted)
            drawBar(canvas, usage.weeklyPercent, weekRect, palette)
            drawBar(canvas, credit, RectF(4f, 20f, SIZE - 4f, 27f), palette)
        } else {
            weekRect = RectF(4f, 17f, SIZE - 4f, 28f)
            drawBar(canvas, usage.sessionPercent, RectF(4f, 4f, SIZE - 4f, 15f), palette, usage.sessionNotStarted)
            drawBar(canvas, usage.weeklyPercent, weekRect, palette)
        }
        usage.weeklyPace?.let { drawPaceMarker(canvas, weekRect, it, palette) }
    }

    private fun drawBar(canvas: Canvas, percent: Int, rect: RectF, palette: TrayPalette, outlineOnly: Boolean = false) {
        val clamped = percent.coerceIn(0, 100)
        val radius = min(4f, (rect.height() / 2).toInt().toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        if (outlineOnly) {
            val width = 2f
            paint.stroke(palette.notStarted.toInt(), width)
            canvas.drawRoundRect(inset(rect, width / 2), radius - width / 2, radius - width / 2, paint)
        } else {
            paint.fill(palette.track.toInt())
            canvas.drawRoundRect(rect, radius, radius, paint)
            palette.trackOutline?.let { outline ->
                // 1.5 units on the 32-unit canvas, as on Windows.
                val width = 1.5f
                paint.stroke(outline.toInt(), width)
                canvas.drawRoundRect(inset(rect, width / 2), radius - width / 2, radius - width / 2, paint)
            }
        }

        val fillWidth = max((rect.width() * clamped / 100.0).roundToInt(), if (clamped > 0) 6 else 0)
        if (fillWidth > 0) {
            val fill = RectF(rect.left, rect.top, rect.left + min(fillWidth.toFloat(), rect.width()), rect.bottom)
            paint.fill(palette.forPercent(clamped).toInt())
            canvas.drawRoundRect(fill, radius, radius, paint)
            if (palette.marksHighLevel && UsagePalette.isHigh(clamped)) {
                // The greyscale palette's cue above 80%: fill, gap, short cap.
                canvas.withClip(Path().apply { addRoundRect(fill, radius, radius, Path.Direction.CW) }) {
                    paint.fill(palette.highNotch.toInt())
                    canvas.drawRect(fill.right - 3f - 2f, fill.top, fill.right - 3f, fill.bottom, paint)
                }
            }
        }
    }

    /** A tick across the week bar where even usage would be by now, with an outline in the
     * opposite tone; clipped to the bar's rounded shape. */
    private fun drawPaceMarker(canvas: Canvas, bar: RectF, pace: Double, palette: TrayPalette) {
        val core = 2f
        val outline = 1f
        val half = core / 2
        val x = (bar.left + bar.width() * pace.coerceIn(0.0, 1.0).toFloat()).coerceIn(bar.left + half, bar.right - half)
        val radius = min(4f, (bar.height() / 2).toInt().toFloat())
        canvas.withClip(Path().apply { addRoundRect(bar, radius, radius, Path.Direction.CW) }) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.fill(palette.paceOutline.toInt())
            canvas.drawRect(x - half - outline, bar.top, x + half + outline, bar.bottom, paint)
            paint.fill(palette.paceCore.toInt())
            canvas.drawRect(x - half, bar.top, x + half, bar.bottom, paint)
        }
    }

    /** The countdown frame along the icon's rounded edge: 5 segments, one per hour of the
     * session, clockwise from the top; an hour that has passed isn't drawn, the current one
     * partly. Dimmed (the "not started" colour) while no session runs. */
    private fun drawSessionRing(canvas: Canvas, remaining: Double, palette: TrayPalette, notStarted: Boolean) {
        val penWidth = 2.4f
        val radius = 8f
        val segments = 5
        val gap = 4f
        val rect = RectF(penWidth / 2, penWidth / 2, SIZE - penWidth / 2, SIZE - penWidth / 2)
        val measure = PathMeasure(clockwiseRoundedSquare(rect, radius), false)
        val total = measure.length
        val segmentLength = total / segments
        val target = total * remaining.coerceIn(0.0, 1.0).toFloat()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            stroke((if (notStarted) palette.notStarted else palette.ring).toInt(), penWidth)
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until segments) {
            val start = i * segmentLength + gap / 2
            val end = (i + 1) * segmentLength - gap / 2
            if (end <= start || start >= target) continue
            val segment = Path()
            if (measure.getSegment(start, min(end, target), segment, true)) canvas.drawPath(segment, paint)
        }
    }

    /** A rounded square traced clockwise from top centre back to it. */
    private fun clockwiseRoundedSquare(rect: RectF, radius: Float) = Path().apply {
        val d = radius * 2
        val topMid = rect.centerX()
        moveTo(topMid, rect.top)
        lineTo(rect.right - radius, rect.top)
        arcTo(RectF(rect.right - d, rect.top, rect.right, rect.top + d), 270f, 90f, false)
        lineTo(rect.right, rect.bottom - radius)
        arcTo(RectF(rect.right - d, rect.bottom - d, rect.right, rect.bottom), 0f, 90f, false)
        lineTo(rect.left + radius, rect.bottom)
        arcTo(RectF(rect.left, rect.bottom - d, rect.left + d, rect.bottom), 90f, 90f, false)
        lineTo(rect.left, rect.top + radius)
        arcTo(RectF(rect.left, rect.top, rect.left + d, rect.top + d), 180f, 90f, false)
        lineTo(topMid, rect.top)
    }

    /** A grey circle with "?" - no values. */
    private fun drawUnavailable(canvas: Canvas, palette: TrayPalette) {
        val light = palette.isLight
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.stroke(if (light) 0xC85A5A5A.toInt() else 0xB4C8C8C8.toInt(), 4f)
        canvas.drawOval(RectF(3f, 3f, SIZE - 3f, SIZE - 3f), paint)
        drawGlyph(canvas, "?", 16f, if (light) 0xE6464646.toInt() else 0xDCC8C8C8.toInt(), 0f)
    }

    /** The warning triangle with "!" - offline. */
    private fun drawWarning(canvas: Canvas, palette: TrayPalette) {
        val triangle = Path().apply {
            moveTo(SIZE / 2, 3f)
            lineTo(SIZE - 3f, SIZE - 4f)
            lineTo(3f, SIZE - 4f)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.fill(palette.warningFill.toInt())
        canvas.drawPath(triangle, paint)
        palette.warningOutline?.let { outline ->
            paint.stroke(outline.toInt(), 2f)
            paint.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(triangle, paint)
        }
        drawGlyph(canvas, "!", 15f, palette.warningGlyph.toInt(), 2f)
    }

    private fun drawGlyph(canvas: Canvas, glyph: String, size: Float, color: Int, offsetY: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val metrics = paint.fontMetrics
        canvas.drawText(glyph, SIZE / 2, SIZE / 2 - (metrics.ascent + metrics.descent) / 2 + offsetY, paint)
    }

    private fun inset(rect: RectF, by: Float) = RectF(rect.left + by, rect.top + by, rect.right - by, rect.bottom - by)
}
