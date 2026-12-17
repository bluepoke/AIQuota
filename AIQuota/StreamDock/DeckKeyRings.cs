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
    private const float PaceOverhangDp = 1f; // half the app's, as on the widget
    internal const float StripeDp = UsageRingRenderer.StripeDp;
    internal const float StripePeriodDp = UsageRingRenderer.StripePeriodDp;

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

    /// <summary>Draws the key on a <paramref name="size"/>-pixel square filled with <paramref
    /// name="background"/>. <paramref name="snapshot"/> not logged in: empty rings with "?".
    /// <paramref name="now"/>: the moment drawn, for the session's pace tick.</summary>
    public static void Draw(Graphics g, UsagePalette palette, DeckStatusSnapshot snapshot, DateTimeOffset now, float size, Color background)
    {
        var flyout = FlyoutPalette.For(light: false);
        var colors = new UsageRingRenderer.RingColors(TrackColor(palette), NotStartedColor(palette), palette.PaceCore, background);

        var c = size / 2f;
        var u = Unit(size);
        var values = snapshot.LoggedIn;
        var sessionStarted = !snapshot.SessionNotStarted && snapshot.SessionResetsAt is not null;

        double? sessionPace = values && snapshot.ShowSessionPace && sessionStarted
            ? UsageWindows.SessionPaceFraction(snapshot.SessionResetsAt!.Value, now)
            : null;

        DrawRing(g, palette, colors, size, c, 28 * u, 6 * u, UsageWindows.SessionHours,
            values ? new UsageRingRenderer.Ring(snapshot.SessionPercent, snapshot.SessionProjectedPercent, sessionPace, snapshot.SessionNotStarted) : null);
        DrawRing(g, palette, colors with { Dim = InnerDim }, size, c, 19 * u, 5 * u, UsageWindows.WeekDays,
            values ? new UsageRingRenderer.Ring(snapshot.WeeklyPercent, snapshot.WeeklyProjectedPercent, snapshot.WeeklyPaceFraction, OutlineOnly: false) : null);

        if (!values)
            DrawCentered(g, "?", 16 * u, flyout.Secondary, c);
        else if (snapshot.CreditPercent is { } credit)
            DrawRing(g, palette, colors, size, c, 11 * u, 4 * u, CreditSections, new UsageRingRenderer.Ring(credit, Projected: null, Pace: null, OutlineOnly: false));
    }

    /// <summary>A ring of <paramref name="radius"/> and <paramref name="stroke"/> width around the
    /// key's centre (see <see cref="UsageRingRenderer.Draw"/>), in the widget's dp at the key's size.</summary>
    private static void DrawRing(Graphics g, UsagePalette palette, UsageRingRenderer.RingColors colors, float size, float c, float radius, float stroke, int sections, UsageRingRenderer.Ring? ring) =>
        UsageRingRenderer.Draw(g, palette, colors, c, c, radius, stroke, sections, ring, Dp(size, 1f), PaceOverhangDp);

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
