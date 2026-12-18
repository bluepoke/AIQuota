using System.Drawing;
using System.Drawing.Drawing2D;

namespace AIQuota;

/// <summary>What's drawn instead of usage, on the tray icon and - scaled up - on a Stream Dock
/// key: "?" and the warning triangle. (The combined key has its own "?", in empty rings.)</summary>
internal static class StatusGlyphs
{
    /// <summary>The square canvas the glyphs are laid out on, in pixels at scale 1.</summary>
    public const int CanvasSize = 32;

    /// <summary>"?" in a ring: not logged in, or nothing fetched yet.</summary>
    public static void DrawUnavailable(Graphics g, UsagePalette palette, float scale = 1f)
    {
        var size = CanvasSize * scale;
        using var pen = new Pen(palette.UnavailableRing, 4f * scale);
        g.DrawEllipse(pen, new RectangleF(3f * scale, 3f * scale, size - 6f * scale, size - 6f * scale));

        DrawCentered(g, "?", 16f * scale, palette.UnavailableGlyph, size, offsetY: 0f);
    }

    /// <summary>A triangle with "!", after a failed fetch. Orange, or in the greyscale palette
    /// black with a white outline and a white "!".</summary>
    public static void DrawWarning(Graphics g, UsagePalette palette, float scale = 1f)
    {
        var size = CanvasSize * scale;
        using var trianglePath = new GraphicsPath();
        trianglePath.AddPolygon([
            new PointF(size / 2f, 3f * scale),
            new PointF(size - 3f * scale, size - 4f * scale),
            new PointF(3f * scale, size - 4f * scale),
        ]);
        trianglePath.CloseFigure();

        using (var brush = new SolidBrush(palette.WarningFill))
            g.FillPath(brush, trianglePath);
        if (palette.WarningOutline is { } outline)
        {
            using var outlinePen = new Pen(outline, 2f * scale) { LineJoin = LineJoin.Round };
            g.DrawPath(outlinePen, trianglePath);
        }

        // A little lower than the middle, where the triangle is wide enough.
        DrawCentered(g, "!", 15f * scale, palette.WarningGlyph, size, offsetY: 2f * scale);
    }

    private static void DrawCentered(Graphics g, string text, float fontSize, Color color, float size, float offsetY)
    {
        using var font = new Font("Segoe UI", fontSize, FontStyle.Bold, GraphicsUnit.Pixel);
        using var brush = new SolidBrush(color);
        var textSize = g.MeasureString(text, font);
        g.DrawString(text, font, brush, (size - textSize.Width) / 2f, (size - textSize.Height) / 2f + offsetY);
    }
}
