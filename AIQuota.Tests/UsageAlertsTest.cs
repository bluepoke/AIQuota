using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

/// <summary>The cases of the Android app's <c>UsageAlertsTest</c>, and what's kept of the
/// limit reset notifications.</summary>
public class UsageAlertsTest
{
    private static readonly DateTimeOffset Now = new(2026, 11, 24, 9, 0, 0, TimeSpan.Zero);
    private static readonly DateTimeOffset SessionReset = Now.AddHours(4.5);
    private static readonly DateTimeOffset WeekReset = Now.AddDays(6);

    /// <summary>What the account has saved as notified.</summary>
    private IReadOnlyCollection<LimitResetNotice> _saved = [];
    private UsageAlerts _alerts;

    public UsageAlertsTest() => _alerts = Restart();

    private UsageAlerts Restart() => _alerts = new UsageAlerts(() => _saved, notified => _saved = [.. notified]);

    private static UsageSnapshot Snapshot(int session, int week = 10, IReadOnlyList<UsageLimitInfo>? limits = null) =>
        new(session, week, SessionReset, WeekReset, Now, AdditionalLimits: limits);

    private IReadOnlyList<UsageAlert> Evaluate(UsageSnapshot snapshot, UsageForecast? forecast = null) =>
        _alerts.Evaluate(snapshot, forecast ?? UsageForecast.None, Now);

    [Fact]
    public void AThresholdIsNotifiedOnceAndAgainOnlyAfterUsageDroppedBelowIt()
    {
        Assert.Equal([new SessionUsageAlert(92, SessionReset)], Evaluate(Snapshot(session: 92)));
        Assert.Empty(Evaluate(Snapshot(session: 95)));
        Assert.Empty(Evaluate(Snapshot(session: 10)));
        Assert.Equal([new SessionUsageAlert(90, SessionReset)], Evaluate(Snapshot(session: 90)));
    }

    [Fact]
    public void WeekAndEachAdditionalLimitHaveTheirOwnNotification()
    {
        var opus = new UsageLimitInfo("weekly:opus", UsageLimitGroup.Weekly, "Opus", 91, WeekReset);

        Assert.Equal([new WeeklyUsageAlert(90, WeekReset), new LimitUsageAlert(opus)],
            Evaluate(Snapshot(session: 20, week: 90, [opus])));
        Assert.Empty(Evaluate(Snapshot(session: 20, week: 90, [opus])));

        // A limit that's no longer reported is forgotten, so it's notified again when it comes back.
        Assert.Empty(Evaluate(Snapshot(session: 20, week: 90)));
        Assert.Equal([new LimitUsageAlert(opus)], Evaluate(Snapshot(session: 20, week: 90, [opus])));
    }

    [Fact]
    public void ASessionForecastWithin30MinutesIsNotifiedOnceAndReArmedOnlyBeyond45Minutes()
    {
        IReadOnlyList<UsageAlert> LimitIn(int minutes) =>
            Evaluate(Snapshot(session: 60), new UsageForecast(ForecastKind.Limit, TimeSpan.FromMinutes(minutes), 100));

        Assert.Equal([new SessionForecastAlert(TimeSpan.FromMinutes(25), SessionReset)], LimitIn(25));
        Assert.Empty(LimitIn(40));
        Assert.Empty(LimitIn(20));
        Assert.Empty(LimitIn(50));
        Assert.Equal([new SessionForecastAlert(TimeSpan.FromMinutes(20), SessionReset)], LimitIn(20));

        // No forecast any more: armed again.
        Assert.Empty(Evaluate(Snapshot(session: 60)));
        Assert.Single(LimitIn(20));
    }

    private static LimitResetGrant Grant(string id, TimeSpan endsIn) =>
        new(id, LimitResetKind.Weekly, 1, 1, null, Now + endsIn, Paused: false, UseRequiresLimit: false);

    private IReadOnlyList<UsageAlert> EvaluateGrants(params LimitResetGrant[] grants) =>
        Evaluate(Snapshot(session: 10) with { LimitResets = new LimitResetStatus(true, grants) });

    [Fact]
    public void NewLimitResetsAreNotifiedOnceAlsoAcrossRestarts()
    {
        var grant = Grant("g1", TimeSpan.FromDays(5));

        var alert = Assert.IsType<LimitResetsAvailableAlert>(Assert.Single(EvaluateGrants(grant)));
        Assert.Equal([new LimitResetOffer(LimitResetKind.Weekly, 1, Now.AddDays(5))], alert.Offers);
        Assert.Equal(Now.AddDays(5), alert.ExpiresAt);
        Assert.Empty(EvaluateGrants(grant));
        Restart();
        Assert.Empty(EvaluateGrants(grant));
    }

    [Fact]
    public void AnUnusedLimitResetIsNotifiedOnceMoreWhenItIsAboutToEnd()
    {
        EvaluateGrants(Grant("g1", TimeSpan.FromDays(5)));

        var endingSoon = Grant("g1", TimeSpan.FromHours(20));
        Assert.Equal([new LimitResetExpiringAlert(endingSoon)], EvaluateGrants(endingSoon));
        Restart();
        Assert.Empty(EvaluateGrants(endingSoon));
    }

    [Fact]
    public void ALimitResetThatFirstShowsUpCloseToItsEndOnlyGetsTheFirstNotification()
    {
        var late = Grant("g2", TimeSpan.FromHours(3));

        Assert.IsType<LimitResetsAvailableAlert>(Assert.Single(EvaluateGrants(late)));
        Assert.Empty(EvaluateGrants(late));
    }

    [Fact]
    public void LimitResetsNoLongerListedAreForgotten()
    {
        EvaluateGrants(Grant("g1", TimeSpan.FromDays(5)));
        EvaluateGrants(Grant("g2", TimeSpan.FromDays(5)));

        Assert.Equal([new LimitResetNotice(LimitResetNoticeKind.Available, "g2")], _saved);
    }

    [Theory]
    [InlineData("available:g1")]
    [InlineData("expiring:a:b")]
    public void ALimitResetNoticeKeepsItsSavedForm(string saved) =>
        Assert.Equal(saved, LimitResetNotice.Parse(saved)?.ToString());

    [Fact]
    public void AnUnreadableLimitResetNoticeIsNone()
    {
        Assert.Null(LimitResetNotice.Parse("g1"));
        Assert.Null(LimitResetNotice.Parse("unknown:g1"));
        Assert.Null(LimitResetNotice.Parse("available:"));
    }
}
