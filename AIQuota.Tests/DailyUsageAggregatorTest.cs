using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

public class DailyUsageAggregatorTest
{
    private static readonly TimeZoneInfo Berlin = TimeZoneInfo.FindSystemTimeZoneById("Europe/Berlin");
    private static readonly DateTimeOffset WeekReset = DateTimeOffset.Parse("2026-11-27T09:00:00Z");

    private static UsageHistoryRecord Record(string time, double week, double session = 0, DateTimeOffset? weekResetsAt = null) =>
        new(DateTimeOffset.Parse(time), session, SessionResetsAt: null, week, weekResetsAt ?? WeekReset);

    [Fact]
    public void SumsTheWeeklyIncreasesOnTheLocalDayOfTheLaterSample()
    {
        var days = DailyUsageAggregator.Build(
        [
            Record("2026-11-23T10:00:00Z", 10, session: 30),
            Record("2026-11-23T12:00:00Z", 14.5, session: 55),
            // 23:30 UTC is already the 24th in Berlin.
            Record("2026-11-23T23:30:00Z", 20, session: 12),
            // A value that went down within the window (API noise) counts as nothing.
            Record("2026-11-24T08:00:00Z", 19),
        ], Berlin);

        Assert.Equal(
        [
            // The first sample has nothing to compare with. Active at 11:00 and 13:00 local time.
            new DailyUsageRecord(new DateOnly(2026, 11, 23), 4.5, 55, (1 << 11) | (1 << 13), WeekReset),
            new DailyUsageRecord(new DateOnly(2026, 11, 24), 5.5, 12, (1 << 0) | (1 << 9), WeekReset),
        ], days);
    }

    [Fact]
    public void CountsTheNewWindowsWholeValueAfterAWeeklyReset()
    {
        var before = Record("2026-11-27T08:00:00Z", 80);
        var after = Record("2026-11-27T11:00:00Z", 3, weekResetsAt: WeekReset.AddDays(7));

        Assert.Equal(3, DailyUsageAggregator.WeekIncrease(before, after));
    }

    [Fact]
    public void TreatsAResetTimeThatMovesWhileTheWindowIsRunningAsTheSameWindow()
    {
        var before = Record("2026-11-24T08:00:00Z", 40);
        var after = Record("2026-11-24T09:00:00Z", 42, weekResetsAt: WeekReset.AddHours(1));

        Assert.Equal(2, DailyUsageAggregator.WeekIncrease(before, after));
    }
}
