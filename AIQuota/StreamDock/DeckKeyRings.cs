using System.Drawing;
using System.Drawing.Drawing2D;

namespace AIQuota.StreamDock;

/// <summary>
/// The combined Stream Dock key: the Android app's Icon widget (android/design/REDESIGN.md 6,
/// <c>render/UsageRingPainter.kt</c>) on the key face. Concentric rings on the widget's 64-unit
/// canvas, scaled to the key: outside the session (r 28, stroke 6, 5 segments), then the week
/// (r 19, stroke 5, 7 segments) in a lighter shade of the level colours - and, unlike the
/// widget, in place of its countdown in the centre a third ring for the usage credits (r 11,
/// stroke 4, 4 segments as on the flyout's credit bar), only when the plan reports credits;
/// otherwise the centre stays empty. Each ring runs clockwise from 12 o'clock: the track, the
/// forecast's projection as stripes radiating from the centre (from the value to the projected
/// value, in the projected value's colour), the value arc with round caps, the segment gaps and
/// the pace tick (credits have neither forecast nor pace). The account name the widget prints
/// underneath is left out, a key has its own title. Without values (logged out): empty
/// segmented session and week rings with a grey "?".
/// Every size below is the Android drawing's own, in its units: ring geometry in icon units
/// (<see cref="Unit"/>), stripes, gaps and ticks in its dp at the icon's 0.8 scale (<see
/// cref="Dp"/>). Colours are the deck keys' (the dark <see cref="UsagePalette"/>, standard or
/// greyscale), with the flyout's neutral track as the widget uses the app's card track.
/// </summary>
internal static class DeckKeyRings
{
    private const float StartAngle = -90f; // 12 o'clock in GDI+'s angles (0 = 3 o'clock, clockwise)

    private const float SegmentGapDp = 2.5f;
    private const float SegmentGapOverhangDp = 1f;
    private const float PaceTickDp = 2.5f;
    private const float PaceOverhangDp = 1f; // half the app's, as on the widget
    private const float NotchDp = 2f;
    private const float NotchInsetDp = 4f;
    internal const float StripeDp = 2f;
    internal const float StripePeriodDp = 5f;

    /// <summary>How much the week ring's level colours are faded towards the track. The
    /// credit ring inside it is in full colour again, so neighbouring rings stay apart.</summary>
    private const float InnerDim = 0.35f;

    /// <summary>The credit ring's segments - the same as the flyout's credit bar.</summary>
    private const int CreditSections = 4;

    private static float Unit(float size) => size / 64f;
    internal static float Dp(float size, float dp) => dp * Unit(size) * 0.8f;

    /// <summary>The empty part of a ring or bar on a deck key: the greyscale palette brings its
    /// own track (with an outline for contrast), the standard one uses the flyout's neutral
    /// grey - as on the Android widget, which uses the app's card track.</summary>
    internal static Color TrackColor(UsagePalette palette) =>
        palette.TrackOutline is null ? FlyoutPalette.For(light: false).Track : palette.Track;

    /// <summary>The outline of a session that hasn't started: the track's grey, or the
    /// greyscale palette's own colour for it.</summary>
    internal static Color NotStartedColor(UsagePalette palette) =>
        palette.TrackOutline is null ? FlyoutPalette.For(light: false).Track : palette.NotStarted;

    /// <summary>The rings' colours that aren't level colours.</summary>
    private readonly record struct RingColors(Color Track, Color NotStarted, Color Pace, Color Background, float Dim = 0f);

    /// <summary>Draws the key on a <paramref name="size"/>-pixel square filled with <paramref
    /// name="background"/>. <paramref name="snapshot"/> not logged in: empty rings with "?".
    /// <paramref name="now"/>: the moment drawn, for the session's pace tick.</summary>
    public static void Draw(Graphics g, UsagePalette palette, DeckStatusSnapshot snapshot, DateTimeOffset now, float size, Color background)
    {
        var flyout = FlyoutPalette.For(light: false);
        var colors = new RingColors(TrackColor(palette), NotStartedColor(palette), palette.PaceCore, background);

        var c = size / 2f;
        var u = Unit(size);
        var values = snapshot.LoggedIn;
        var sessionStarted = !snapshot.SessionNotStarted && snapshot.SessionResetsAt is not null;

        double? sessionPace = values && snapshot.ShowSessionPace && sessionStarted
            ? UsageWindows.SessionPaceFraction(snapshot.SessionResetsAt!.Value, now)
            : null;

        DrawRing(g, palette, colors, size, c, 28 * u, 6 * u, UsageWindows.SessionHours,
            values ? new Ring(snapshot.SessionPercent, snapshot.SessionProjectedPercent, sessionPace, snapshot.SessionNotStarted) : null);
        DrawRing(g, palette, colors with { Dim = InnerDim }, size, c, 19 * u, 5 * u, UsageWindows.WeekDays,
            values ? new Ring(snapshot.WeeklyPercent, snapshot.WeeklyProjectedPercent, snapshot.WeeklyPaceFraction, OutlineOnly: false) : null);

        if (!values)
            DrawCentered(g, "?", 16 * u, flyout.Secondary, c);
        else if (snapshot.CreditPercent is { } credit)
            DrawRing(g, palette, colors, size, c, 11 * u, 4 * u, CreditSections, new Ring(credit, Projected: null, Pace: null, OutlineOnly: false));
    }

    /// <summary>One ring's values: <paramref name="Percent"/> used, the forecast's <paramref
    /// name="Projected"/> percentage and the <paramref name="Pace"/> fraction (null: none), and
    /// <paramref name="OutlineOnly"/> for a session that hasn't started.</summary>
    private sealed record Ring(int Percent, double? Projected, double? Pace, bool OutlineOnly);

