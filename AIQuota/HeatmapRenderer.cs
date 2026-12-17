using System.Drawing;
using AIQuota.History;
using AIQuota.Localization;

namespace AIQuota;

/// <summary>
/// Draws the yearly heatmap (#17) - summary line, month and weekday labels, one square per day
/// of the last 53 weeks, legend and the highlighted day's values - into a rectangle of <see
/// cref="LogicalWidth"/> × <see cref="LogicalHeight"/> 96-DPI logical pixels times the scale.
/// Shared by the heatmap window (<see cref="UsageHeatmap"/>) and the full-screen overview
/// (#26), which draws it scaled to the monitor. The fonts belong to the caller.
/// </summary>
internal sealed class HeatmapRenderer(FlyoutPalette palette, UsagePalette usage, float scale, Font titleFont, Font labelFont, Font smallFont)
{
    public const float Pad = 20f;
    public const float Cell = 11f;
    public const float Gap = 3f;
    public const float Pitch = Cell + Gap;
    public const int Weeks = 53;
    private const float DayLabelWidth = 34f;
    private const float SummaryHeight = 22f;
    private const float MonthRowHeight = 18f;
    private const float LegendHeight = 18f;

    /// <summary>The size the heatmap needs, in logical pixels (padding included).</summary>
    public const float LogicalWidth = Pad + DayLabelWidth + Weeks * Pitch - Gap + Pad;
    public const float LogicalHeight = Pad + SummaryHeight + 10f + MonthRowHeight + 7 * Pitch - Gap + 14f + LegendHeight + Pad;

    /// <summary>Upper bounds (weekly percentage points per day) of levels 0-3; above the last
    /// is level 4. Fixed, so years stay comparable - an even spread of 100% over 7 days is
    /// about 14 points a day. Below 0.5 shows as 0% and counts as "no usage".</summary>
    private static readonly double[] LevelBounds = [0.5, 5, 10, 20];

    /// <summary>Where the heatmap is drawn: its top-left corner, in pixels.</summary>
    public PointF Origin { get; init; }

    /// <summary>The area the highlighted day's value box must stay within; defaults to the
    /// heatmap's own rectangle.</summary>
    public RectangleF? HoverBounds { get; init; }

    private float S(float logical) => logical * scale;

    private float GridLeft => Origin.X + S(Pad + DayLabelWidth);
    private float GridTop => Origin.Y + S(Pad + SummaryHeight + 10f + MonthRowHeight);
    private RectangleF Bounds => new(Origin, new SizeF(S(LogicalWidth), S(LogicalHeight)));

    public static DateOnly Today => DateOnly.FromDateTime(DateTime.Now);

    /// <summary>Monday of the first (leftmost) week column of <paramref name="weeks"/>: the
    /// current week is the last one.</summary>
    public static DateOnly FirstMonday(DateOnly today, int weeks = Weeks) =>
        today.AddDays(-(((int)today.DayOfWeek + 6) % 7) - 7 * (weeks - 1));

    public static (int Column, int Row) Position(DateOnly date, DateOnly firstMonday)
    {
        var offset = date.DayNumber - firstMonday.DayNumber;
        return (offset / 7, offset % 7);
    }

    /// <summary>The level (0-4) for a day's weekly points.</summary>
    public static int Level(double points)
    {
        for (var i = 0; i < LevelBounds.Length; i++)
        {
            if (points < LevelBounds[i])
                return i;
        }
        return LevelBounds.Length;
    }

    /// <summary>Level colours: the app's green, from close to the background to full, on the
    /// flyout's neutral track for "no usage". In accessibility mode greys that differ in
    /// brightness only - the highest level has well over 3:1 contrast against level 0.</summary>
    public static Color LevelColor(int level, FlyoutPalette palette, UsagePalette usage)
    {
        if (usage.IsGreyscale)
        {
            int[] greys = usage.IsLight ? [0xD8, 0xA8, 0x80, 0x58, 0x20] : [0x3C, 0x62, 0x8A, 0xB6, 0xF0];
            return Color.FromArgb(greys[level], greys[level], greys[level]);
        }
        if (level == 0)
            return palette.Track;

        float[] strength = [0f, 0.32f, 0.55f, 0.78f, 1f];
        return Blend(palette.Background, usage.Low, strength[level]);
    }

