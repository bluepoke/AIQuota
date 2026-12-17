using System.Drawing;
using System.Drawing.Drawing2D;
using AIQuota.History;
using AIQuota.Localization;

namespace AIQuota;

/// <summary>One account in the full-screen overview (#26): its state as in the flyout (with
/// its history), its daily values for the heatmap, and when it's fetched next.</summary>
internal sealed record OverviewAccount(
    FlyoutState State,
    IReadOnlyList<UsageHistoryRecord> History,
    IReadOnlyList<DailyUsageRecord> Days,
    DateTimeOffset? NextFetchAt)
{
    public string Key => State.AccountKey ?? "";
    public string Name => State.AccountLabel ?? Strings.AppTitle;
    public HeatmapState Heatmap => new(Days, State.LoggedIn, State.AccountLabel, State.Greyscale);
}

/// <summary>Everything the full-screen overview shows: the active account and every account
/// monitored in the background (#18), in the account list's order.</summary>
internal sealed record OverviewState(IReadOnlyList<OverviewAccount> Accounts, bool Greyscale)
{
    public bool IsRefreshing => Accounts.Any(a => a.State.IsRefreshing);
    public bool CanRefresh => Accounts.Any(a => a.State.LoggedIn) && !IsRefreshing;
}

/// <summary>A tinted container: background, text and secondary text.</summary>
internal readonly record struct OverviewTint(Color Container, Color Content, Color Secondary);

/// <summary>The overview's colours: the flyout's palette for the cards (<paramref name="Card"/>),
/// the screen behind them, and the Android detail screen's tinted containers (chips, the limit
/// reset banner, the forecast warning) - neutral greys in accessibility mode, so no information
/// is in hue.</summary>
internal sealed record OverviewPalette(
    FlyoutPalette Card,
    Color Screen,
    Color Chip,
    Color Outline,
    Color Accent,
    OverviewTint Positive,
    OverviewTint Info,
    OverviewTint Warning,
    Color WarningIcon)
{
    public static OverviewPalette For(bool light, bool greyscale)
    {
        var card = FlyoutPalette.For(light);
        var screen = light ? Color.FromArgb(236, 236, 236) : Color.FromArgb(30, 30, 30);
        if (greyscale)
        {
            var neutral = new OverviewTint(card.Hover, card.Text, card.Secondary);
            return new OverviewPalette(card, screen, card.Hover, card.Secondary, card.Text, neutral, neutral, neutral, card.Text);
        }
        return light
            ? new OverviewPalette(card, screen, card.Hover, Color.FromArgb(0xC5, 0xCA, 0xD3), Color.FromArgb(0x30, 0x50, 0xC8),
                Positive: new(Color.FromArgb(0xDD, 0xF3, 0xE6), Color.FromArgb(0x0F, 0x5A, 0x2E), Color.FromArgb(0x0F, 0x5A, 0x2E)),
                Info: new(Color.FromArgb(0xE8, 0xED, 0xFF), Color.FromArgb(0x1B, 0x2A, 0x66), Color.FromArgb(0x46, 0x55, 0x7F)),
                Warning: new(Color.FromArgb(0xFD, 0xF1, 0xDC), Color.FromArgb(0x6B, 0x43, 0x00), Color.FromArgb(0x6B, 0x43, 0x00)),
                WarningIcon: Color.FromArgb(0xB8, 0x6E, 0x00))
            : new OverviewPalette(card, screen, card.Hover, Color.FromArgb(0x5A, 0x5A, 0x5A), Color.FromArgb(0xA9, 0xBC, 0xFF),
                Positive: new(Color.FromArgb(0x1B, 0x2E, 0x24), Color.FromArgb(0xBD, 0xEF, 0xD0), Color.FromArgb(0xBD, 0xEF, 0xD0)),
                Info: new(Color.FromArgb(0x1C, 0x22, 0x36), Color.FromArgb(0xDC, 0xE3, 0xFF), Color.FromArgb(0xAE, 0xB9, 0xDA)),
                Warning: new(Color.FromArgb(0x2B, 0x24, 0x18), Color.FromArgb(0xF6, 0xDD, 0xB0), Color.FromArgb(0xF6, 0xDD, 0xB0)),
                WarningIcon: Color.FromArgb(0xF5, 0xB5, 0x44));
    }
}

/// <summary>The overview's fonts at one scale (pixels per 96-DPI logical pixel): the sizes of
/// the Android app's typography.</summary>
internal sealed class OverviewFonts : IDisposable
{
    public float Scale { get; }
    public Font Name { get; }
    public Font Status { get; }
    public Font CardTitle { get; }
    public Font Body { get; }
    public Font BodyStrong { get; }
    public Font Small { get; }
    public Font Tiny { get; }
    public Font RingValue { get; }
    public Font RingPercent { get; }
    public Font Countdown { get; }
    public Font Symbol { get; }

    public OverviewFonts(float scale)
    {
        Scale = scale;
        Font Make(string family, float size) => new(family, Math.Max(1f, size * scale), FontStyle.Regular, GraphicsUnit.Pixel);
        Name = Make("Segoe UI Semibold", 20f);
        Status = Make("Segoe UI", 12f);
        CardTitle = Make("Segoe UI Semibold", 14f);
        Body = Make("Segoe UI", 13f);
        BodyStrong = Make("Segoe UI Semibold", 13f);
        Small = Make("Segoe UI", 12f);
        Tiny = Make("Segoe UI", 11f);
        RingValue = Make("Segoe UI Semibold", 34f);
        RingPercent = Make("Segoe UI Semibold", 18f);
        Countdown = Make("Segoe UI", 13f);
        Symbol = Make("Segoe UI Symbol", 18f);
    }

    public void Dispose()
    {
        foreach (var font in new[] { Name, Status, CardTitle, Body, BodyStrong, Small, Tiny, RingValue, RingPercent, Countdown, Symbol })
            font.Dispose();
    }
}

/// <summary>The 7-day chart of one tile, from the last paint: where its bars are, for hovering.</summary>
internal sealed record WeekChartArea(string Key, RectangleF Plot, IReadOnlyList<RectangleF> Bars);

