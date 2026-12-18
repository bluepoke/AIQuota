using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

public class UsageSnapshotTest
{
    private static readonly DateTimeOffset Now = new(2026, 12, 18, 10, 0, 0, TimeSpan.Zero);

    private static UsageSnapshot Snapshot(DateTimeOffset? sessionResetsAt = null, DateTimeOffset? weeklyResetsAt = null) =>
        new(40, 20, sessionResetsAt, weeklyResetsAt, Now);

    [Fact]
    public void CreditPercentIsTheUsedShareOfTheLimit()
    {
        Assert.Equal(25, (Snapshot() with { CreditUsed = 12.34m, CreditLimit = 50m }).CreditPercent);
        Assert.Equal(100, (Snapshot() with { CreditUsed = 60m, CreditLimit = 50m }).CreditPercent);
        Assert.Null((Snapshot() with { CreditUsed = 5m, CreditLimit = 0m }).CreditPercent);
        Assert.Null(Snapshot().CreditPercent);
    }

    [Fact]
    public void ASessionThatHasNotStartedHasAllItsTimeLeft()
    {
        Assert.True(Snapshot().SessionNotStarted);
        Assert.Equal(1.0, Snapshot().SessionRemainingFraction(Now));
    }

    [Fact]
    public void ARunningSessionHasTheTimeLeftUntilItsReset()
    {
        var snapshot = Snapshot(sessionResetsAt: Now.AddHours(1));

        Assert.False(snapshot.SessionNotStarted);
        Assert.Equal(0.2, snapshot.SessionRemainingFraction(Now), 6);
        Assert.Equal(0.0, snapshot.SessionRemainingFraction(Now.AddHours(2)));
    }

    [Fact]
    public void TheWeeklyPaceIsTheElapsedShareOfTheWeek()
    {
        Assert.Equal(6 / 7.0, Snapshot(weeklyResetsAt: Now.AddDays(1)).WeeklyPaceFraction(Now)!.Value, 6);
        Assert.Null(Snapshot().WeeklyPaceFraction(Now));
    }

    [Fact]
    public void AHistoryRecordGivesTheLastKnownUsage()
    {
        var record = new UsageHistoryRecord(Now.AddHours(-1), 41.6, Now.AddHours(1), 20.4, Now.AddDays(2), 5m, 50m, "EUR");

        Assert.Equal(
            new UsageSnapshot(42, 20, Now.AddHours(1), Now.AddDays(2), Now.AddHours(-1), 5m, 50m, "EUR", 41.6, 20.4),
            record.ToSnapshot(Now));
    }

    [Fact]
    public void AWindowThatHasResetSinceTheHistoryRecordCountsAsEmpty()
    {
        var record = new UsageHistoryRecord(Now.AddHours(-6), 80, Now.AddHours(-2), 20, Now.AddDays(2));

        Assert.Equal(new UsageSnapshot(0, 20, null, Now.AddDays(2), Now.AddHours(-6), SessionUtilization: 0, WeeklyUtilization: 20),
            record.ToSnapshot(Now));
        Assert.Equal(0, record.ToSnapshot(Now.AddDays(3)).WeeklyPercent);
    }
}
