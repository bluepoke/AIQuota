using AIQuota.History;

namespace AIQuota;

/// <summary>A usage notification, without its text (see <see
/// cref="Localization.Strings.NotificationText"/>).</summary>
/// <param name="ExpiresAt">When the notification is out of date (the window resets) and may be
/// removed from the notification center; null keeps it.</param>
internal abstract record UsageAlert(DateTimeOffset? ExpiresAt);

/// <summary>The 5-hour session crossed the warning threshold.</summary>
internal sealed record SessionUsageAlert(int Percent, DateTimeOffset? ResetsAt) : UsageAlert(ResetsAt);

/// <summary>The weekly usage crossed the warning threshold.</summary>
internal sealed record WeeklyUsageAlert(int Percent, DateTimeOffset? ResetsAt) : UsageAlert(ResetsAt);

/// <summary>An additional limit (e.g. a model's weekly limit) crossed the warning threshold.</summary>
internal sealed record LimitUsageAlert(UsageLimitInfo Limit) : UsageAlert(Limit.ResetsAt);

/// <summary>At the current rate, the session is about to hit its limit.</summary>
internal sealed record SessionForecastAlert(TimeSpan LimitIn, DateTimeOffset? ResetsAt) : UsageAlert(ResetsAt);

/// <summary>The account was offered new limit resets (#21): all that are available.</summary>
internal sealed record LimitResetsAvailableAlert(IReadOnlyList<LimitResetOffer> Offers) : UsageAlert(Offers.Min(o => o.FirstEndsAt));

/// <summary>An unused limit reset ends soon (#21).</summary>
internal sealed record LimitResetExpiringAlert(LimitResetGrant Grant) : UsageAlert(Grant.EndsAt);

/// <summary>Which of a limit reset's two notifications (#21).</summary>
internal enum LimitResetNoticeKind
{
    Available,
    Expiring,
}

/// <summary>A limit reset notification that has been shown. Saved as text, e.g.
/// "available:&lt;grant id&gt;".</summary>
internal readonly record struct LimitResetNotice(LimitResetNoticeKind Kind, string GrantId)
{
    private const string AvailablePrefix = "available:";
    private const string ExpiringPrefix = "expiring:";

    public override string ToString() => (Kind == LimitResetNoticeKind.Expiring ? ExpiringPrefix : AvailablePrefix) + GrantId;

    /// <summary>The notice saved as <paramref name="text"/>; null if it isn't one.</summary>
    public static LimitResetNotice? Parse(string text)
    {
        foreach (var (prefix, kind) in new[] { (AvailablePrefix, LimitResetNoticeKind.Available), (ExpiringPrefix, LimitResetNoticeKind.Expiring) })
        {
            if (text.StartsWith(prefix, StringComparison.Ordinal) && text.Length > prefix.Length)
                return new LimitResetNotice(kind, text[prefix.Length..]);
        }
        return null;
    }
}

/// <summary>
/// Which notifications a fetch of one account calls for (#10, #15, #21): a threshold once
/// until usage drops below it or the window resets, a session forecast once until it's
/// comfortably far away again, and each limit reset grant once when it appears and once when
/// its unused resets are about to end. The counterpart of the Android app's
/// <c>UsageAlerts</c>.
/// </summary>
/// <param name="loadNotified">The limit reset notifications already shown for the account, from
/// where <paramref name="saveNotified"/> keeps them - since unlike a threshold an offer stays
/// the same across restarts. Only asked for when the account has a limit reset status.</param>
internal sealed class UsageAlerts(Func<IEnumerable<LimitResetNotice>> loadNotified, Action<IReadOnlyCollection<LimitResetNotice>> saveNotified)
{
    private const int WarnThresholdPercent = 90;

    /// <summary>Warn once when the session is forecast to hit its limit within this time...</summary>
    private static readonly TimeSpan ForecastWarnWithin = TimeSpan.FromMinutes(30);

    /// <summary>...and only warn again after the forecast has gone back above this (or away),
    /// so a forecast hovering around 30 minutes doesn't warn on every poll.</summary>
    private static readonly TimeSpan ForecastRearmAbove = TimeSpan.FromMinutes(45);