/// <summary>
/// Draws one account's tile of the full-screen overview (#26), laid out like the Android app's
/// detail screen (<c>ui/DetailsScreen.kt</c>): the account's name and status, then - each if
/// selected in <see cref="OverviewSettings"/> - the session and week as rings with pace and
/// forecast chips and the forecast warning, the further limits and credits, a banner per
/// available limit reset, the last 7 days with the week's forecast, and a preview of the
/// yearly heatmap. Without a token: "Login required" instead of the values.
///
/// Sizes are the Android design's dp as 96-DPI logical pixels, times the fonts' <see
/// cref="OverviewFonts.Scale"/> - which the overview picks so the rows of cards fit ("zoom to
/// fit"). The overview measures each card (<see cref="Measure"/>), gives every kind of card a
/// row of the same height in all tiles, and draws the tiles with those rows, each card
/// stretched to its row with its content centred. Like <see cref="UsageBarRenderer"/>, every
/// draw method takes a nullable <see cref="Graphics"/>: with null it only measures. Clickable
/// areas and the 7-day charts' bars are collected while drawing, for hit-testing.
/// </summary>
internal sealed class OverviewTileRenderer(OverviewPalette palette, UsagePalette usage, OverviewFonts fonts)
{
    /// <summary>Between the cards, and between the card columns of a wide tile.</summary>
    public const float CardGap = 12f;
    private const float CardPadH = 18f;
    private const float CardPadV = 16f;
    private const float RingSize = 140f;
    private const float RingStroke = 12f;
    private const float PlotHeight = 150f;
    private const float PlaceholderHeight = 110f;
    private const float BarGap = 10f;
    private const float PreviewCell = 9f;
    private const float PreviewGap = 3f;
    private const int PreviewMaxWeeks = 26;

    /// <summary>The 7-day chart is drawn once there are this many samples in range, spanning
    /// <see cref="MinChartData"/> - as in the flyout and on Android.</summary>
    private const int MinChartPoints = 2;
    private static readonly TimeSpan MinChartData = TimeSpan.FromHours(1);
    private static readonly TimeSpan ChartRange = TimeSpan.FromDays(7);

    private float S(float logical) => logical * fonts.Scale;

    /// <summary>Heatmap previews from the last draw - a click opens that account's heatmap.</summary>
    public List<(RectangleF Bounds, string Key)> HeatmapPreviews { get; } = [];

    /// <summary>Limit reset banners from the last draw - a click opens the usage page.</summary>
    public List<RectangleF> UsagePageLinks { get; } = [];

    public List<WeekChartArea> WeekCharts { get; } = [];

    /// <summary>The 7-day chart bar under the cursor: its value is shown in the chart's header.</summary>
    public (string Key, int Index)? HoverBar { get; init; }

    /// <summary>The clickable area under the cursor, drawn highlighted.</summary>
    public RectangleF? HoverArea { get; init; }

    private UsageBarRenderer Bars => new(palette.Card, usage, fonts.Scale);

    // ---------------------------------------------------------------- the tile

    /// <summary>A card (or banner) of a tile: draws (or with a null <see cref="Graphics"/>
    /// measures) itself at (left, top), the given width wide and - with a height - that tall,
    /// its content centred vertically; returns the y below it.</summary>
    public delegate float Block(Graphics? g, float left, float top, float width, float? height);

    /// <summary>The header (name, status) including the gap below it.</summary>
    public float HeaderHeight => S(28f) + S(2f) + S(18f) + S(CardGap);

    /// <summary>Draws the tile at (<paramref name="left"/>, <paramref name="top"/>): the header,
    /// then the cards one below the other in <paramref name="rows"/> - the same rows, with the
    /// same heights, in every tile, so cards of the same kind line up across the accounts. A row
    /// whose card this account doesn't have stays empty.</summary>
    public void Draw(Graphics g, OverviewAccount account, IReadOnlySet<OverviewPart> parts, float left, float top, float width,
        IReadOnlyList<(OverviewSlot Slot, float Height)> rows, DateTimeOffset now)
    {
        var y = DrawHeader(g, account, left, top, width, now);
        var blocks = Blocks(account, parts, now);
        foreach (var (slot, height) in rows)
        {
            if (blocks.TryGetValue(slot, out var block))
                block(g, left, y, width, height);
            y += height + S(CardGap);
        }
    }

    /// <summary>The natural height of each of the account's cards, <paramref name="width"/>
    /// pixels wide.</summary>
    public Dictionary<OverviewSlot, float> Measure(OverviewAccount account, IReadOnlySet<OverviewPart> parts, float width, DateTimeOffset now) =>
        Blocks(account, parts, now).ToDictionary(p => p.Key, p => p.Value(null, 0f, 0f, width, null));

    /// <summary>The account's name, and when it was fetched and is fetched next (or why not);
    /// returns the y where the cards start.</summary>
    private float DrawHeader(Graphics? g, OverviewAccount account, float left, float top, float width, DateTimeOffset now)
    {
        var y = top;
        DrawText(g, account.Name, fonts.Name, palette.Card.Text, new RectangleF(left, y, width, S(28f)));
        y += S(28f) + S(2f);
        DrawText(g, StatusOf(account, now), fonts.Status, account.State.HasError ? palette.Card.Text : palette.Card.Secondary,
            new RectangleF(left, y, width, S(18f)));
        return y + S(18f) + S(CardGap);
    }

    /// <summary>The tile's cards by their row, in the Android detail screen's order: login
    /// prompt or rings, further limits, limit reset banners (a row each), the 7-day chart, the
    /// heatmap preview.</summary>
    private Dictionary<OverviewSlot, Block> Blocks(OverviewAccount account, IReadOnlySet<OverviewPart> parts, DateTimeOffset now)
    {
        var state = account.State;
        var blocks = new Dictionary<OverviewSlot, Block>();
        if (!state.LoggedIn)
        {
            blocks[new(OverviewSlotKind.Primary)] = DrawLoginPrompt;
        }
        else if (state.Snapshot is { } snapshot)
        {
            var sections = UsageSections.Build(state, now);
            var session = sections.First(s => s.Key == UsageSections.SessionKey);
            var week = sections.First(s => s.Key == UsageSections.WeekKey);
            if (parts.Contains(OverviewPart.Rings))
                blocks[new(OverviewSlotKind.Primary)] = (g, left, top, width, height) => DrawHero(g, account, snapshot, session, week, left, top, width, height, now);

            var further = sections.Where(s => s.Key is not (UsageSections.SessionKey or UsageSections.WeekKey)).ToList();
            if (parts.Contains(OverviewPart.FurtherLimits) && further.Count > 0)
                blocks[new(OverviewSlotKind.FurtherLimits)] = (g, left, top, width, height) => DrawFurtherLimits(g, further, left, top, width, height);

            if (parts.Contains(OverviewPart.LimitResets))
            {
                var offers = snapshot.LimitResets?.Offers(now) ?? [];
                for (var i = 0; i < offers.Count; i++)
                {
                    var offer = offers[i];
                    blocks[new(OverviewSlotKind.LimitReset, i)] = (g, left, top, width, height) => DrawLimitResetBanner(g, offer, left, top, width, height, now);
                }
            }

            if (parts.Contains(OverviewPart.WeekChart))
                blocks[new(OverviewSlotKind.WeekChart)] = (g, left, top, width, height) => DrawWeekChart(g, account, snapshot, left, top, width, height, now);
        }

        if (parts.Contains(OverviewPart.HeatmapPreview))
            blocks[new(OverviewSlotKind.HeatmapPreview)] = (g, left, top, width, height) => DrawHeatmapPreview(g, account, left, top, width, height);
        return blocks;
    }

