using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;

namespace AIQuota.StreamDock;

/// <summary>
/// Renders an opaque 200x200 PNG sized for a physical Stream Dock key face, in one of the
/// <see cref="DeckKeyStyle"/>s. The combined style is the Android app's Icon widget - the
/// session, the week and the credits as concentric rings, see <see cref="DeckKeyRings"/>. The
/// single-value styles (Session/Week/Credit) are their own layout, reusing the tray icon's
/// colours and "session not started" look; their sizes are the tray icon's constants (drawn
/// at a fixed 32px canvas) multiplied by <see cref="Scale"/> where they share a shape.
/// Always dark, since a deck key isn't affected by the Windows taskbar theme - i.e. always
/// the dark variant of the <see cref="UsagePalette"/> (standard or, in accessibility mode,
/// greyscale - see <see cref="DeckStatusSnapshot.Greyscale"/>). In greyscale, a level above
/// 80% gets a hatched fill (single-value keys) or a notch (rings), and the text in a bar
/// switches colour where it crosses the fill edge so it keeps its contrast on both the fill
/// and the track.
/// </summary>
internal static class DeckKeyRenderer
{
    private const int Size = 200;
    private const float Scale = Size / 32f; // the tray icon is drawn at a fixed 32px

    private static readonly Color Background = Color.FromArgb(255, 28, 28, 30);

    /// <summary>Width of the greyscale palette's track outline - thinner than a scaled copy
    /// of the tray icon's, which would be heavy at key size.</summary>
    private const float TrackOutlineWidth = 3f;

    /// <param name="now">The moment drawn - for the combined key's session pace; the current
    /// time when null.</param>
    public static byte[] Render(DeckStatusSnapshot snapshot, DeckKeyStyle style = DeckKeyStyle.Combined, DateTimeOffset? now = null)
    {
        var palette = UsagePalette.For(snapshot.Greyscale, isLight: false);
        using var bitmap = new Bitmap(Size, Size);
        using (var g = Graphics.FromImage(bitmap))
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.AntiAliasGridFit;
            g.Clear(Background);

            if (snapshot.AccountRemoved)
            {
                DrawAccountRemovedGlyph(g);
            }
            else if (!snapshot.LoggedIn)
            {
                // The combined key shows the widget's "no values" look: empty rings with a "?".
                if (style == DeckKeyStyle.Combined)
                    DeckKeyRings.Draw(g, palette, snapshot, now ?? DateTimeOffset.Now, Size, Background);
                else
                    DrawUnavailableGlyph(g);
            }
            else if (snapshot.IsWarning)
            {
                DrawWarningGlyph(g, palette);
            }
            else
            {
                switch (style)
                {
                    case DeckKeyStyle.Session:
                        DrawSingleValue(g, palette, "Session", snapshot.SessionPercent, snapshot.SessionNotStarted,
                            projectedPercent: snapshot.SessionProjectedPercent);
                        if (snapshot.SessionRemainingFraction is { } remaining)
                            DrawCountdownBlocks(g, palette, remaining, snapshot.SessionNotStarted);
                        break;
                    case DeckKeyStyle.Week:
                        DrawSingleValue(g, palette, "Week", snapshot.WeeklyPercent, paceFraction: snapshot.WeeklyPaceFraction,
                            projectedPercent: snapshot.WeeklyProjectedPercent);
                        break;
                    case DeckKeyStyle.Credit:
                        DrawSingleValue(g, palette, "Credit", snapshot.CreditPercent);
                        break;
                    default:
                        DeckKeyRings.Draw(g, palette, snapshot, now ?? DateTimeOffset.Now, Size, Background);
                        break;
                }

                if (snapshot.IsRefreshing)
                {
                    using var dim = new SolidBrush(Color.FromArgb(150, 20, 20, 20));
                    g.FillRectangle(dim, 0, 0, Size, Size);
                }
            }
        }