    /// <summary>A ring of <paramref name="radius"/> (the stroke's centre line) and <paramref
    /// name="stroke"/> width around (<paramref name="c"/>, <paramref name="c"/>), divided into
    /// <paramref name="sections"/>; <paramref name="ring"/> null: only the track and its gaps.</summary>
    private static void DrawRing(Graphics g, UsagePalette palette, RingColors colors, float size, float c, float radius, float stroke, int sections, Ring? ring)
    {
        float dp(float value) => Dp(size, value);
        var oval = new RectangleF(c - radius, c - radius, 2 * radius, 2 * radius);
        var circumference = (float)(2 * Math.PI * radius);
        float degrees(float length) => length / circumference * 360f;
        var outlineOnly = ring?.OutlineOnly == true;

        // Track: a ring, or only its edges while no session has started.
        if (outlineOnly)
        {
            using var pen = new Pen(colors.NotStarted, dp(1.5f));
            DrawCircle(g, pen, c, radius + stroke / 2 - dp(0.75f));
            DrawCircle(g, pen, c, radius - stroke / 2 + dp(0.75f));
        }
        else
        {
            using (var pen = new Pen(colors.Track, stroke))
                DrawCircle(g, pen, c, radius);
            if (palette.TrackOutline is { } outline)
            {
                using var pen = new Pen(outline, dp(1f));
                DrawCircle(g, pen, c, radius + stroke / 2 - dp(0.5f));
                DrawCircle(g, pen, c, radius - stroke / 2 + dp(0.5f));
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
                using var sector = Sector(c, radius, stroke, StartAngle + valueSweep, projectedSweep - valueSweep);
                var previousClip = g.Clip;
                g.SetClip(sector, CombineMode.Intersect);
                // A short arc with butt ends is a wedge whose sides point at the centre.
                using var pen = new Pen(Dimmed(palette.ForPercent((int)Math.Round(projected)), colors), stroke + 2 * dp(1f));
                var period = degrees(dp(StripePeriodDp));
                var stripe = degrees(dp(StripeDp));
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
                    var end = valueSweep + degrees(stroke / 2) - degrees(dp(NotchInsetDp) + dp(NotchDp) / 2);
                    RadialTick(g, c, radius, stroke, StartAngle + end, dp(NotchDp), palette.HighNotch);
                }
            }
        }

        // Segments: gaps centred on the boundaries, over everything - in the background, or
        // across an outline-only track in its colour.
        if (sections >= 2)
        {
            using var pen = new Pen(outlineOnly ? colors.NotStarted : colors.Background, stroke + 2 * dp(SegmentGapOverhangDp));
            var gapSweep = degrees(dp(SegmentGapDp));
            for (var i = 0; i < sections; i++)
                g.DrawArc(pen, oval, StartAngle + 360f * i / sections - gapSweep / 2, gapSweep);
        }

        // Pace tick: where even usage over the window would be by now - in full colour.
        if (ring?.Pace is { } pace)
        {
            var angle = StartAngle + 360f * (float)Math.Clamp(pace, 0.0, 1.0);
            RadialTick(g, c, radius, stroke + 2 * dp(PaceOverhangDp), angle, dp(PaceTickDp), colors.Pace);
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

    private static void DrawCircle(Graphics g, Pen pen, float c, float radius) =>
        g.DrawEllipse(pen, c - radius, c - radius, 2 * radius, 2 * radius);

    /// <summary>The ring's part from <paramref name="startAngle"/> over <paramref name="sweep"/>
    /// degrees, with straight ends.</summary>
    private static GraphicsPath Sector(float c, float radius, float stroke, float startAngle, float sweep)
    {
        var outer = radius + stroke / 2;
        var inner = radius - stroke / 2;
        var path = new GraphicsPath();
        path.AddArc(c - outer, c - outer, 2 * outer, 2 * outer, startAngle, sweep);
        path.AddArc(c - inner, c - inner, 2 * inner, 2 * inner, startAngle + sweep, -sweep);
        path.CloseFigure();
        return path;
    }

    /// <summary>A radial tick <paramref name="width"/> wide across a ring <paramref
    /// name="length"/> thick, at <paramref name="angle"/>.</summary>
    private static void RadialTick(Graphics g, float c, float radius, float length, float angle, float width, Color color)
    {
        var rad = angle * Math.PI / 180;
        var dx = (float)Math.Cos(rad);
        var dy = (float)Math.Sin(rad);
        var from = radius - length / 2;
        var to = radius + length / 2;
        using var pen = new Pen(color, width);
        g.DrawLine(pen, c + dx * from, c + dy * from, c + dx * to, c + dy * to);
    }

    /// <summary><paramref name="text"/> at <paramref name="emSize"/> pixels, centred on the
    /// key by its drawn outline - so it sits optically in the middle of the rings, regardless
    /// of the font's ascent and descent.</summary>
    private static void DrawCentered(Graphics g, string text, float emSize, Color color, float c)
    {
        using var family = new FontFamily("Segoe UI");
        using var format = new StringFormat(StringFormat.GenericTypographic) { FormatFlags = StringFormatFlags.NoWrap };
        using var path = new GraphicsPath();
        path.AddString(text, family, (int)FontStyle.Bold, emSize, PointF.Empty, format);
        var bounds = path.GetBounds();
        using var matrix = new Matrix();
        matrix.Translate(c - bounds.X - bounds.Width / 2f, c - bounds.Y - bounds.Height / 2f);
        path.Transform(matrix);
        using var brush = new SolidBrush(color);
        g.FillPath(brush, path);
    }
}