    /// <summary>"Updated 14:30 · next fetch in 3 min", "Refreshing…", the error, or "Please log in again".</summary>
    public static string StatusOf(OverviewAccount account, DateTimeOffset now)
    {
        var state = account.State;
        if (!state.LoggedIn)
            return Strings.StatusPleaseReauth;
        if (state.IsRefreshing)
            return Strings.FlyoutRefreshing;
        if (state.HasError || state.Snapshot is not { } snapshot)
            return state.StatusText;
        return Strings.OverviewStatus(snapshot.FetchedAt, account.NextFetchAt, now);
    }

    /// <summary>For screen readers: the account's name, status and values.</summary>
    public static string Describe(OverviewAccount account, DateTimeOffset now)
    {
        var state = account.State;
        var text = $"{account.Name}: {StatusOf(account, now)}";
        if (!state.LoggedIn)
            return text;
        var sections = UsageSections.Build(state, now);
        if (sections.Count > 0)
            text += ". " + string.Join("; ", sections.Select(s => $"{s.Label} {s.Percent}%" + (s.Details.Count > 0 ? ", " + s.Details[0].Text : "")));
        return text;
    }

    /// <summary>A card: <see cref="FlyoutPalette.Background"/> with a 1px border, rounded by
    /// <paramref name="radius"/>. <paramref name="content"/> draws (or measures) the inside
    /// from the given inner top and returns the y below it. With a <paramref name="height"/>
    /// taller than its content, the card is that tall and its content centred vertically.
    /// Returns the card's rectangle.</summary>
    private RectangleF Card(Graphics? g, float left, float top, float width, float? height, float radius,
        Func<Graphics?, float, float> content, Color? background = null)
    {
        var natural = content(null, top + S(CardPadV)) - top + S(CardPadV);
        var rect = new RectangleF(left, top, width, Math.Max(natural, height ?? 0f));
        var innerTop = top + S(CardPadV) + (rect.Height - natural) / 2f;
        if (g is not null)
        {
            using (var path = UsageBarRenderer.RoundedRect(rect, S(radius)))
            using (var fill = new SolidBrush(background ?? palette.Card.Background))
            using (var border = new Pen(palette.Card.Border, Math.Max(1f, S(1f))))
            {
                g.FillPath(fill, path);
                g.DrawPath(border, path);
            }
            content(g, innerTop);
        }
        return rect;
    }

    // ---------------------------------------------------------------- login

    /// <summary>Without a token: "Login required" in a card with a dashed border.</summary>
    private float DrawLoginPrompt(Graphics? g, float left, float top, float width, float? height)
    {
        var textWidth = width - 2 * S(CardPadH);
        var textHeight = Math.Max(S(20f), MeasureWrapped(Strings.OverviewLoginRequired, fonts.Body, textWidth));
        var rect = new RectangleF(left, top, width, Math.Max(textHeight + 2 * S(14f), height ?? 0f));
        if (g is not null)
        {
            using (var path = UsageBarRenderer.RoundedRect(rect, S(24f)))
            using (var fill = new SolidBrush(palette.Card.Background))
            using (var border = new Pen(palette.Outline, Math.Max(1f, S(1f))) { DashPattern = [4f, 3f] })
            {
                g.FillPath(fill, path);
                g.DrawPath(border, path);
            }
            DrawText(g, Strings.OverviewLoginRequired, fonts.Body, palette.Card.Text,
                new RectangleF(left + S(CardPadH), top + (rect.Height - textHeight) / 2f, textWidth, textHeight), TextFormatFlags.WordBreak);
        }
        return rect.Bottom;
    }

    // ---------------------------------------------------------------- rings

    /// <summary>The two rings, the pace chips and the forecast (as a chip, or as a warning when
    /// it reaches a limit before the reset).</summary>
    private float DrawHero(Graphics? g, OverviewAccount account, UsageSnapshot snapshot, UsageSection session, UsageSection week,
        float left, float top, float width, float? height, DateTimeOffset now)
    {
        var state = account.State;
        return Card(g, left, top, width, height, 28f, (g, y) =>
        {
            var innerLeft = left + S(CardPadH);
            var innerWidth = width - 2 * S(CardPadH);
            y += S(4f);
            var columnWidth = (innerWidth - S(8f)) / 2f;
            var ringSize = Math.Min(S(RingSize), columnWidth);

            var sessionStarted = !state.SessionNotStarted && snapshot.SessionResetsAt is not null;
            DrawRingColumn(g, session, Strings.OverviewSessionLabel,
                countdown: sessionStarted ? snapshot.SessionResetsAt - now : null,
                resetLine: sessionStarted ? Strings.OverviewRingResetLine(snapshot.SessionResetsAt!.Value, now) : Strings.OverviewNotStarted,
                innerLeft, y, columnWidth, ringSize);
            DrawRingColumn(g, week, Strings.FlyoutWeekTitle,
                countdown: snapshot.WeeklyResetsAt - now,
                resetLine: snapshot.WeeklyResetsAt is { } weekReset ? Strings.OverviewRingResetLine(weekReset, now) : null,
                innerLeft + columnWidth + S(8f), y, columnWidth, ringSize);
            y += ringSize + S(10f) + S(20f) + S(2f) + S(16f);

            // Chips: the pace of each window, and the forecast while it stays below the limits.
            var chips = new List<(string Text, bool Positive)>();
            if (session.PaceFraction is { } sessionPace)
                chips.Add((Strings.OverviewPaceChip(session: true, (int)Math.Round(sessionPace * 100)), false));
            if (week.PaceFraction is { } weekPace)
                chips.Add((Strings.OverviewPaceChip(session: false, (int)Math.Round(weekPace * 100)), false));
            var reachesLimit = state.SessionForecast.Kind == ForecastKind.Limit || state.WeeklyForecast.Kind == ForecastKind.Limit;
            var sessionProjected = session.ProjectedPercent is { } sp ? (int?)(int)Math.Round(sp) : null;
            var weekProjected = week.ProjectedPercent is { } wp ? (int?)(int)Math.Round(wp) : null;
            if (!reachesLimit && (sessionProjected is not null || weekProjected is not null))
                chips.Add((Strings.OverviewForecastChip(sessionProjected, weekProjected), true));
            else if (!reachesLimit && !HasChartData(account.History, now))
                chips.Add((Strings.OverviewForecastPending, false)); // a new account: no forecast without history
            if (chips.Count > 0)
                y = DrawChips(g, chips, innerLeft, y + S(12f), innerWidth);

            foreach (var (isSession, forecast) in new[] { (true, state.SessionForecast), (false, state.WeeklyForecast) })
            {
                if (forecast.Kind == ForecastKind.Limit)
                    y = DrawWarning(g, Strings.OverviewForecastHitsLimit(isSession, snapshot.FetchedAt + forecast.TimeToLimit, now), innerLeft, y + S(12f), innerWidth);
            }
            return y;
        }, background: null).Bottom;
    }

