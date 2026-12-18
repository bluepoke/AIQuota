using System.Drawing;
using System.Drawing.Drawing2D;

namespace AIQuota;

/// <summary>The usage the tray icon shows.</summary>
/// <param name="SessionRemainingFraction">How much of the session is left, as the countdown
/// ring; null draws no ring.</param>
/// <param name="SessionNotStarted">No 5-hour session is running yet (the API reported no
/// reset time): the session bar is drawn as an outline only and the countdown ring dimmed,
/// so a session that hasn't started can't be mistaken for one that just started.</param>
/// <param name="WeeklyPaceFraction">Elapsed fraction of the current 7-day window: draws the
/// weekly pace marker on the week bar at that position; null draws no marker.</param>
internal sealed record TrayIconValues(
    int SessionPercent, int WeeklyPercent, int? CreditPercent,
    double? SessionRemainingFraction, bool SessionNotStarted, double? WeeklyPaceFraction);

/// <summary>
/// Renders the small tray icon on the fly (two or three stacked progress bars - session,
/// weekly, and, when available, usage credits) so we don't need to ship .ico assets or
/// update them on every value change. At real tray size (commonly 16x16px) two legible
/// 2-digit numbers don't fit, so the bars themselves - fill length plus colour - carry the
/// at-a-glance signal; exact percentages are in the tooltip and context menu instead.
/// Every colour comes from the <see cref="UsagePalette"/> passed in, which also knows
/// whether the taskbar is light or dark.
/// </summary>
public static class TrayIconFactory
{
    private const int Size = 32;

    /// <param name="refreshing">A fetch is in flight: the same bars, dimmed and overlaid with
    /// a spinning-refresh glyph.</param>
    internal static Icon CreateUsageIcon(UsagePalette palette, TrayIconValues values, bool refreshing = false, bool updateAvailable = false) =>
        CreateIcon(palette, updateAvailable, g =>
        {
            DrawBars(g, values, Size, palette);
            if (values.SessionRemainingFraction is { } fraction)
                DrawSessionRing(g, fraction, Size, palette, values.SessionNotStarted);

            if (refreshing)
            {
                using var dimBrush = new SolidBrush(palette.RefreshDim);
                g.FillRectangle(dimBrush, 0, 0, Size, Size);
                DrawRefreshGlyph(g, Size, palette.RefreshGlyph);
            }
        });

    /// <summary>"?" in a ring: not logged in, or nothing fetched yet.</summary>
    internal static Icon CreateUnavailableIcon(UsagePalette palette, bool updateAvailable = false) =>
        CreateIcon(palette, updateAvailable, g => DrawUnavailable(g, Size, palette));

    /// <summary>Warning-triangle glyph, shown when a fetch fails with a network error
    /// (e.g. no internet connection) so it's visually distinct from the "?" unavailable
    /// icon (not logged in) and the spinning refresh icon (fetch in flight). Orange, or in
    /// the greyscale palette black with a white outline and a white "!", which reads on
    /// both a light and a dark taskbar.</summary>
    internal static Icon CreateWarningIcon(UsagePalette palette, bool updateAvailable = false) =>
        CreateIcon(palette, updateAvailable, g => DrawWarning(g, Size, palette));