    public static Color NoDataOutline(FlyoutPalette palette, UsagePalette usage) => usage.TrackOutline ?? palette.Track;

    private static Color Blend(Color from, Color to, float amount) => Color.FromArgb(
        (int)Math.Round(from.R + (to.R - from.R) * amount),
        (int)Math.Round(from.G + (to.G - from.G) * amount),
        (int)Math.Round(from.B + (to.B - from.B) * amount));

    public RectangleF CellRect(int column, int row)
    {
        var x = MathF.Round(GridLeft + S(column * Pitch));
        var y = MathF.Round(GridTop + S(row * Pitch));
        var size = MathF.Round(S(Cell));
        return new RectangleF(x, y, size, size);
    }

    /// <summary>Draws the whole heatmap, with <paramref name="selected"/> highlighted.</summary>
    public void Draw(Graphics g, HeatmapState state, DateOnly? selected)
    {
        var today = Today;
        var firstMonday = FirstMonday(today);
        var days = state.Days.ToDictionary(d => d.Date);
        var left = Origin.X + S(Pad);
        var right = Origin.X + S(LogicalWidth) - S(Pad);

        // Summary line, with the account on the right.
        DrawText(g, SummaryText(state, days, firstMonday, today), titleFont, palette.Text,
            new RectangleF(left, Origin.Y + S(Pad), (right - left) * 0.7f, S(SummaryHeight)));
        if (state is { LoggedIn: true, AccountLabel: { } account })
            DrawText(g, account, smallFont, palette.Secondary,
                new RectangleF(left + (right - left) * 0.7f, Origin.Y + S(Pad), (right - left) * 0.3f, S(SummaryHeight)), TextFormatFlags.Right);

        DrawMonthLabels(g, firstMonday, today);

        // Weekday labels: Mon, Wed, Fri.
        foreach (var (row, day) in new[] { (0, DayOfWeek.Monday), (2, DayOfWeek.Wednesday), (4, DayOfWeek.Friday) })
        {
            var cell = CellRect(0, row);
            DrawText(g, Strings.WeekdayShort(day), labelFont, palette.Secondary,
                new RectangleF(left, cell.Y - S(3f), S(DayLabelWidth - 6f), cell.Height + S(6f)), TextFormatFlags.NoPadding);
        }

        // The days, up to today.
        for (var date = firstMonday; date <= today; date = date.AddDays(1))
        {
            var (column, row) = Position(date, firstMonday);
            DrawDay(g, CellRect(column, row), days.TryGetValue(date, out var day) ? Level(day.WeekPoints) : null);
        }

        DrawLegend(g, left, right, GridTop + S(7 * Pitch - Gap + 14f));

        if (selected is { } highlighted && highlighted >= firstMonday && highlighted <= today)
        {
            var (column, row) = Position(highlighted, firstMonday);
            var cell = CellRect(column, row);
            using (var ring = new Pen(palette.Text, Math.Max(1f, S(1.5f))))
            using (var path = UsageBarRenderer.RoundedRect(RectangleF.Inflate(cell, S(1.5f), S(1.5f)), S(3f)))
                g.DrawPath(ring, path);
            DrawHover(g, cell, DayText(highlighted, days));
        }
    }

    /// <summary>A day's square in its level's colour, or - with <paramref name="level"/> null
    /// (no samples that day) - as an outline only.</summary>
    public void DrawDay(Graphics g, RectangleF rect, int? level) => DrawDay(g, rect, level, palette, usage, scale);

    /// <summary><see cref="DrawDay(Graphics, RectangleF, int?)"/> for other callers (the
    /// overview's heatmap preview).</summary>
    public static void DrawDay(Graphics g, RectangleF rect, int? level, FlyoutPalette palette, UsagePalette usage, float scale)
    {
        var radius = 2f * scale;
        if (level is { } l)
        {
            using var path = UsageBarRenderer.RoundedRect(rect, radius);
            using var brush = new SolidBrush(LevelColor(l, palette, usage));
            g.FillPath(brush, path);
        }
        else
        {
            var width = Math.Max(1f, scale);
            using var path = UsageBarRenderer.RoundedRect(RectangleF.Inflate(rect, -width / 2f, -width / 2f), radius);
            using var pen = new Pen(NoDataOutline(palette, usage), width);
            g.DrawPath(pen, path);
        }
    }