    /// <summary>A ring with its percentage and countdown inside, and below it the window's name
    /// and reset time.</summary>
    private void DrawRingColumn(Graphics? g, UsageSection section, string label, TimeSpan? countdown, string? resetLine,
        float left, float top, float columnWidth, float ringSize)
    {
        if (g is null)
            return;

        var cx = left + columnWidth / 2f;
        var cy = top + ringSize / 2f;
        var stroke = S(RingStroke);
        // As in the design: r 58 in 140, which leaves room for the pace tick sticking out.
        var radius = ringSize / 2f - stroke / 2f - S(6f);
        var colors = new UsageRingRenderer.RingColors(
            Track: usage.TrackOutline is null ? palette.Card.Track : usage.Track,
            NotStarted: usage.TrackOutline is null ? palette.Card.Track : usage.NotStarted,
            Pace: palette.Card.Text,
            Background: palette.Card.Background);
        UsageRingRenderer.Draw(g, usage, colors, cx, cy, radius, stroke, section.Sections,
            new UsageRingRenderer.Ring(section.Percent, section.ProjectedPercent, section.PaceFraction, section.OutlineOnly),
            dp: fonts.Scale, paceOverhangDp: 2f);

        // In the centre: "37" with a small "%", the countdown below.
        const TextFormatFlags flags = TextFormatFlags.NoPadding;
        var value = section.Percent.ToString();
        var valueSize = TextRenderer.MeasureText(value, fonts.RingValue, Size.Empty, flags);
        var percentSize = TextRenderer.MeasureText("%", fonts.RingPercent, Size.Empty, flags);
        var clock = countdown is { } remaining && remaining > TimeSpan.Zero ? Strings.OverviewCountdown(remaining) : null;
        var clockHeight = clock is null ? 0f : TextRenderer.MeasureText(clock, fonts.Countdown, Size.Empty, flags).Height;
        var groupHeight = valueSize.Height + (clock is null ? 0f : S(2f) + clockHeight);
        var y = cy - groupHeight / 2f;
        var x = cx - (valueSize.Width + percentSize.Width) / 2f;
        DrawText(g, value, fonts.RingValue, palette.Card.Text, new RectangleF(x, y, valueSize.Width + S(2f), valueSize.Height), flags);
        // On the value's baseline, roughly: both line boxes share their bottom, minus the
        // difference in descent.
        var baselineShift = (fonts.RingValue.Size - fonts.RingPercent.Size) * 0.22f;
        DrawText(g, "%", fonts.RingPercent, palette.Card.Secondary,
            new RectangleF(x + valueSize.Width, y + valueSize.Height - percentSize.Height - baselineShift, percentSize.Width + S(2f), percentSize.Height), flags);
        if (clock is not null)
        {
            DrawText(g, clock, fonts.Countdown, palette.Card.Secondary,
                new RectangleF(cx - ringSize / 2f, y + valueSize.Height + S(2f), ringSize, clockHeight), flags | TextFormatFlags.HorizontalCenter);
        }

        var labelTop = top + ringSize + S(10f);
        DrawText(g, label, fonts.CardTitle, palette.Card.Text, new RectangleF(left, labelTop, columnWidth, S(20f)), TextFormatFlags.HorizontalCenter);
        if (resetLine is not null)
        {
            DrawText(g, resetLine, fonts.Small, palette.Card.Secondary,
                new RectangleF(left, labelTop + S(22f), columnWidth, S(16f)), TextFormatFlags.HorizontalCenter);
        }
    }

    /// <summary>Chips in rows, each row centred: 10dp radius, 10×7dp padding, the forecast chip
    /// with a hatched swatch. Returns the y below the last row.</summary>
    private float DrawChips(Graphics? g, List<(string Text, bool Positive)> chips, float left, float top, float width)
    {
        var height = S(30f);
        var gap = S(8f);
        var swatch = S(16f);
        var measured = chips.Select(c => (c.Text, c.Positive,
            Width: S(10f) + (c.Positive ? swatch + S(6f) : 0f) + TextRenderer.MeasureText(c.Text, fonts.Small, Size.Empty, TextFormatFlags.NoPadding).Width + S(10f)))
            .ToList();

        // Break into rows that fit.
        var rows = new List<List<(string Text, bool Positive, float Width)>> { new() };
        var rowWidth = 0f;
        foreach (var chip in measured)
        {
            var needed = rows[^1].Count == 0 ? chip.Width : rowWidth + gap + chip.Width;
            if (rows[^1].Count > 0 && needed > width)
            {
                rows.Add([]);
                needed = chip.Width;
            }
            rows[^1].Add((chip.Text, chip.Positive, Math.Min(chip.Width, width)));
            rowWidth = needed;
        }

        var y = top;
        foreach (var row in rows)
        {
            var total = row.Sum(c => c.Width) + gap * (row.Count - 1);
            var x = left + (width - total) / 2f;
            foreach (var (text, positive, chipWidth) in row)
            {
                if (g is not null)
                {
                    var rect = new RectangleF(x, y, chipWidth, height);
                    var tint = positive ? palette.Positive : new OverviewTint(palette.Chip, palette.Card.Text, palette.Card.Secondary);
                    using (var path = UsageBarRenderer.RoundedRect(rect, S(10f)))
                    using (var fill = new SolidBrush(tint.Container))
                        g.FillPath(fill, path);
                    var textLeft = x + S(10f);
                    if (positive)
                    {
                        DrawHatchSwatch(g, new RectangleF(textLeft, y + (height - S(8f)) / 2f, swatch, S(8f)), usage.Low, S(2f));
                        textLeft += swatch + S(6f);
                    }
                    DrawText(g, text, fonts.Small, tint.Content, new RectangleF(textLeft, y, x + chipWidth - S(10f) - textLeft + S(2f), height), TextFormatFlags.NoPadding);
                }
                x += chipWidth + gap;
            }
            y += height + gap;
        }
        return y - gap;
    }

    /// <summary>"↗ Forecast: session limit reached at 10:58" in the warning container.</summary>
    private float DrawWarning(Graphics? g, string text, float left, float top, float width)
    {
        // The text wraps in a narrow tile rather than being cut off.
        var textLeft = left + S(12f) + S(18f) + S(10f);
        var textWidth = left + width - S(12f) - textLeft;
        var textHeight = Math.Max(S(18f), MeasureWrapped(text, fonts.Body, textWidth));
        var rect = new RectangleF(left, top, width, textHeight + 2 * S(10f));
        if (g is not null)
        {
            using (var path = UsageBarRenderer.RoundedRect(rect, S(12f)))
            using (var fill = new SolidBrush(palette.Warning.Container))
                g.FillPath(fill, path);
            DrawText(g, "↗", fonts.Symbol, palette.WarningIcon, new RectangleF(left + S(12f), top, S(18f), rect.Height), TextFormatFlags.HorizontalCenter | TextFormatFlags.NoPadding);
            DrawText(g, text, fonts.Body, palette.Warning.Content, new RectangleF(textLeft, top + S(10f), textWidth, textHeight), TextFormatFlags.WordBreak);
        }
        return rect.Bottom;
    }

