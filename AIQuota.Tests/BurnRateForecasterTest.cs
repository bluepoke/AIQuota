using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

public class BurnRateForecasterTest
{
    private static readonly DateTimeOffset Reset = At(200);

    private static DateTimeOffset At(double minutes) => DateTimeOffset.Parse("2026-11-24T10:00:00Z").AddMinutes(minutes);

    private static UsagePoint Point(double minute, double percent, DateTimeOffset? resetsAt = null) => new(At(minute), percent, resetsAt ?? Reset);

    /// <summary>1 point per minute.</summary>
    private static readonly UsagePoint[] Rising = [Point(0, 10), Point(10, 20), Point(20, 30)];

    private static UsageForecast SessionForecast(UsagePoint[] points, DateTimeOffset now) =>
        BurnRateForecaster.Forecast(points, Reset, BurnRateForecaster.Session, now);

    [Fact]
    public void ForecastsTheLimitWhenTheCurrentRateReachesItBeforeTheReset()
    {
        // 30% at minute 20 reaches 100% at minute 90, long before the reset at 200.
        Assert.Equal(new UsageForecast(ForecastKind.Limit, TimeSpan.FromMinutes(65), ProjectedPercent: 100), SessionForecast(Rising, At(25)));
    }

    [Fact]
    public void ProjectsTheLevelAtTheResetWhenThatComesFirst()
    {
        // 0.1 points per minute: 12% at minute 20 grows to 18% by the reset at minute 80.
        var reset = At(80);
        UsagePoint[] points = [Point(0, 10, reset), Point(10, 11, reset), Point(20, 12, reset)];

        var forecast = BurnRateForecaster.Forecast(points, reset, BurnRateForecaster.Session, At(20));

        Assert.Equal(ForecastKind.ResetFirst, forecast.Kind);
        Assert.Equal(18, forecast.ProjectedPercent!.Value, 1e-9);
    }

    [Fact]
    public void HasNoForecastBeforeTheSessionStarts() =>
        Assert.Equal(UsageForecast.None, BurnRateForecaster.Forecast(Rising, null, BurnRateForecaster.Session, At(20)));

    [Fact]
    public void HasNoForecastWhenTheNewestSampleIsTooOld() =>
        Assert.Equal(UsageForecast.None, SessionForecast(Rising, At(51)));

    [Fact]
    public void HasNoForecastFromTooFewSamples() =>
        Assert.Equal(UsageForecast.None, SessionForecast(Rising[..2], At(20)));

    [Fact]
    public void HasNoForecastFromTooShortASpan() =>
        Assert.Equal(UsageForecast.None, SessionForecast([Point(14, 10), Point(17, 20), Point(20, 30)], At(20)));

    [Fact]
    public void HasNoForecastWhileUsageIsNotRising() =>
        Assert.Equal(UsageForecast.None, SessionForecast([Point(0, 30), Point(10, 30), Point(20, 30)], At(20)));

    [Fact]
    public void HasNoForecastOnceTheLimitIsReached() =>
        Assert.Equal(UsageForecast.None, SessionForecast([Point(0, 90), Point(10, 95), Point(20, 100)], At(20)));

    [Fact]
    public void IgnoresSamplesOfAnotherWindow() =>
        Assert.Equal(UsageForecast.None, SessionForecast([.. Rising.Select(p => p with { ResetsAt = At(500) })], At(20)));

    [Fact]
    public void UsesOnlyTheUnbrokenStretchAfterAGapInTheSession()
    {
        // The samples before the 16-minute gap would make it rise; after it, usage is flat.
        UsagePoint[] points = [Point(0, 0), Point(2, 20), Point(18, 40), Point(24, 40), Point(30, 40)];

        Assert.Equal(UsageForecast.None, SessionForecast(points, At(30)));
    }

    [Fact]
    public void TreatsResetTimesAFewMinutesApartAsTheSameWindow()
    {
        UsagePoint[] points = [Point(0, 10, Reset.AddMinutes(-4)), Point(10, 20, Reset.AddMinutes(5)), Point(20, 30)];

        Assert.Equal(ForecastKind.Limit, SessionForecast(points, At(20)).Kind);
    }
}
