using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

public class ChartHistoryTest
{
    private static readonly DateTimeOffset Now = DateTimeOffset.Parse("2026-11-24T10:00:00Z");

    private static UsageHistoryRecord Record(DateTimeOffset time) => new(time, Session: 0, SessionResetsAt: null, Week: 10, WeekResetsAt: null);

    private static List<UsageHistoryRecord> Points(params TimeSpan[] ago) => ChartHistory.Points([.. ago.Select(a => Record(Now - a))], Now);

    [Fact]
    public void CoversTheLastSevenDays()
    {
        var points = Points(TimeSpan.FromDays(7.1), TimeSpan.FromDays(7), TimeSpan.Zero, TimeSpan.FromMinutes(-5));

        Assert.Equal([Now.AddDays(-7), Now], points.Select(p => p.Time));
    }

    [Fact]
    public void NeedsTwoPointsAnHourApart()
    {
        Assert.False(ChartHistory.HasEnough([]));
        Assert.False(ChartHistory.HasEnough(Points(TimeSpan.FromHours(5))));
        Assert.False(ChartHistory.HasEnough(Points(TimeSpan.FromMinutes(59), TimeSpan.Zero)));
        Assert.True(ChartHistory.HasEnough(Points(TimeSpan.FromMinutes(60), TimeSpan.Zero)));
    }

    [Fact]
    public void SaysHowLongItTakesUntilThereIsEnough()
    {
        Assert.Equal(TimeSpan.FromHours(1), ChartHistory.TimeUntilEnough([], Now));
        Assert.Equal(TimeSpan.FromMinutes(40), ChartHistory.TimeUntilEnough(Points(TimeSpan.FromMinutes(20), TimeSpan.Zero), Now));
    }
}