    // ---------------------------------------------------------------- further limits

    /// <summary>Additional limits and credits: label and percentage, a bar, one caption line.</summary>
    private float DrawFurtherLimits(Graphics? g, List<UsageSection> sections, float left, float top, float width, float? height) =>
        Card(g, left, top, width, height, 24f, (g, y) =>
        {
            var innerLeft = left + S(CardPadH);
            var innerWidth = width - 2 * S(CardPadH);
            DrawText(g, Strings.OverviewFurtherLimits, fonts.CardTitle, palette.Card.Text, new RectangleF(innerLeft, y, innerWidth, S(20f)));
            y += S(20f);
            var bars = Bars;
            foreach (var section in sections)
            {
                y += S(12f);
                var valueWidth = S(52f);
                DrawText(g, section.Label, fonts.Body, palette.Card.Text, new RectangleF(innerLeft, y, innerWidth - valueWidth, S(18f)));
                DrawText(g, $"{section.Percent}%", fonts.BodyStrong, palette.Card.Text, new RectangleF(innerLeft + innerWidth - valueWidth, y, valueWidth, S(18f)), TextFormatFlags.Right);
                y += S(18f) + S(6f);
                bars.DrawBar(g, new RectangleF(innerLeft, y, innerWidth, S(6f)), section.Percent, section.OutlineOnly,
                    section.PaceFraction, section.ProjectedPercent, section.Sections);
                y += S(6f) + S(4f);
                if (section.Details.Count > 0)
                {
                    DrawText(g, section.Details[0].Text, fonts.Small, palette.Card.Secondary, new RectangleF(innerLeft, y, innerWidth, S(16f)));
                    y += S(16f);
                }
            }
            return y;
        }).Bottom;

    // ---------------------------------------------------------------- limit resets

    /// <summary>An available limit reset: "↺  1 full reset available / Use by Thu 23:00 · in
    /// 1d13h  ›"; a click opens the usage page.</summary>
    private float DrawLimitResetBanner(Graphics? g, LimitResetOffer offer, float left, float top, float width, float? height, DateTimeOffset now)
    {
        var rect = new RectangleF(left, top, width, Math.Max(S(66f), height ?? 0f));
        if (g is not null)
        {
            UsagePageLinks.Add(rect);
            var hovered = HoverArea == rect;
            using (var path = UsageBarRenderer.RoundedRect(rect, S(20f)))
            using (var fill = new SolidBrush(palette.Info.Container))
            {
                g.FillPath(fill, path);
                if (hovered)
                {
                    using var pen = new Pen(palette.Info.Content, Math.Max(1f, S(1.5f)));
                    g.DrawPath(pen, path);
                }
            }
            var x = left + S(16f);
            DrawText(g, "↺", fonts.Symbol, palette.Accent, new RectangleF(x, top, S(22f), rect.Height), TextFormatFlags.HorizontalCenter | TextFormatFlags.NoPadding);
            x += S(22f) + S(12f);
            var textWidth = rect.Right - S(16f) - S(18f) - S(12f) - x;
            var detail = Strings.OverviewLimitResetDetail(offer, now);
            var textTop = top + (rect.Height - (detail is null ? S(20f) : S(38f))) / 2f;
            DrawText(g, Strings.OverviewLimitResetTitle(offer), fonts.CardTitle, palette.Info.Content, new RectangleF(x, textTop, textWidth, S(20f)));
            if (detail is not null)
                DrawText(g, detail, fonts.Small, palette.Info.Secondary, new RectangleF(x, textTop + S(22f), textWidth, S(16f)));
            DrawText(g, "›", fonts.Symbol, palette.Info.Content, new RectangleF(rect.Right - S(16f) - S(18f), top, S(18f), rect.Height), TextFormatFlags.HorizontalCenter | TextFormatFlags.NoPadding);
        }
        return rect.Bottom;
    }

    // ---------------------------------------------------------------- 7-day chart

    /// <summary>Whether the 7-day chart has enough history to draw - otherwise it's still
    /// collecting data.</summary>
    public static bool HasChartData(IReadOnlyList<UsageHistoryRecord> history, DateTimeOffset now)
    {
        var points = ChartPoints(history, now);
        return points.Count >= MinChartPoints && points[^1].Time - points[0].Time >= MinChartData;
    }

    private static List<UsageHistoryRecord> ChartPoints(IReadOnlyList<UsageHistoryRecord> history, DateTimeOffset now)
    {
        var rangeStart = now - ChartRange;
        return history.Where(r => r.Time >= rangeStart && r.Time <= now).ToList();
    }

    /// <summary>"Last 7 days": one bar per day with the week's cumulative usage at its end -
    /// past days dimmed, today in its level's colour - and, when the week's forecast rises above
    /// today's value, one more bar at the reset, hatched up to the projected value. A dashed
    /// line for the even pace, day labels below, a legend. Hovering a bar shows its value in
    /// the header.</summary>
    private float DrawWeekChart(Graphics? g, OverviewAccount account, UsageSnapshot snapshot, float left, float top, float width, float? height, DateTimeOffset now) =>
        Card(g, left, top, width, height, 24f, (g, y) =>
        {
            var innerLeft = left + S(CardPadH);
            var innerWidth = width - 2 * S(CardPadH);
            var enoughData = HasChartData(account.History, now);
            var bars = WeekBars.Build(ChartPoints(account.History, now), snapshot, account.State.WeeklyForecast.ProjectedPercent, now);

            var subtitle = Strings.OverviewWeekSubtitle;
            if (HoverBar is { } hover && hover.Key == account.Key && hover.Index < bars.Count && bars[hover.Index] is { Time: { } time } hovered)
            {
                var value = hovered.IsForecast ? hovered.ProjectedPercent : hovered.Percent;
                if (value is { } percent)
                    subtitle = Strings.OverviewWeekBar(time, percent, hovered.IsForecast);
            }
            var subtitleWidth = enoughData ? Math.Min(TextRenderer.MeasureText(subtitle, fonts.Small).Width + S(2f), innerWidth * 0.6f) : 0f;
            DrawText(g, Strings.FlyoutHistoryTitle, fonts.CardTitle, palette.Card.Text, new RectangleF(innerLeft, y, innerWidth - subtitleWidth, S(20f)));
            if (enoughData)
                DrawText(g, subtitle, fonts.Small, palette.Card.Secondary, new RectangleF(innerLeft + innerWidth - subtitleWidth, y, subtitleWidth, S(20f)), TextFormatFlags.Right);
            y += S(20f) + S(12f);

            if (!enoughData)
                return DrawCollecting(g, account.History, innerLeft, y, innerWidth, now);

            var plot = new RectangleF(innerLeft, y, innerWidth, S(PlotHeight));
            var barRects = DrawBars(g, bars, plot, account.Key);
            if (g is not null)
                WeekCharts.Add(new WeekChartArea(account.Key, plot, barRects));
            y += S(PlotHeight) + S(12f);

            // Day labels under the bars.
            for (var i = 0; i < bars.Count; i++)
            {
                var bar = bars[i];
                var label = bar.IsToday ? Strings.OverviewToday : Strings.WeekdayShort(bar.Date.DayOfWeek);
                DrawText(g, label, fonts.Tiny, bar.IsToday ? palette.Card.Text : palette.Card.Secondary,
                    new RectangleF(barRects[i].X - S(4f), y, barRects[i].Width + S(8f), S(16f)), TextFormatFlags.HorizontalCenter);
            }
            y += S(16f) + S(12f);
            return DrawLegend(g, snapshot, innerLeft, y, innerWidth);
        }).Bottom;