    /// <summary>Notify once that an unused limit reset ends within this time (#21).</summary>
    private static readonly TimeSpan LimitResetExpiryWarnWithin = TimeSpan.FromHours(24);

    private const string SessionWindow = "session";
    private const string WeekWindow = "week";

    private static string LimitWindow(UsageLimitInfo limit) => "limit:" + limit.Key;

    private readonly ThresholdWarnings _thresholds = new(WarnThresholdPercent);
    private bool _sessionForecastShown;
    private HashSet<LimitResetNotice>? _notifiedLimitResets;

    /// <summary>The notifications to show for a just fetched <paramref name="snapshot"/>, which
    /// from now on count as shown.</summary>
    public IReadOnlyList<UsageAlert> Evaluate(UsageSnapshot snapshot, UsageForecast sessionForecast, DateTimeOffset now)
    {
        var alerts = new List<UsageAlert>();
        if (_thresholds.ShouldWarn(SessionWindow, snapshot.SessionPercent, snapshot.SessionResetsAt, now))
            alerts.Add(new SessionUsageAlert(snapshot.SessionPercent, snapshot.SessionResetsAt));
        if (_thresholds.ShouldWarn(WeekWindow, snapshot.WeeklyPercent, snapshot.WeeklyResetsAt, now))
            alerts.Add(new WeeklyUsageAlert(snapshot.WeeklyPercent, snapshot.WeeklyResetsAt));

        var limits = snapshot.AdditionalLimits ?? [];
        _thresholds.KeepOnly([SessionWindow, WeekWindow, .. limits.Select(LimitWindow)]);
        foreach (var limit in limits)
        {
            if (_thresholds.ShouldWarn(LimitWindow(limit), limit.RoundedPercent, limit.ResetsAt, now))
                alerts.Add(new LimitUsageAlert(limit));
        }

        if (sessionForecast.LimitIn is { } limitIn && limitIn <= ForecastWarnWithin)
        {
            if (!_sessionForecastShown)
                alerts.Add(new SessionForecastAlert(limitIn, snapshot.SessionResetsAt));
            _sessionForecastShown = true;
        }
        else if (sessionForecast.LimitIn is not { } later || later > ForecastRearmAbove)
        {
            // No forecast any more (idle, reset first, new session) or comfortably far away.
            _sessionForecastShown = false;
        }

        if (snapshot.LimitResets is { } resets)
            AddLimitResets(alerts, resets, now);
        return alerts;
    }

    /// <summary>One notification when grants with resets appear (listing all available resets),
    /// and one per grant when its unused resets end within <see
    /// cref="LimitResetExpiryWarnWithin"/>. A grant that first shows up already close to its end
    /// only gets the first one - it says when the resets end.</summary>
    private void AddLimitResets(List<UsageAlert> alerts, LimitResetStatus resets, DateTimeOffset now)
    {
        var notified = _notifiedLimitResets ??= [.. loadNotified()];

        // Forget grants the response no longer lists, so the stored set doesn't grow forever.
        var known = resets.Grants.Select(g => g.Id).ToHashSet();
        var changed = notified.RemoveWhere(n => !known.Contains(n.GrantId)) > 0;

        bool Add(LimitResetNoticeKind kind, LimitResetGrant grant) => notified.Add(new LimitResetNotice(kind, grant.Id));
        bool EndsSoon(LimitResetGrant grant) => grant.EndsAt is { } end && end - now <= LimitResetExpiryWarnWithin;

        var available = resets.AvailableGrants(now).ToList();
        var fresh = available.Where(g => Add(LimitResetNoticeKind.Available, g)).ToList();
        if (fresh.Count > 0)
        {
            alerts.Add(new LimitResetsAvailableAlert(resets.Offers(now)));
            foreach (var grant in fresh.Where(EndsSoon))
                Add(LimitResetNoticeKind.Expiring, grant);
            changed = true;
        }

        foreach (var grant in available.Where(EndsSoon))
        {
            if (!Add(LimitResetNoticeKind.Expiring, grant))
                continue;
            alerts.Add(new LimitResetExpiringAlert(grant));
            changed = true;
        }

        if (changed)
            saveNotified(notified);
    }
}