        using var stream = new MemoryStream();
        bitmap.Save(stream, ImageFormat.Png);
        return stream.ToArray();
    }

    // Layout of the single-value keys (Session/Week/Credit): a title on top, one tall bar that
    // fills from the bottom with the percentage in its middle, and - Session only - a row of
    // 5 countdown blocks underneath. Week/Credit keep the same bar position so a row of keys
    // lines up.
    private static readonly RectangleF SingleValueBar = new(22, 46, 156, 108);
    private const float SingleValueBarRadius = 16f;
    private const float SingleValueTitleCenterY = 24f;
    private static readonly RectangleF CountdownRow = new(30, 166, 140, 12);
    private const float CountdownGap = 6f;

    /// <summary>Draws a single-value key: <paramref name="title"/> on top and one tall bar
    /// filling from the bottom, with the same colour-for-percent as the other bars and the
    /// percentage centered inside it (or "–" when there's no value, e.g. no usage credits).
    /// With <paramref name="outlineOnly"/> the bar's empty part is drawn as an outline only -
    /// the same "session not started" look as the tray icon's session bar. With <paramref
    /// name="paceFraction"/> the weekly pace marker is drawn across the bar, as a horizontal
    /// line since this bar fills upwards. With <paramref name="projectedPercent"/> above the
    /// value, the forecast is drawn above the fill as on the combined key's rings (see <see
    /// cref="DrawProjection"/>). Track, outline and colours are the combined key's.</summary>
    private static void DrawSingleValue(Graphics g, UsagePalette palette, string title, int? percent, bool outlineOnly = false, double? paceFraction = null, double? projectedPercent = null)
    {
        using (var titleFont = new Font("Segoe UI", 26f, FontStyle.Bold, GraphicsUnit.Pixel))
        using (var titleBrush = new SolidBrush(Color.White))
        using (var titleFormat = new StringFormat(StringFormatFlags.NoWrap) { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center })
            g.DrawString(title, titleFont, titleBrush, new RectangleF(0, 0, Size, SingleValueTitleCenterY * 2), titleFormat);

        var rect = SingleValueBar;
        using var trackPath = RoundedRect(rect, SingleValueBarRadius);
        if (outlineOnly)
        {
            const float outlineWidth = 6f;
            var inset = RectangleF.Inflate(rect, -outlineWidth / 2f, -outlineWidth / 2f);
            using var outlinePath = RoundedRect(inset, SingleValueBarRadius - outlineWidth / 2f);
            using var outlinePen = new Pen(DeckKeyRings.NotStartedColor(palette), outlineWidth);
            g.DrawPath(outlinePen, outlinePath);
        }
        else
        {
            FillTrack(g, palette, rect, SingleValueBarRadius);
        }

        var clamped = percent is { } p ? Math.Clamp(p, 0, 100) : 0;
        using var projectionArea = new Region();
        projectionArea.MakeEmpty();
        var projected = Math.Clamp(projectedPercent ?? 0, 0.0, 100.0);
        if (percent is not null && projected > clamped)
            DrawProjection(g, palette, rect, trackPath, projected, projectionArea);

        var fillHeight = rect.Height * clamped / 100f;
        using var fillArea = new Region(trackPath);
        if (fillHeight > 0)
        {
            // Clipped to the bar's own shape so a low fill still follows its rounded bottom
            // corners instead of being stretched to a minimum height.
            var fillRect = new RectangleF(rect.X, rect.Bottom - fillHeight, rect.Width, fillHeight);
            using var fillPath = RoundedRect(fillRect, Math.Min(SingleValueBarRadius, fillHeight / 2f));
            fillArea.Intersect(fillPath);
            FillLevel(g, palette, fillArea, rect, clamped);
            projectionArea.Exclude(fillArea);
        }
        else
        {
            fillArea.MakeEmpty();
        }

        if (paceFraction is { } pace)
        {
            const float coreWidth = 6f;
            const float outlineWidth = 3f;
            var y = rect.Bottom - rect.Height * (float)Math.Clamp(pace, 0.0, 1.0);
            y = Math.Clamp(y, rect.Y + coreWidth / 2f, rect.Bottom - coreWidth / 2f);
            DrawPaceTick(g, palette, trackPath, new RectangleF(rect.X, y - coreWidth / 2f, rect.Width, coreWidth), outlineWidth, rect.Width * 0.14f);
        }

        var text = percent is null ? "–" : $"{clamped}%";
        using var font = new Font("Segoe UI", 44f, FontStyle.Bold, GraphicsUnit.Pixel);
        using var format = new StringFormat(StringFormatFlags.NoWrap) { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center };
        DrawSplitText(g, palette, text, font, rect, format, fillArea, clamped, projectionArea);
    }

    /// <summary>The forecast on a single-value bar, as on the combined key's rings and the
    /// Android app's bars: diagonal stripes in the projected value's level colour, rising to the
    /// right, from the bar's bottom up to <paramref name="projected"/> percent - the fill drawn
    /// next covers the part up to the value, so they show from the value to the projected value,
    /// over the empty track. Anchored to the bar, so they don't shift as the value changes.
    /// <paramref name="area"/> is set to the striped part, for the text's halo.</summary>
    private static void DrawProjection(Graphics g, UsagePalette palette, RectangleF bar, GraphicsPath trackPath, double projected, Region area)
    {
        var height = bar.Height * (float)projected / 100f;
        area.MakeInfinite();
        area.Intersect(trackPath);
        area.Intersect(new RectangleF(bar.X, bar.Bottom - height, bar.Width, height));

        // The rings' stripe width and period, measured across the stripes.
        var stripe = DeckKeyRings.Dp(Size, DeckKeyRings.StripeDp);
        var spacing = DeckKeyRings.Dp(Size, DeckKeyRings.StripePeriodDp) * MathF.Sqrt(2f);
        var previousClip = g.Clip;
        g.SetClip(area, CombineMode.Intersect);
        using var pen = new Pen(palette.ForPercent((int)Math.Round(projected)), stripe);
        for (var x = bar.X - bar.Height; x < bar.Right + spacing; x += spacing)
            g.DrawLine(pen, x, bar.Bottom, x + bar.Height, bar.Y);
        g.Clip = previousClip;
    }

    /// <summary>The empty part of a bar: the track colour, plus - in the greyscale palette -
    /// an outline that keeps the bar's extent visible against the key background.</summary>
    private static void FillTrack(Graphics g, UsagePalette palette, RectangleF rect, float radius)
    {
        using (var trackPath = RoundedRect(rect, radius))
        using (var trackBrush = new SolidBrush(DeckKeyRings.TrackColor(palette)))
            g.FillPath(trackBrush, trackPath);

        if (palette.TrackOutline is { } outlineColor)
        {
            var inset = RectangleF.Inflate(rect, -TrackOutlineWidth / 2f, -TrackOutlineWidth / 2f);
            using var outlinePath = RoundedRect(inset, radius - TrackOutlineWidth / 2f);
            using var outlinePen = new Pen(outlineColor, TrackOutlineWidth);
            g.DrawPath(outlinePen, outlinePath);
        }
    }

    /// <summary>Fills <paramref name="area"/> (the filled part of a bar spanning <paramref
    /// name="bar"/>) in the colour for <paramref name="percent"/>. In the greyscale palette a
    /// level above 80% is hatched with diagonal stripes, so it's told apart from the 50-80%
    /// level by its pattern, not just by brightness.</summary>
    private static void FillLevel(Graphics g, UsagePalette palette, Region area, RectangleF bar, int percent)
    {
        using (var fillBrush = new SolidBrush(palette.ForPercent(percent)))
            g.FillRegion(fillBrush, area);

        if (!palette.MarksHighLevel || !UsagePalette.IsHigh(percent))
            return;

        const float stripeWidth = 7f;
        const float stripeSpacing = 20f;
        var previousClip = g.Clip;
        g.SetClip(area, CombineMode.Intersect);
        using var stripePen = new Pen(palette.HighHatch, stripeWidth);
        for (var x = bar.X - bar.Height; x < bar.Right + stripeSpacing; x += stripeSpacing)
            g.DrawLine(stripePen, x, bar.Bottom, x + bar.Height, bar.Y);
        g.Clip = previousClip;
    }

    /// <summary>Draws a bar's text in <see cref="UsagePalette.TextOnTrack"/>, and the part of
    /// it over <paramref name="fillArea"/> in <see cref="UsagePalette.TextOnFill"/> - so in
    /// the greyscale palette, where the fill is light, each part keeps its contrast. Over a
    /// hatched fill (<paramref name="percent"/> above 80%) the text also gets a halo in the
    /// fill's base colour, and over the forecast's stripes (<paramref name="projectionArea"/>)
    /// one in the track colour, so no stripes run through the letters.</summary>
    private static void DrawSplitText(Graphics g, UsagePalette palette, string text, Font font, RectangleF rect, StringFormat format, Region fillArea, int percent, Region projectionArea)
    {
        // Drawn as one path, so the two colours and the halos line up exactly at the fill edge.
        using var textPath = new GraphicsPath();
        textPath.AddString(text, font.FontFamily, (int)font.Style, font.Size, rect, format);

        var previousClip = g.Clip;
        g.SetClip(projectionArea, CombineMode.Intersect);
        using (var projectionHalo = new Pen(DeckKeyRings.TrackColor(palette), 6f) { LineJoin = LineJoin.Round })
            g.DrawPath(projectionHalo, textPath);
        g.Clip = previousClip;

        using (var trackBrush = new SolidBrush(palette.TextOnTrack))
            g.FillPath(trackBrush, textPath);

        g.SetClip(fillArea, CombineMode.Intersect);
        if (palette.MarksHighLevel && UsagePalette.IsHigh(percent))
        {
            using var halo = new Pen(palette.High, 6f) { LineJoin = LineJoin.Round };
            g.DrawPath(halo, textPath);
        }
        using (var fillBrush = new SolidBrush(palette.TextOnFill))
            g.FillPath(fillBrush, textPath);
        g.Clip = previousClip;
    }

    /// <summary>The session countdown as 5 blocks in a row under the Session key's bar, one
    /// per hour of the 5-hour session - the same rules as the countdown ring (see <see
    /// cref="TrayIconFactory"/>): a solid block per full hour left, the block of the hour
    /// currently ticking away shrinks from the right, elapsed hours aren't drawn at all, and
    /// before a session starts all 5 are drawn in the dimmed track colour.</summary>
    private static void DrawCountdownBlocks(Graphics g, UsagePalette palette, double remainingFraction, bool notStarted)
    {
        const int blockCount = 5;
        const float radius = 3f;
        var blockWidth = (CountdownRow.Width - CountdownGap * (blockCount - 1)) / blockCount;
        var hoursLeft = Math.Clamp(remainingFraction, 0.0, 1.0) * blockCount;

        using var brush = new SolidBrush(notStarted ? DeckKeyRings.NotStartedColor(palette) : palette.Ring);
        for (var i = 0; i < blockCount; i++)
        {
            var filled = (float)Math.Clamp(hoursLeft - i, 0.0, 1.0);
            if (filled <= 0f)
                continue;

            var x = CountdownRow.X + i * (blockWidth + CountdownGap);
            var block = new RectangleF(x, CountdownRow.Y, blockWidth * filled, CountdownRow.Height);
            using var path = RoundedRect(block, Math.Min(radius, block.Width / 2f));
            g.FillPath(brush, path);
        }
    }

    /// <summary>Mirrors <see cref="TrayIconFactory"/>'s pace marker (dark palette): a
    /// white tick with a dark outline of <paramref name="outlineWidth"/>, clipped to the bar's
    /// rounded shape (<paramref name="barPath"/>). Unlike the tray icon, which has no text in
    /// its bars, the tick isn't drawn across the whole bar - which would run straight through
    /// the white percentage text - but only as two notches of <paramref name="notchLength"/>
    /// at either end of <paramref name="core"/> (the full tick, spanning the bar), leaving the
    /// text in the middle clear. Works for both the horizontal bars (vertical tick, notches at
    /// top and bottom) and the Week key's upward-filling bar (horizontal tick, notches at the
    /// left and right edges).</summary>
    private static void DrawPaceTick(Graphics g, UsagePalette palette, GraphicsPath barPath, RectangleF core, float outlineWidth, float notchLength)
    {
        var vertical = core.Width < core.Height;
        RectangleF[] notches = vertical
            ? [new(core.X, core.Y, core.Width, notchLength), new(core.X, core.Bottom - notchLength, core.Width, notchLength)]
            : [new(core.X, core.Y, notchLength, core.Height), new(core.Right - notchLength, core.Y, notchLength, core.Height)];

        var previousClip = g.Clip;
        g.SetClip(barPath, CombineMode.Intersect);
        using var outlineBrush = new SolidBrush(palette.PaceOutline);
        using var coreBrush = new SolidBrush(palette.PaceCore);
        foreach (var notch in notches)
        {
            // Outlined on all sides; the outer end is cut off again by the bar's clip.
            g.FillRectangle(outlineBrush, RectangleF.Inflate(notch, outlineWidth, outlineWidth));
            g.FillRectangle(coreBrush, notch);
        }
        g.Clip = previousClip;
    }

    /// <summary>Mirrors <see cref="TrayIconFactory.CreateUnavailableIcon"/>'s "dark
    /// taskbar" branch: a grey ring with a "?" centered in it.</summary>
    private static void DrawUnavailableGlyph(Graphics g)
    {
        var greyColor = Color.FromArgb(180, 200, 200, 200);
        using var pen = new Pen(greyColor, 4f * Scale);
        var rect = new RectangleF(3 * Scale, 3 * Scale, Size - 6 * Scale, Size - 6 * Scale);
        g.DrawEllipse(pen, rect);

        var textColor = Color.FromArgb(220, 200, 200, 200);
        using var font = new Font("Segoe UI", 16f * Scale, FontStyle.Bold, GraphicsUnit.Pixel);
        using var textBrush = new SolidBrush(textColor);
        var textSize = g.MeasureString("?", font);
        g.DrawString("?", font, textBrush, (Size - textSize.Width) / 2f, (Size - textSize.Height) / 2f);
    }

    /// <summary>A key set to an account that isn't saved any more (#25): a grey person
    /// struck through - so the key doesn't silently show another account. Same grey as the
    /// "?" of <see cref="DrawUnavailableGlyph"/>.</summary>
    private static void DrawAccountRemovedGlyph(Graphics g)
    {
        var grey = Color.FromArgb(220, 200, 200, 200);
        using var brush = new SolidBrush(grey);
        // Head and shoulders, centred on the key.
        g.FillEllipse(brush, 72, 34, 56, 56);
        using (var shoulders = new GraphicsPath())
        {
            shoulders.AddArc(42, 100, 116, 116, 180, 180);
            shoulders.CloseFigure();
            var previousClip = g.Clip;
            g.SetClip(new RectangleF(0, 0, Size, 166));
            g.FillPath(brush, shoulders);
            g.Clip = previousClip;
        }

        // The strike: a gap in the key's background, then the line itself.
        using (var gap = new Pen(Background, 26f) { StartCap = LineCap.Round, EndCap = LineCap.Round })
            g.DrawLine(gap, 40, 40, 160, 160);
        using var strike = new Pen(grey, 12f) { StartCap = LineCap.Round, EndCap = LineCap.Round };
        g.DrawLine(strike, 40, 40, 160, 160);
    }

    /// <summary>Mirrors <see cref="TrayIconFactory.CreateWarningIcon"/>: a warning triangle
    /// with a "!" centered in it - orange, or in the greyscale palette black with a white
    /// outline and a white "!".</summary>
    private static void DrawWarningGlyph(Graphics g, UsagePalette palette)
    {
        using var trianglePath = new GraphicsPath();
        trianglePath.AddPolygon([
            new PointF(Size / 2f, 3f * Scale),
            new PointF(Size - 3f * Scale, Size - 4f * Scale),
            new PointF(3f * Scale, Size - 4f * Scale),
        ]);
        trianglePath.CloseFigure();

        using (var brush = new SolidBrush(palette.WarningFill))
            g.FillPath(brush, trianglePath);
        if (palette.WarningOutline is { } outline)
        {
            using var outlinePen = new Pen(outline, 2f * Scale) { LineJoin = LineJoin.Round };
            g.DrawPath(outlinePen, trianglePath);
        }

        using var textBrush = new SolidBrush(palette.WarningGlyph);
        using var font = new Font("Segoe UI", 15f * Scale, FontStyle.Bold, GraphicsUnit.Pixel);
        var textSize = g.MeasureString("!", font);
        g.DrawString("!", font, textBrush,
            (Size - textSize.Width) / 2f,
            (Size - textSize.Height) / 2f + 2f * Scale);
    }

    private static GraphicsPath RoundedRect(RectangleF rect, float radius)
    {
        var d = radius * 2f;
        var path = new GraphicsPath();
        path.AddArc(rect.X, rect.Y, d, d, 180, 90);
        path.AddArc(rect.Right - d, rect.Y, d, d, 270, 90);
        path.AddArc(rect.Right - d, rect.Bottom - d, d, d, 0, 90);
        path.AddArc(rect.X, rect.Bottom - d, d, d, 90, 90);
        path.CloseFigure();
        return path;
    }

}
