using System.Drawing;
using System.Drawing.Drawing2D;

namespace AIQuota;

/// <summary>
/// One usage ring, as the Android app draws it (<c>render/UsageRingPainter.kt</c>): clockwise
/// from 12 o'clock the track, the forecast's projection as stripes radiating from the centre
/// (from the value to the projected value, in the projected value's colour), the value arc with
/// round caps (and the greyscale palette's notch above 80%), the segment gaps and the pace tick.
/// Shared by the combined Stream Dock key (<see cref="StreamDock.DeckKeyRings"/>) and the
/// full-screen overview (#26). Sizes the Android drawing gives in dp are multiplied by
/// <c>dp</c>, the pixels per dp of the caller.
/// </summary>
internal static class UsageRingRenderer
{
    private const float StartAngle = -90f; // 12 o'clock in GDI+'s angles (0 = 3 o'clock, clockwise)

    private const float SegmentGapDp = 2.5f;
    private const float SegmentGapOverhangDp = 1f;
    private const float PaceTickDp = 2.5f;
    private const float NotchDp = 2f;
    private const float NotchInsetDp = 4f;
    public const float StripeDp = 2f;
    public const float StripePeriodDp = 5f;

    /// <summary>The ring's colours that aren't level colours. <paramref name="Background"/>:
    /// what the ring sits on, the colour of the segment gaps. <paramref name="Dim"/>: how much
    /// the level colours are faded towards <paramref name="Track"/> (0: not at all).</summary>
    public readonly record struct RingColors(Color Track, Color NotStarted, Color Pace, Color Background, float Dim = 0f);

    /// <summary>One ring's values: <paramref name="Percent"/> used, the forecast's <paramref
    /// name="Projected"/> percentage and the <paramref name="Pace"/> fraction (null: none), and
    /// <paramref name="OutlineOnly"/> for a session that hasn't started.</summary>
    public sealed record Ring(int Percent, double? Projected, double? Pace, bool OutlineOnly);