    /// <summary>The bars (and the even-pace line through them) in <paramref name="plot"/>;
    /// returns each bar's column, also when only measuring.</summary>
    private List<RectangleF> DrawBars(Graphics? g, IReadOnlyList<WeekBar> bars, RectangleF plot, string key)
    {
        var gap = S(BarGap);
        var barWidth = (plot.Width - gap * (bars.Count - 1)) / bars.Count;
        var columns = Enumerable.Range(0, bars.Count).Select(i => new RectangleF(plot.X + i * (barWidth + gap), plot.Y, barWidth, plot.Height)).ToList();
        if (g is null)
            return columns;

        float Y(double percent) => plot.Bottom - (float)(Math.Clamp(percent, 0, 100) / 100.0) * plot.Height;
        var topRadius = S(8f);
        var bottomRadius = S(3f);
        // A bar from 0 to `to`, at least as tall as its rounded corners.
        GraphicsPath Shape(float left, double to, float radius) =>
            BarPath(RectangleF.FromLTRB(left, Math.Min(Y(to), plot.Bottom - topRadius - bottomRadius), left + barWidth, plot.Bottom), radius, bottomRadius);

        var pastDay = Blend(palette.Card.Background, usage.Low, 0.6f);
        for (var i = 0; i < bars.Count; i++)
        {
            var bar = bars[i];
            if (bar.Percent is not { } percent)
                continue;
            var left = columns[i].X;
            var level = usage.ForPercent((int)Math.Round(percent));
            var selected = HoverBar is { } hover && hover.Key == key && hover.Index == i;

            if (bar.ProjectedPercent is { } projected)
            {
                // The forecast bar: today's value filled, then hatched up to the projected value.
                using var outer = Shape(left, projected, topRadius);
                var previousClip = g.Clip;
                g.SetClip(outer, CombineMode.Intersect);
                DrawStripes(g, new RectangleF(left, plot.Y, barWidth, plot.Height), usage.ForPercent((int)Math.Round(Math.Clamp(projected, 0, 100))));
                g.Clip = previousClip;
                if (percent > 0)
                {
                    using var fillPath = Shape(left, percent, bottomRadius);
                    using var fill = new SolidBrush(level);
                    g.FillPath(fill, fillPath);
                }
                if (selected)
                {
                    using var pen = new Pen(palette.Card.Text, S(1.5f));
                    g.DrawPath(pen, outer);
                }
                continue;
            }

            var color = bar.IsToday ? level
                : usage.IsGreyscale || percent <= UsagePalette.MediumThreshold ? pastDay
                : Blend(level, palette.Card.Background, 0.45f);
            using var path = Shape(left, percent, topRadius);
            using (var brush = new SolidBrush(color))
                g.FillPath(brush, path);
            if (selected)
            {
                using var pen = new Pen(palette.Card.Text, S(1.5f));
                g.DrawPath(pen, path);
            }
        }

        // Baseline
        using (var baseline = new Pen(palette.Card.Track, Math.Max(1f, S(1f))))
            g.DrawLine(baseline, plot.Left, plot.Bottom - S(0.5f), plot.Right, plot.Bottom - S(0.5f));

        // Even pace: through the bars' centres, broken where a window starts anew.
        var paceWidth = S(1.2f);
        using var pace = new Pen(palette.Card.Secondary, paceWidth) { DashPattern = [S(3f) / paceWidth, S(3f) / paceWidth] };
        for (var i = 1; i < bars.Count; i++)
        {
            if (bars[i - 1].PacePercent is not { } a || bars[i].PacePercent is not { } b || b < a)
                continue;
            g.DrawLine(pace, columns[i - 1].X + barWidth / 2f, Y(a), columns[i].X + barWidth / 2f, Y(b));
        }
        return columns;
    }

    /// <summary>Usage ■ · Forecast ▨ · Even pace ┄, in one row (or more, if it doesn't fit).</summary>
    private float DrawLegend(Graphics? g, UsageSnapshot snapshot, float left, float top, float width)
    {
        var items = new[] { (Strings.OverviewLegendUsage, 0), (Strings.OverviewLegendForecast, 1), (Strings.OverviewLegendPace, 2) };
        var rowHeight = S(18f);
        var x = left;
        var y = top;
        foreach (var (text, kind) in items)
        {
            var swatchWidth = kind == 2 ? S(14f) : S(10f);
            var itemWidth = swatchWidth + S(6f) + TextRenderer.MeasureText(text, fonts.Small, Size.Empty, TextFormatFlags.NoPadding).Width + S(2f);
            if (x > left && x + itemWidth > left + width)
            {
                x = left;
                y += rowHeight + S(4f);
            }
            if (g is not null)
            {
                var swatch = new RectangleF(x, y + (rowHeight - S(10f)) / 2f, swatchWidth, S(10f));
                var color = usage.ForPercent(snapshot.WeeklyPercent);
                switch (kind)
                {
                    case 0:
                        using (var path = UsageBarRenderer.RoundedRect(swatch, S(3f)))
                        using (var brush = new SolidBrush(color))
                            g.FillPath(brush, path);
                        break;
                    case 1:
                        DrawHatchSwatch(g, swatch, color, S(3f));
                        break;
                    default:
                        using (var pen = new Pen(palette.Card.Secondary, S(2f)) { DashPattern = [1.5f, 1f] })
                            g.DrawLine(pen, swatch.Left, swatch.Top + swatch.Height / 2f, swatch.Right, swatch.Top + swatch.Height / 2f);
                        break;
                }
                DrawText(g, text, fonts.Small, palette.Card.Secondary,
                    new RectangleF(x + swatchWidth + S(6f), y, itemWidth - swatchWidth - S(6f), rowHeight), TextFormatFlags.NoPadding);
            }
            x += itemWidth + S(16f);
        }
        return y + rowHeight;
    }