    /// <summary>An icon with what <paramref name="draw"/> draws, and the update badge on top.</summary>
    private static Icon CreateIcon(UsagePalette palette, bool updateAvailable, Action<Graphics> draw)
    {
        using var bitmap = new Bitmap(Size, Size);
        using (var g = Graphics.FromImage(bitmap))
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.Clear(Color.Transparent);
            draw(g);
            if (updateAvailable)
                DrawUpdateBadge(g, Size, palette);
        }
        return ToIcon(bitmap);
    }

    /// <summary>Draws the session/weekly bars stacked in the middle of the icon, inset far
    /// enough from the edge to leave room for the session countdown ring, plus a third bar
    /// for usage credits when a value is available. The week bar gets the pace marker when
    /// there's a pace.</summary>
    private static void DrawBars(Graphics g, TrayIconValues values, int size, UsagePalette palette)
    {
        Rectangle weekRect;
        if (values.CreditPercent is { } credit)
        {
            weekRect = new Rectangle(4, 12, size - 8, 7);
            DrawBar(g, values.SessionPercent, new Rectangle(4, 4, size - 8, 7), palette, values.SessionNotStarted);
            DrawBar(g, values.WeeklyPercent, weekRect, palette);
            DrawBar(g, credit, new Rectangle(4, 20, size - 8, 7), palette);
        }
        else
        {
            weekRect = new Rectangle(4, 17, size - 8, 11);
            DrawBar(g, values.SessionPercent, new Rectangle(4, 4, size - 8, 11), palette, values.SessionNotStarted);
            DrawBar(g, values.WeeklyPercent, weekRect, palette);
        }

        if (values.WeeklyPaceFraction is { } pace)
            DrawPaceMarker(g, weekRect, pace, palette);
    }

    /// <summary>Draws the weekly pace marker: a vertical tick across the week bar at the
    /// position usage would have reached by now if the weekly quota were spread evenly over
    /// the 7 days, so "fill past the tick" reads as "ahead of pace". The tick is white on a
    /// dark taskbar and dark grey (greyscale palette: black) on a light one, kept apart from
    /// the fill colours, and has a 1px outline in the opposite tone so it stays visible over
    /// the fill and over the empty track. At 2px + 2x1px it shrinks to
    /// about 1px + outline at the common 16px tray size. Clipped to the bar's rounded shape,
    /// so a marker right at the start or end of the week doesn't stick out.</summary>
    private static void DrawPaceMarker(Graphics g, Rectangle bar, double paceFraction, UsagePalette palette)
    {
        const float coreWidth = 2f;
        const float outlineWidth = 1f;

        var halfCore = coreWidth / 2f;
        var x = bar.X + bar.Width * (float)Math.Clamp(paceFraction, 0.0, 1.0);
        x = Math.Clamp(x, bar.X + halfCore, bar.Right - halfCore);

        using var barPath = UsageBarRenderer.RoundedRect(bar, Math.Min(4, bar.Height / 2));
        var previousClip = g.Clip;
        g.SetClip(barPath, CombineMode.Intersect);

        using (var outlineBrush = new SolidBrush(palette.PaceOutline))
            g.FillRectangle(outlineBrush, x - halfCore - outlineWidth, bar.Y, coreWidth + 2 * outlineWidth, bar.Height);
        using (var coreBrush = new SolidBrush(palette.PaceCore))
            g.FillRectangle(coreBrush, x - halfCore, bar.Y, coreWidth, bar.Height);

        g.Clip = previousClip;
    }

    /// <summary>Draws a countdown frame that traces the icon's rounded-square edge - hugging
    /// the bars instead of a plain circle - showing how much of the current 5-hour session
    /// window is left before it resets. The outline is split into 5 gapped segments, one per
    /// hour of the session: a segment glows solid for each full hour still remaining, and the
    /// segment for the hour currently ticking away fills partially. There's no background
    /// track - an hour that has elapsed just isn't drawn at all - so the number of visible
    /// segments alone answers "how many hours are left" at a glance. Segments light up
    /// clockwise from top-center and go dark one by one as the reset approaches. Kept visually
    /// distinct from the usage bars so "time left" is never mistaken for "quota used": white on
    /// a dark taskbar and a very dark grey on a light one, or in the greyscale palette a mid
    /// grey that differs from the brightest fill (see <see cref="UsagePalette.Ring"/>). While <paramref
    /// name="notStarted"/> the segments are drawn dimmed: all 5 hours are still available, but
    /// the clock isn't ticking yet.</summary>
    private static void DrawSessionRing(Graphics g, double remainingFraction, int size, UsagePalette palette, bool notStarted)
    {
        const float penWidth = 2.4f;
        const float radius = 8f;
        const int segmentCount = 5;
        const float gap = 4f;

        var rect = new RectangleF(penWidth / 2f, penWidth / 2f, size - penWidth, size - penWidth);

        using var fullPath = ClockwiseRoundedSquarePath(rect, radius);
        fullPath.Flatten(null, 0.2f);
        var points = fullPath.PathPoints;

        var totalLength = PolylineLength(points);
        var segmentLength = totalLength / segmentCount;
        var targetLength = totalLength * (float)Math.Clamp(remainingFraction, 0.0, 1.0);

        using var fillPen = new Pen(notStarted ? palette.NotStarted : palette.Ring, penWidth) { StartCap = LineCap.Round, EndCap = LineCap.Round };

        for (var i = 0; i < segmentCount; i++)
        {
            var segmentStart = i * segmentLength + gap / 2f;
            var segmentEnd = (i + 1) * segmentLength - gap / 2f;
            if (segmentEnd <= segmentStart)
                continue;

            // An hour that has fully elapsed (no remaining time reaches this segment at all)
            // disappears entirely instead of lingering as an empty track.
            if (segmentStart >= targetLength)
                continue;

            var filledEnd = Math.Min(segmentEnd, targetLength);
            var fill = ExtractRange(points, segmentStart, filledEnd);
            if (fill.Count >= 2)
                g.DrawLines(fillPen, fill.ToArray());
        }
    }

    /// <summary>Builds an open path tracing a rounded square clockwise starting and ending at
    /// top-center (the "12 o'clock" position for the session countdown), so a prefix of its
    /// flattened points corresponds directly to "time elapsed clockwise from the top".</summary>
    private static GraphicsPath ClockwiseRoundedSquarePath(RectangleF rect, float radius)
    {
        var d = radius * 2f;
        var topMid = new PointF(rect.X + rect.Width / 2f, rect.Y);

        var path = new GraphicsPath();
        path.AddLine(topMid, new PointF(rect.Right - radius, rect.Y));
        path.AddArc(rect.Right - d, rect.Y, d, d, 270, 90);
        path.AddLine(new PointF(rect.Right, rect.Y + radius), new PointF(rect.Right, rect.Bottom - radius));
        path.AddArc(rect.Right - d, rect.Bottom - d, d, d, 0, 90);
        path.AddLine(new PointF(rect.Right - radius, rect.Bottom), new PointF(rect.X + radius, rect.Bottom));
        path.AddArc(rect.X, rect.Bottom - d, d, d, 90, 90);
        path.AddLine(new PointF(rect.X, rect.Bottom - radius), new PointF(rect.X, rect.Y + radius));
        path.AddArc(rect.X, rect.Y, d, d, 180, 90);
        path.AddLine(new PointF(rect.X + radius, rect.Y), topMid);
        return path;
    }

    private static float PolylineLength(PointF[] points)
    {
        var total = 0f;
        for (var i = 1; i < points.Length; i++)
            total += Distance(points[i - 1], points[i]);
        return total;
    }

    /// <summary>Extracts the sub-polyline of <paramref name="points"/> (a flattened path,
    /// walked start to end) spanning path-length range [<paramref name="from"/>, <paramref
    /// name="to"/>], interpolating both cut points so segment gaps land exactly where asked.</summary>
    private static List<PointF> ExtractRange(PointF[] points, float from, float to)
    {
        var result = new List<PointF>();
        if (to <= from)
            return result;

        var accumulated = 0f;
        var started = false;
        for (var i = 1; i < points.Length; i++)
        {
            var segmentLength = Distance(points[i - 1], points[i]);
            var segmentStart = accumulated;
            var segmentEnd = accumulated + segmentLength;
            accumulated = segmentEnd;

            if (segmentEnd < from)
                continue;
            if (segmentStart > to)
                break;

            if (!started)
            {
                var startT = segmentLength <= 0f ? 0f : Math.Clamp((from - segmentStart) / segmentLength, 0f, 1f);
                result.Add(Lerp(points[i - 1], points[i], startT));
                started = true;
            }

            if (segmentEnd >= to)
            {
                var endT = segmentLength <= 0f ? 0f : Math.Clamp((to - segmentStart) / segmentLength, 0f, 1f);
                result.Add(Lerp(points[i - 1], points[i], endT));
                break;
            }

            result.Add(points[i]);
        }
        return result;
    }

    private static PointF Lerp(PointF a, PointF b, float t) =>
        new(a.X + (b.X - a.X) * t, a.Y + (b.Y - a.Y) * t);

    private static float Distance(PointF a, PointF b)
    {
        var dx = b.X - a.X;
        var dy = b.Y - a.Y;
        return (float)Math.Sqrt(dx * dx + dy * dy);
    }

    private static void DrawUnavailable(Graphics g, int size, UsagePalette palette)
    {
        using var pen = new Pen(palette.UnavailableRing, 4f);
        var rect = new RectangleF(3, 3, size - 6, size - 6);
        g.DrawEllipse(pen, rect);

        using var font = new Font("Segoe UI", 16f, FontStyle.Bold, GraphicsUnit.Pixel);
        using var textBrush = new SolidBrush(palette.UnavailableGlyph);
        var textSize = g.MeasureString("?", font);
        g.DrawString("?", font, textBrush,
            (size - textSize.Width) / 2f,
            (size - textSize.Height) / 2f);
    }

    private static void DrawWarning(Graphics g, int size, UsagePalette palette)
    {
        using var trianglePath = new GraphicsPath();
        trianglePath.AddPolygon([
            new PointF(size / 2f, 3f),
            new PointF(size - 3f, size - 4f),
            new PointF(3f, size - 4f),
        ]);
        trianglePath.CloseFigure();

        using (var brush = new SolidBrush(palette.WarningFill))
            g.FillPath(brush, trianglePath);
        if (palette.WarningOutline is { } outline)
        {
            using var outlinePen = new Pen(outline, 2f) { LineJoin = LineJoin.Round };
            g.DrawPath(outlinePen, trianglePath);
        }

        using var textBrush = new SolidBrush(palette.WarningGlyph);
        using var font = new Font("Segoe UI", 15f, FontStyle.Bold, GraphicsUnit.Pixel);
        var textSize = g.MeasureString("!", font);
        g.DrawString("!", font, textBrush,
            (size - textSize.Width) / 2f,
            (size - textSize.Height) / 2f + 2f);
    }

    /// <summary>Small dot in the top-right corner flagging that a newer version is available
    /// (yellow, or in the greyscale palette the taskbar's contrast colour with an outline in
    /// the opposite tone) - drawn last so it sits on top of whatever the base icon already
    /// shows.</summary>
    private static void DrawUpdateBadge(Graphics g, int size, UsagePalette palette)
    {
        const float diameter = 11f;
        var rect = new RectangleF(size - diameter - 0.5f, 0.5f, diameter, diameter);

        using var border = new Pen(palette.BadgeBorder, palette.IsGreyscale ? 2f : 1.5f);
        using var fill = new SolidBrush(palette.BadgeFill);
        g.FillEllipse(fill, rect);
        g.DrawEllipse(border, rect);
    }

    /// <param name="outlineOnly">Draw the track as an outline instead of a filled shape - used
    /// for the session bar while no session has started yet.</param>
    private static void DrawBar(Graphics g, int percent, Rectangle rect, UsagePalette palette, bool outlineOnly = false)
    {
        var clamped = Math.Clamp(percent, 0, 100);
        var radius = Math.Min(4, rect.Height / 2);

        if (outlineOnly)
        {
            const float outlineWidth = 2f;
            var inset = RectangleF.Inflate(rect, -outlineWidth / 2f, -outlineWidth / 2f);
            using var outlinePath = UsageBarRenderer.RoundedRect(inset, radius - outlineWidth / 2f);
            using var outlinePen = new Pen(palette.NotStarted, outlineWidth);
            g.DrawPath(outlinePen, outlinePath);
        }
        else
        {
            using var trackPath = UsageBarRenderer.RoundedRect(rect, radius);
            using var trackBrush = new SolidBrush(palette.Track);
            g.FillPath(trackBrush, trackPath);

            if (palette.TrackOutline is { } outlineColor)
            {
                // 1.5px on the 32px canvas: about 1px at the common 16-24px tray sizes.
                const float outlineWidth = 1.5f;
                var inset = RectangleF.Inflate(rect, -outlineWidth / 2f, -outlineWidth / 2f);
                using var outlinePath = UsageBarRenderer.RoundedRect(inset, radius - outlineWidth / 2f);
                using var outlinePen = new Pen(outlineColor, outlineWidth);
                g.DrawPath(outlinePen, outlinePath);
            }
        }

        var fillWidth = Math.Max((int)Math.Round(rect.Width * clamped / 100.0), clamped > 0 ? 6 : 0);
        if (fillWidth > 0)
        {
            var fillRect = new Rectangle(rect.X, rect.Y, Math.Min(fillWidth, rect.Width), rect.Height);
            using var fillPath = UsageBarRenderer.RoundedRect(fillRect, radius);
            using var fillBrush = new SolidBrush(palette.ForPercent(clamped));
            g.FillPath(fillBrush, fillPath);

            if (palette.MarksHighLevel && UsagePalette.IsHigh(clamped))
                DrawHighNotch(g, fillPath, fillRect, palette.HighNotch);
        }
    }

    /// <summary>The greyscale palette's shape cue for a level above 80%: a contrasting
    /// notch across the fill just inside its end - the bar reads as "fill, gap, short cap" -
    /// so it can be told apart from the 50-80% level by shape, not just by brightness.
    /// Clipped to the fill's rounded shape.</summary>
    private static void DrawHighNotch(Graphics g, GraphicsPath fillPath, RectangleF fill, Color color)
    {
        const float notchWidth = 2f;
        const float capWidth = 3f;

        var previousClip = g.Clip;
        g.SetClip(fillPath, CombineMode.Intersect);
        using (var brush = new SolidBrush(color))
            g.FillRectangle(brush, fill.Right - capWidth - notchWidth, fill.Y, notchWidth, fill.Height);
        g.Clip = previousClip;
    }

    /// <summary>Draws a clockwise circular-arrow ("refresh") glyph, centered in a square of the given size.</summary>
    private static void DrawRefreshGlyph(Graphics g, int size, Color color)
    {
        var center = new PointF(size / 2f, size / 2f);
        var radius = size * 0.30f;
        var rect = new RectangleF(center.X - radius, center.Y - radius, radius * 2, radius * 2);

        const float startAngle = -50f;
        const float sweepAngle = 280f;

        using var pen = new Pen(color, 3.2f) { StartCap = LineCap.Round, EndCap = LineCap.Round };
        g.DrawArc(pen, rect, startAngle, sweepAngle);

        // Arrowhead at the end of the arc, tangent to the circle in the direction of travel.
        var thetaRad = (startAngle + sweepAngle) * Math.PI / 180.0;
        var cos = (float)Math.Cos(thetaRad);
        var sin = (float)Math.Sin(thetaRad);

        var tip = new PointF(center.X + radius * cos, center.Y + radius * sin);
        var tangent = new PointF(-sin, cos);
        var radial = new PointF(cos, sin);

        const float arrowLength = 7f;
        const float arrowWidth = 6f;

        var back = new PointF(tip.X - arrowLength * tangent.X, tip.Y - arrowLength * tangent.Y);
        var wing1 = new PointF(back.X + arrowWidth / 2f * radial.X, back.Y + arrowWidth / 2f * radial.Y);
        var wing2 = new PointF(back.X - arrowWidth / 2f * radial.X, back.Y - arrowWidth / 2f * radial.Y);

        using var brush = new SolidBrush(color);
        g.FillPolygon(brush, [tip, wing1, wing2]);
    }

    private static Icon ToIcon(Bitmap bitmap)
    {
        var hIcon = bitmap.GetHicon();
        try
        {
            using var icon = Icon.FromHandle(hIcon);
            return (Icon)icon.Clone();
        }
        finally
        {
            NativeMethods.DestroyIcon(hIcon);
        }
    }
}

internal static class NativeMethods
{
    [System.Runtime.InteropServices.DllImport("user32.dll")]
    public static extern bool DestroyIcon(IntPtr handle);
}