    /// <summary>A ring of <paramref name="radius"/> (the stroke's centre line) and <paramref
    /// name="stroke"/> width around (<paramref name="cx"/>, <paramref name="cy"/>), divided into
    /// <paramref name="sections"/>; <paramref name="ring"/> null: only the track and its gaps.
    /// <paramref name="paceOverhangDp"/>: how far the pace tick sticks out on each side.</summary>
    public static void Draw(Graphics g, UsagePalette palette, RingColors colors, float cx, float cy, float radius, float stroke,
        int sections, Ring? ring, float dp, float paceOverhangDp)
    {
        var oval = new RectangleF(cx - radius, cy - radius, 2 * radius, 2 * radius);
        var circumference = (float)(2 * Math.PI * radius);
        float degrees(float length) => length / circumference * 360f;
        var outlineOnly = ring?.OutlineOnly == true;

        // Track: a ring, or only its edges while no session has started.
        if (outlineOnly)
        {
            using var pen = new Pen(colors.NotStarted, 1.5f * dp);
            DrawCircle(g, pen, cx, cy, radius + stroke / 2 - 0.75f * dp);
            DrawCircle(g, pen, cx, cy, radius - stroke / 2 + 0.75f * dp);
        }
        else
        {
            using (var pen = new Pen(colors.Track, stroke))
                DrawCircle(g, pen, cx, cy, radius);
            if (palette.TrackOutline is { } outline)
            {
                using var pen = new Pen(outline, dp);
                DrawCircle(g, pen, cx, cy, radius + stroke / 2 - 0.5f * dp);
                DrawCircle(g, pen, cx, cy, radius - stroke / 2 + 0.5f * dp);
            }
        }

        if (ring is not null)
        {
            var clamped = Math.Clamp(ring.Percent, 0, 100);
            var valueSweep = 360f * clamped / 100f;

            // Projection: stripes radiating from the centre, from the value to the projected
            // value. Measured along the ring's centre line and anchored at 12 o'clock, so they
            // don't shift as the value changes.
            var projected = Math.Clamp(ring.Projected ?? 0, 0.0, 100.0);
            if (projected > clamped)
            {
                var projectedSweep = 360f * (float)projected / 100f;
                using var sector = Sector(cx, cy, radius, stroke, StartAngle + valueSweep, projectedSweep - valueSweep);
                var previousClip = g.Clip;
                g.SetClip(sector, CombineMode.Intersect);
                // A short arc with butt ends is a wedge whose sides point at the centre.
                using var pen = new Pen(Dimmed(palette.ForPercent((int)Math.Round(projected)), colors), stroke + 2 * dp);
                var period = degrees(StripePeriodDp * dp);
                var stripe = degrees(StripeDp * dp);
                for (var angle = MathF.Floor((valueSweep - stripe) / period) * period; angle < projectedSweep; angle += period)
                    g.DrawArc(pen, oval, StartAngle + angle, stripe);
                g.Clip = previousClip;
            }

            // Value
            if (clamped > 0)
            {
                var cap = clamped >= 100 ? LineCap.Flat : LineCap.Round;
                using (var pen = new Pen(Dimmed(palette.ForPercent(clamped), colors), stroke) { StartCap = cap, EndCap = cap })
                    g.DrawArc(pen, oval, StartAngle, valueSweep);
                if (palette.MarksHighLevel && UsagePalette.IsHigh(clamped))
                {
                    // As on the bars: a notch just before the value's (rounded) end.
                    var end = valueSweep + degrees(stroke / 2) - degrees(NotchInsetDp * dp + NotchDp * dp / 2);
                    RadialTick(g, cx, cy, radius, stroke, StartAngle + end, NotchDp * dp, palette.HighNotch);
                }
            }
        }

        // Segments: gaps centred on the boundaries, over everything - in the background, or
        // across an outline-only track in its colour.
        if (sections >= 2)
        {
            using var pen = new Pen(outlineOnly ? colors.NotStarted : colors.Background, stroke + 2 * SegmentGapOverhangDp * dp);
            var gapSweep = degrees(SegmentGapDp * dp);
            for (var i = 0; i < sections; i++)
                g.DrawArc(pen, oval, StartAngle + 360f * i / sections - gapSweep / 2, gapSweep);
        }

        // Pace tick: where even usage over the window would be by now - in full colour.
        if (ring?.Pace is { } pace)
        {
            var angle = StartAngle + 360f * (float)Math.Clamp(pace, 0.0, 1.0);
            RadialTick(g, cx, cy, radius, stroke + 2 * paceOverhangDp * dp, angle, PaceTickDp * dp, colors.Pace);
        }
    }

    private static Color Dimmed(Color color, RingColors colors)
    {
        if (colors.Dim <= 0f)
            return color;
        int Blend(int from, int to) => (int)Math.Round(from + (to - from) * colors.Dim);
        var to = colors.Track;
        return Color.FromArgb(Blend(color.A, to.A), Blend(color.R, to.R), Blend(color.G, to.G), Blend(color.B, to.B));
    }

    private static void DrawCircle(Graphics g, Pen pen, float cx, float cy, float radius) =>
        g.DrawEllipse(pen, cx - radius, cy - radius, 2 * radius, 2 * radius);

    /// <summary>The ring's part from <paramref name="startAngle"/> over <paramref name="sweep"/>
    /// degrees, with straight ends.</summary>
    private static GraphicsPath Sector(float cx, float cy, float radius, float stroke, float startAngle, float sweep)
    {
        var outer = radius + stroke / 2;
        var inner = radius - stroke / 2;
        var path = new GraphicsPath();
        path.AddArc(cx - outer, cy - outer, 2 * outer, 2 * outer, startAngle, sweep);
        path.AddArc(cx - inner, cy - inner, 2 * inner, 2 * inner, startAngle + sweep, -sweep);
        path.CloseFigure();
        return path;
    }

    /// <summary>A radial tick <paramref name="width"/> wide across a ring <paramref
    /// name="length"/> thick, at <paramref name="angle"/>.</summary>
    private static void RadialTick(Graphics g, float cx, float cy, float radius, float length, float angle, float width, Color color)
    {
        var rad = angle * Math.PI / 180;
        var dx = (float)Math.Cos(rad);
        var dy = (float)Math.Sin(rad);
        var from = radius - length / 2;
        var to = radius + length / 2;
        using var pen = new Pen(color, width);
        g.DrawLine(pen, cx + dx * from, cy + dy * from, cx + dx * to, cy + dy * to);
    }
}
