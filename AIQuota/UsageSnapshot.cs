namespace AIQuota;

/// <summary>An account's usage as fetched at one moment.</summary>
public sealed record UsageSnapshot(
    int SessionPercent,
    int WeeklyPercent,
    DateTimeOffset? SessionResetsAt,
    DateTimeOffset? WeeklyResetsAt,
    DateTimeOffset FetchedAt,
    decimal? CreditUsed = null,
    decimal? CreditLimit = null,
    string? CreditCurrency = null,
    double? SessionUtilization = null,
    double? WeeklyUtilization = null,
    IReadOnlyList<UsageLimitInfo>? AdditionalLimits = null,
    // Null when the response had no (readable) limit reset status.
    LimitResetStatus? LimitResets = null)
{
    /// <summary>How much of the credit limit is used; null without one.</summary>
    public int? CreditPercent => this is { CreditUsed: { } used, CreditLimit: > 0 and { } limit }
        ? (int)Math.Round(Math.Clamp(used / limit * 100m, 0, 100))
        : null;

    /// <summary>No 5-hour session is running: the API omits the session's reset time when no
    /// message has been sent since the last one expired.</summary>
    public bool SessionNotStarted => SessionResetsAt is null;

    /// <summary>Fraction (0-1) of the session still left, for its countdown. Full before a
    /// session starts: all 5 hours are available the moment it does.</summary>
    public double SessionRemainingFraction(DateTimeOffset now) => 1.0 - (SessionPaceFraction(now) ?? 0.0);

    /// <summary>Elapsed fraction (0-1) of the session, i.e. where usage would be by now if its
    /// quota were spread evenly; null while no session is running.</summary>
    public double? SessionPaceFraction(DateTimeOffset now) =>
        SessionResetsAt is { } resetsAt ? UsageWindows.SessionPaceFraction(resetsAt, now) : null;

    /// <summary>Elapsed fraction (0-1) of the week, i.e. where usage would be by now if the
    /// weekly quota were spread evenly; null without a weekly reset time.</summary>
    public double? WeeklyPaceFraction(DateTimeOffset now) =>
        WeeklyResetsAt is { } resetsAt ? UsageWindows.WeeklyPaceFraction(resetsAt, now) : null;
}
