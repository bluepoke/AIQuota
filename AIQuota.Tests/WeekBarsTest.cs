using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

public class WeekBarsTest
{
    private static readonly TimeZoneInfo Berlin = TimeZoneInfo.FindSystemTimeZoneById("Europe/Berlin");

    /// <summary>Tuesday, 24 Nov 2026, 09:31 in Berlin.</summary>
    private static readonly DateTimeOffset Now = DateTimeOffset.Parse("2026-11-24T08:31:00Z");

    /// <summary>The week resets on Friday 27 Nov, 09:00 in Berlin.</summary>
    private static readonly DateTimeOffset Reset = DateTimeOffset.Parse("2026-11-27T08:00:00Z");

    private static UsageSnapshot Snapshot(int week) => new(10, week, SessionResetsAt: null, WeeklyResetsAt: Reset, FetchedAt: Now);

    private static UsageHistoryRecord Record(string time, double week) =>
        new(DateTimeOffset.Parse(time), Session: 0, SessionResetsAt: null, week, Reset);

    [Fact]
    public void ShowsTheLastValueOfEachOfSevenDaysAndTheCurrentOneForToday()
    {
        UsageHistoryRecord[] history =
        [
            Record("2026-11-20T10:00:00Z", 5),
            Record("2026-11-20T20:00:00Z", 6),
            // 23:30 UTC is already the 22nd in Berlin.
            Record("2026-11-21T23:30:00Z", 9),
            Record("2026-11-23T12:00:00Z", 28),
        ];

        var bars = WeekBars.Build(history, Snapshot(31), projectedPercent: null, Now, Berlin);

        Assert.Equal(new DateOnly(2026, 11, 18), bars[0].Date);
        Assert.Equal([null, null, 6.0, null, 9.0, 28.0, 31.0], bars.Select(b => b.Percent));
        Assert.True(bars[^1].IsToday);
        Assert.Equal(Now, bars[^1].Time);
    }

    [Fact]
    public void AddsABarAtTheResetForAForecastAboveTodaysValue()
    {
        var bars = WeekBars.Build([], Snapshot(31), projectedPercent: 64, Now, Berlin);

        Assert.Equal(8, bars.Count);
        var forecast = bars[^1];
        Assert.True(forecast.IsForecast);
        Assert.Equal(new DateOnly(2026, 11, 27), forecast.Date);
        Assert.Equal(31, forecast.Percent);
        Assert.Equal(64, forecast.ProjectedPercent);
        Assert.Equal(100, forecast.PacePercent);
    }

    [Fact]
    public void HasNoForecastBarWhenTheForecastIsNotAboveTodaysValue()
    {
        Assert.Equal(7, WeekBars.Build([], Snapshot(31), projectedPercent: 31, Now, Berlin).Count);
    }

    [Fact]
    public void RunsEvenPaceThroughTheWeeklyWindows()
    {
        Assert.Equal(50, WeekBars.Pace(Reset, Reset.AddDays(-3.5)), 1e-9);
        // A reset ends its window (100%); a minute later the next one has just begun.
        Assert.Equal(100, WeekBars.Pace(Reset, Reset.AddDays(-7)), 1e-9);
        Assert.Equal(100.0 / 10080, WeekBars.Pace(Reset, Reset.AddDays(-7).AddMinutes(1)), 1e-9);
        Assert.Equal(100, WeekBars.Pace(Reset, Reset), 1e-9);
        // A day after the reset: one seventh into the next window.
        Assert.Equal(100.0 / 7, WeekBars.Pace(Reset, Reset.AddDays(1)), 1e-9);
    }

    [Fact]
    public void HasNoPaceWithoutAWeeklyReset()
    {
        Assert.Null(WeekBars.Build([], Snapshot(31) with { WeeklyResetsAt = null }, null, Now, Berlin)[^1].PacePercent);
    }
}