    /// <summary>Month names above the column that holds the month's first day, left out when
    /// they would crowd the previous one. The first column gets its month too if the next
    /// label is far enough away.</summary>
    private void DrawMonthLabels(Graphics g, DateOnly firstMonday, DateOnly today)
    {
        var labels = new List<(int Column, int Month)>();
        for (var column = 0; column < Weeks; column++)
        {
            var monday = firstMonday.AddDays(column * 7);
            for (var i = 0; i < 7; i++)
            {
                var date = monday.AddDays(i);
                if (date.Day == 1 && date <= today.AddDays(6 - ((int)today.DayOfWeek + 6) % 7))
                    labels.Add((column, date.Month));
            }
        }
        if (labels.Count == 0 || labels[0].Column >= 3)
            labels.Insert(0, (0, firstMonday.Month));

        var y = GridTop - S(MonthRowHeight);
        var lastColumn = -Weeks;
        foreach (var (column, month) in labels)
        {
            if (column - lastColumn < 3)
                continue;
            var x = CellRect(column, 0).X;
            DrawText(g, Strings.MonthShort(month), labelFont, palette.Secondary,
                new RectangleF(x, y, S(3 * Pitch + 10f), S(MonthRowHeight - 3f)), TextFormatFlags.NoPadding);
            lastColumn = column;
        }
    }

    /// <summary>Explanation on the left; "No data □   Less ■■■■■ More" on the right.</summary>
    private void DrawLegend(Graphics g, float left, float right, float y)
    {
        var size = MathF.Round(S(Cell));
        var top = MathF.Round(y + (S(LegendHeight) - size) / 2f);
        const TextFormatFlags flags = TextFormatFlags.NoPadding;

        float TextWidth(string text) => TextRenderer.MeasureText(text, smallFont, Size.Empty, flags).Width;

        var x = right - TextWidth(Strings.HeatmapMore);
        DrawText(g, Strings.HeatmapMore, smallFont, palette.Secondary, new RectangleF(x, y, TextWidth(Strings.HeatmapMore) + S(2f), S(LegendHeight)), flags);
        x -= S(6f);
        for (var level = 4; level >= 0; level--)
        {
            x -= size;
            DrawDay(g, new RectangleF(MathF.Round(x), top, size, size), level);
            x -= S(Gap);
        }
        x -= S(3f) + TextWidth(Strings.HeatmapLess);
        DrawText(g, Strings.HeatmapLess, smallFont, palette.Secondary, new RectangleF(x, y, TextWidth(Strings.HeatmapLess) + S(2f), S(LegendHeight)), flags);

        x -= S(18f) + size;
        DrawDay(g, new RectangleF(MathF.Round(x), top, size, size), null);
        x -= S(6f) + TextWidth(Strings.HeatmapNoData);
        DrawText(g, Strings.HeatmapNoData, smallFont, palette.Secondary, new RectangleF(x, y, TextWidth(Strings.HeatmapNoData) + S(2f), S(LegendHeight)), flags);

        DrawText(g, Strings.HeatmapExplanation, smallFont, palette.Secondary,
            new RectangleF(left, y, Math.Max(0, x - S(16f) - left), S(LegendHeight)), flags);
    }

