using AIQuota.History;

namespace AIQuota;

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
/// projected value. Platform-neutral on purpose, so AIQuota.Tests can link and test it.</summary>
internal static class WeekBars
{
    public const int Days = 7;

    /// <param name="zone">Time zone that defines a "day"; defaults to the local one.</param>
    public static List<WeekBar> Build(IReadOnlyList<UsageHistoryRecord> history, UsageSnapshot snapshot, double? projectedPercent, DateTimeOffset now, TimeZoneInfo? zone = null)
    {
        zone ??= TimeZoneInfo.Local;
        var today = DailyUsageAggregator.DayOf(now, zone);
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
            var start = Midnight(date, zone);
            var end = Midnight(date.AddDays(1), zone);
            var last = history.LastOrDefault(h => h.Time >= start && h.Time < end && h.Time <= now);
            bars.Add(new WeekBar(date, last?.Week, last?.Time, reset is { } r2 ? Pace(r2, end) : null));
        }
        if (reset is not { } weekReset || projectedPercent is not { } projected || projected <= current)
            return bars;
        bars.Add(new WeekBar(DailyUsageAggregator.DayOf(weekReset, zone), current, weekReset, 100, ProjectedPercent: Math.Min(projected, 100)));
        return bars;
    }

    private static DateTimeOffset Midnight(DateOnly date, TimeZoneInfo zone)
    {
        var local = date.ToDateTime(TimeOnly.MinValue);
        return new DateTimeOffset(local, zone.GetUtcOffset(local));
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
