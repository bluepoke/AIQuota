namespace AIQuota.History;

/// <summary>What the 7-day charts (flyout and full-screen overview) show of an account's
/// history, and when there's enough of it to draw one - as on Android. Platform-neutral on
/// purpose, so AIQuota.Tests can link and test it.</summary>
internal static class ChartHistory
{
    public static readonly TimeSpan Range = TimeSpan.FromDays(7);

    /// <summary>A chart is drawn once there are at least this many samples in range...</summary>
    public const int MinPoints = 2;

    /// <summary>...the first and the last at least this far apart.</summary>
    public static readonly TimeSpan MinSpan = TimeSpan.FromHours(1);

    /// <summary>The samples in range, oldest first (as <paramref name="history"/> is).</summary>
    public static List<UsageHistoryRecord> Points(IReadOnlyList<UsageHistoryRecord> history, DateTimeOffset now)
    {
        var rangeStart = now - Range;
        return history.Where(r => r.Time >= rangeStart && r.Time <= now).ToList();
    }

    /// <param name="points">From <see cref="Points"/>.</param>
    public static bool HasEnough(IReadOnlyList<UsageHistoryRecord> points) =>
        points.Count >= MinPoints && points[^1].Time - points[0].Time >= MinSpan;

    /// <summary>How long it takes until there's enough: the span is measured from the oldest
    /// sample in range, and new ones keep coming every few minutes while the app runs. With no
    /// sample yet, the first refresh starts the clock.</summary>
    public static TimeSpan TimeUntilEnough(IReadOnlyList<UsageHistoryRecord> points, DateTimeOffset now) =>
        points.Count > 0 ? points[0].Time + MinSpan - now : MinSpan;
}