    /// <summary>Not enough history yet: seven dashed outline bars and what the chart needs.</summary>
    private float DrawCollecting(Graphics? g, IReadOnlyList<UsageHistoryRecord> history, float left, float top, float width, DateTimeOffset now)
    {
        float[] heights = [0.18f, 0.30f, 0.42f, 0.55f, 0.68f, 0.80f, 0.92f];
        var plotHeight = S(PlaceholderHeight);
        if (g is not null)
        {
            var gap = S(BarGap);
            var barWidth = (width - gap * (heights.Length - 1)) / heights.Length;
            var stroke = Math.Max(1f, S(1.5f));
            using var pen = new Pen(palette.Outline, stroke) { DashPattern = [S(4f) / stroke, S(3f) / stroke] };
            for (var i = 0; i < heights.Length; i++)
            {
                var x0 = left + i * (barWidth + gap) + stroke / 2f;
                var x1 = x0 + barWidth - stroke;
                var y0 = top + plotHeight * (1 - heights[i]) + stroke / 2f;
                var r = Math.Min(S(8f), (x1 - x0) / 2f);
                // Open at the bottom, where the baseline is.
                using var path = new GraphicsPath();
                path.AddLine(x0, top + plotHeight, x0, y0 + r);
                path.AddArc(x0, y0, 2 * r, 2 * r, 180, 90);
                path.AddLine(x0 + r, y0, x1 - r, y0);
                path.AddArc(x1 - 2 * r, y0, 2 * r, 2 * r, 270, 90);
                path.AddLine(x1, y0 + r, x1, top + plotHeight);
                g.DrawPath(pen, path);
            }
            using var baseline = new Pen(palette.Card.Track, Math.Max(1f, S(1f)));
            g.DrawLine(baseline, left, top + plotHeight - S(0.5f), left + width, top + plotHeight - S(0.5f));
        }
        var y = top + plotHeight + S(12f);

        var points = ChartPoints(history, now);
        // The span is measured from the oldest sample in range, and new ones keep coming - so
        // it's reached at oldest + MinChartData.
        var remaining = points.Count > 0 ? points[0].Time + MinChartData - now : MinChartData;
        var text = Strings.FlyoutCollectingData(MinChartPoints, MinChartData, remaining);
        var height = MeasureWrapped(text, fonts.Small, width);
        DrawText(g, text, fonts.Small, palette.Card.Secondary, new RectangleF(left, y, width, height), TextFormatFlags.WordBreak);
        return y + height;
    }

    // ---------------------------------------------------------------- heatmap preview

    /// <summary>"Yearly heatmap · Open ›", the last up to 26 weeks as a small grid, the level
    /// legend; a click opens the heatmap. Without any usage yet: outlines only, today marked,
    /// and that it fills from today.</summary>
    private float DrawHeatmapPreview(Graphics? g, OverviewAccount account, float left, float top, float width, float? height)
    {
        var today = HeatmapRenderer.Today;
        var days = account.Days.ToDictionary(d => d.Date);
        var empty = !account.Days.Any(d => HeatmapRenderer.Level(d.WeekPoints) > 0);
        var hovered = HoverArea is { } area && area.Location == new PointF(left, top);

        var rect = Card(g, left, top, width, height, 24f, (g, y) =>
        {
            var innerLeft = left + S(CardPadH);
            var innerWidth = width - 2 * S(CardPadH);
            var openText = Strings.OverviewOpenHeatmap + " ›";
            var openWidth = empty ? 0f : TextRenderer.MeasureText(openText, fonts.Body).Width + S(2f);
            DrawText(g, Strings.OverviewHeatmapPreview, fonts.CardTitle, palette.Card.Text, new RectangleF(innerLeft, y, innerWidth - openWidth, S(20f)));
            if (!empty)
                DrawText(g, openText, fonts.Body, palette.Accent, new RectangleF(innerLeft + innerWidth - openWidth, y, openWidth, S(20f)), TextFormatFlags.Right);
            y += S(20f) + S(12f);

            var pitch = S(PreviewCell + PreviewGap);
            var weeks = Math.Clamp((int)((innerWidth + S(PreviewGap)) / pitch), 1, PreviewMaxWeeks);
            if (g is not null)
            {
                var firstMonday = HeatmapRenderer.FirstMonday(today, weeks);
                var cell = S(PreviewCell);
                for (var date = firstMonday; date <= today; date = date.AddDays(1))
                {
                    var (column, row) = HeatmapRenderer.Position(date, firstMonday);
                    var square = new RectangleF(innerLeft + column * pitch, y + row * pitch, cell, cell);
                    if (empty)
                    {
                        // Every day an outline, today filled with level 1 and outlined in the low colour.
                        if (date == today)
                        {
                            HeatmapRenderer.DrawDay(g, square, 1, palette.Card, usage, fonts.Scale);
                            using var pen = new Pen(usage.Low, Math.Max(1f, S(1f)));
                            using var path = UsageBarRenderer.RoundedRect(RectangleF.Inflate(square, -S(0.5f), -S(0.5f)), S(2f));
                            g.DrawPath(pen, path);
                        }
                        else
                        {
                            HeatmapRenderer.DrawDay(g, square, null, palette.Card, usage, fonts.Scale);
                        }
                    }
                    else
                    {
                        HeatmapRenderer.DrawDay(g, square, days.TryGetValue(date, out var day) ? HeatmapRenderer.Level(day.WeekPoints) : null,
                            palette.Card, usage, fonts.Scale);
                    }
                }
            }
            y += 7 * pitch - S(PreviewGap) + S(12f);

            if (empty)
            {
                var height = MeasureWrapped(Strings.HeatmapNoUsageYet, fonts.Small, innerWidth);
                DrawText(g, Strings.HeatmapNoUsageYet, fonts.Small, palette.Card.Secondary, new RectangleF(innerLeft, y, innerWidth, height), TextFormatFlags.WordBreak);
                return y + height;
            }

            // Less ■■■■■ More
            if (g is not null)
            {
                var x = innerLeft;
                var lessWidth = TextRenderer.MeasureText(Strings.HeatmapLess, fonts.Tiny, Size.Empty, TextFormatFlags.NoPadding).Width;
                DrawText(g, Strings.HeatmapLess, fonts.Tiny, palette.Card.Secondary, new RectangleF(x, y, lessWidth + S(2f), S(14f)), TextFormatFlags.NoPadding);
                x += lessWidth + S(8f);
                for (var level = 0; level <= 4; level++)
                {
                    HeatmapRenderer.DrawDay(g, new RectangleF(x, y + S(2.5f), S(9f), S(9f)), level, palette.Card, usage, fonts.Scale);
                    x += S(9f) + S(4f);
                }
                x += S(4f);
                DrawText(g, Strings.HeatmapMore, fonts.Tiny, palette.Card.Secondary, new RectangleF(x, y, S(60f), S(14f)), TextFormatFlags.NoPadding);
            }
            return y + S(14f);
        }, background: hovered ? palette.Card.Hover : null);

        if (g is not null && !empty)
            HeatmapPreviews.Add((rect, account.Key));
        return rect.Bottom;
    }