    /// <summary>The day's values in a small box above the square (below it if there's no
    /// room), kept inside <see cref="HoverBounds"/>.</summary>
    private void DrawHover(Graphics g, RectangleF cell, string text)
    {
        var bounds = HoverBounds ?? Bounds;
        var textSize = TextRenderer.MeasureText(text, smallFont, Size.Empty, TextFormatFlags.NoPadding);
        var box = new RectangleF(0, 0, textSize.Width + S(12f), textSize.Height + S(6f));
        box.X = Math.Clamp(cell.X + cell.Width / 2f - box.Width / 2f, bounds.Left + S(4f), Math.Max(bounds.Left + S(4f), bounds.Right - S(4f) - box.Width));
        box.Y = cell.Y - S(6f) - box.Height;
        if (box.Y < bounds.Top + S(2f))
            box.Y = cell.Bottom + S(6f);

        using (var path = UsageBarRenderer.RoundedRect(box, S(4f)))
        using (var fill = new SolidBrush(palette.Background))
        using (var border = new Pen(palette.Border, Math.Max(1f, S(1f))))
        {
            g.FillPath(fill, path);
            g.DrawPath(border, path);
        }
        DrawText(g, text, smallFont, palette.Text, box, TextFormatFlags.HorizontalCenter | TextFormatFlags.NoPadding);
    }

    /// <summary>"128 active days in the last year · busiest week: 98% (3–9 Mar)" - over the
    /// days shown. The busiest week is a calendar week (Monday to Sunday).</summary>
    public static string SummaryText(HeatmapState state, Dictionary<DateOnly, DailyUsageRecord> days, DateOnly firstMonday, DateOnly today)
    {
        if (!state.LoggedIn)
            return Strings.MenuNotLoggedIn;

        var shown = days.Values.Where(d => d.Date >= firstMonday && d.Date <= today).ToList();
        var activeDays = shown.Count(d => Level(d.WeekPoints) > 0);
        if (activeDays == 0)
            return Strings.HeatmapNoUsageYet;

        var busiest = shown
            .GroupBy(d => Position(d.Date, firstMonday).Column)
            .Select(week => (Column: week.Key, Points: week.Sum(d => d.WeekPoints)))
            .OrderByDescending(week => week.Points)
            .ThenByDescending(week => week.Column)
            .First();
        return Strings.HeatmapSummary(activeDays, busiest.Points, firstMonday.AddDays(busiest.Column * 7));
    }

    public static string DayText(DateOnly date, Dictionary<DateOnly, DailyUsageRecord> days) =>
        days.TryGetValue(date, out var day)
            ? Strings.HeatmapDayText(date, day.WeekPoints, day.SessionPeak, day.ActiveHours)
            : Strings.HeatmapDayText(date, null, 0, 0);

    /// <summary>The day whose square (including half the gap around it) is at <paramref
    /// name="point"/>, if it's shown.</summary>
    public DateOnly? DayAt(Point point)
    {
        var column = (int)Math.Floor((point.X - GridLeft + S(Gap / 2f)) / S(Pitch));
        var row = (int)Math.Floor((point.Y - GridTop + S(Gap / 2f)) / S(Pitch));
        if (column is < 0 or >= Weeks || row is < 0 or > 6)
            return null;
        var today = Today;
        var date = FirstMonday(today).AddDays(column * 7 + row);
        return date <= today ? date : null;
    }

    /// <summary>For screen readers: the summary, plus the highlighted day's values.</summary>
    public static string Describe(HeatmapState state, DateOnly? selected)
    {
        var today = Today;
        var days = state.Days.ToDictionary(d => d.Date);
        var text = SummaryText(state, days, FirstMonday(today), today);
        return selected is { } day ? DayText(day, days) + ". " + text : text;
    }

    /// <summary>The highlighted day after an arrow key (up/down within a week, left/right by a
    /// week), starting at today; null if <paramref name="keyData"/> isn't an arrow key, the
    /// unchanged day if the step would leave the heatmap.</summary>
    public static DateOnly? Step(DateOnly? selected, Keys keyData, out bool handled)
    {
        var step = keyData switch
        {
            Keys.Up => -1,
            Keys.Down => 1,
            Keys.Left => -7,
            Keys.Right => 7,
            _ => 0,
        };
        handled = step != 0;
        if (!handled)
            return selected;
        var today = Today;
        var next = selected is { } current ? current.AddDays(step) : today;
        return next >= FirstMonday(today) && next <= today ? next : selected;
    }

    private static void DrawText(Graphics g, string text, Font font, Color color, RectangleF rect, TextFormatFlags extra = 0) =>
        UsageBarRenderer.DrawText(g, text, font, color, rect, extra);
}