    // ---------------------------------------------------------------- helpers

    /// <summary>The forecast's stripes as a swatch, for the forecast chip and the legend.</summary>
    private void DrawHatchSwatch(Graphics g, RectangleF rect, Color color, float radius)
    {
        using var path = UsageBarRenderer.RoundedRect(rect, radius);
        var previousClip = g.Clip;
        g.SetClip(path, CombineMode.Intersect);
        DrawStripes(g, rect, color);
        g.Clip = previousClip;
    }

    /// <summary>Diagonal stripes rising to the right, as on Android's bars: 2dp wide every 5dp,
    /// measured across them. The caller clips.</summary>
    private void DrawStripes(Graphics g, RectangleF rect, Color color)
    {
        var spacing = S(UsageRingRenderer.StripePeriodDp) * MathF.Sqrt(2f);
        using var pen = new Pen(color, S(UsageRingRenderer.StripeDp));
        for (var x = rect.X - rect.Height; x < rect.Right + spacing; x += spacing)
            g.DrawLine(pen, x, rect.Bottom, x + rect.Height, rect.Y);
    }

    /// <summary>A bar rounded by <paramref name="top"/> at the top and <paramref name="bottom"/>
    /// at the bottom.</summary>
    private static GraphicsPath BarPath(RectangleF r, float top, float bottom)
    {
        var path = new GraphicsPath();
        var t = Math.Min(top, Math.Min(r.Width / 2f, r.Height / 2f));
        var b = Math.Min(bottom, Math.Min(r.Width / 2f, r.Height / 2f));
        if (t <= 0 || b <= 0)
        {
            path.AddRectangle(r);
            return path;
        }
        path.AddArc(r.X, r.Y, 2 * t, 2 * t, 180, 90);
        path.AddArc(r.Right - 2 * t, r.Y, 2 * t, 2 * t, 270, 90);
        path.AddArc(r.Right - 2 * b, r.Bottom - 2 * b, 2 * b, 2 * b, 0, 90);
        path.AddArc(r.X, r.Bottom - 2 * b, 2 * b, 2 * b, 90, 90);
        path.CloseFigure();
        return path;
    }

    private static Color Blend(Color from, Color to, float amount) => Color.FromArgb(
        (int)Math.Round(from.R + (to.R - from.R) * amount),
        (int)Math.Round(from.G + (to.G - from.G) * amount),
        (int)Math.Round(from.B + (to.B - from.B) * amount));

    private static float MeasureWrapped(string text, Font font, float width) =>
        TextRenderer.MeasureText(text, font, new Size(Math.Max(1, (int)width), int.MaxValue), TextFormatFlags.WordBreak | TextFormatFlags.NoPrefix).Height;

    private static void DrawText(Graphics? g, string text, Font font, Color color, RectangleF rect, TextFormatFlags extra = 0) =>
        UsageBarRenderer.DrawText(g, text, font, color, rect, extra);
}

/// <summary>One bar of the 7-day chart: the cumulative weekly usage at the end of a day.
/// <paramref name="Percent"/>: null when there's no sample that day. <paramref name="Time"/>:
/// the sample the value comes from (now for today, the reset for the forecast). <paramref
/// name="PacePercent"/>: where even usage would be at that time. <paramref
/// name="ProjectedPercent"/>: the forecast bar's projected value.</summary>
internal sealed record WeekBar(DateOnly Date, double? Percent, DateTimeOffset? Time, double? PacePercent, bool IsToday = false, double? ProjectedPercent = null)
{
    public bool IsForecast => ProjectedPercent is not null;
}

/// <summary>The bars of the 7-day chart, as on Android (<c>core/WeekBars.kt</c>): the last 7
/// days, each with the weekly usage at its end (today: the current value), and - when the
/// week's forecast rises above today's value - one more bar at the weekly reset with the
/// projected value.</summary>
internal static class WeekBars
{
    public const int Days = 7;

    public static List<WeekBar> Build(IReadOnlyList<UsageHistoryRecord> history, UsageSnapshot snapshot, double? projectedPercent, DateTimeOffset now)
    {
        var today = DateOnly.FromDateTime(now.LocalDateTime);
        var reset = snapshot.WeeklyResetsAt;
        var current = snapshot.WeeklyUtilization ?? snapshot.WeeklyPercent;
        var bars = new List<WeekBar>();
        for (var back = Days - 1; back >= 0; back--)
        {
            var date = today.AddDays(-back);
            if (back == 0)
            {
                bars.Add(new WeekBar(date, current, now, reset is { } r ? Pace(r, now) : null, IsToday: true));
                continue;
            }
            var start = LocalMidnight(date);
            var end = LocalMidnight(date.AddDays(1));
            var last = history.LastOrDefault(h => h.Time >= start && h.Time < end && h.Time <= now);
            bars.Add(new WeekBar(date, last?.Week, last?.Time, reset is { } r2 ? Pace(r2, end) : null));
        }
        if (reset is not { } weekReset || projectedPercent is not { } projected || projected <= current)
            return bars;
        bars.Add(new WeekBar(DateOnly.FromDateTime(weekReset.LocalDateTime), current, weekReset, 100, ProjectedPercent: Math.Min(projected, 100)));
        return bars;
    }

    private static DateTimeOffset LocalMidnight(DateOnly date)
    {
        var local = date.ToDateTime(TimeOnly.MinValue);
        return new DateTimeOffset(local, TimeZoneInfo.Local.GetUtcOffset(local));
    }

    /// <summary>Even pace at <paramref name="time"/>, in % of its weekly window - windows repeat
    /// every week from <paramref name="reset"/>.</summary>
    public static double Pace(DateTimeOffset reset, DateTimeOffset time)
    {
        var week = UsageWindows.Week.Ticks;
        var offset = (time - reset).Ticks;
        // The window holding `time` ends at the first reset at or after it.
        var weeks = (long)Math.Floor((offset + week - 1) / (double)week);
        var windowReset = reset + TimeSpan.FromTicks(weeks * week);
        return UsageWindows.WeeklyPaceFraction(windowReset, time) * 100;
    }
}

/// <summary>The kinds of rows in the overview's tiles, in their order.</summary>
internal enum OverviewSlotKind
{
    /// <summary>The rings - or, without a token, the login prompt.</summary>
    Primary,
    FurtherLimits,
    LimitReset,
    WeekChart,
    HeatmapPreview,
}

/// <summary>A row of the overview's tiles: a kind of card, and for the limit reset banners
/// which one (each banner has a row of its own).</summary>
internal readonly record struct OverviewSlot(OverviewSlotKind Kind, int Index = 0);
