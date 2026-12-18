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
    LimitResetStatus? LimitResets = null);
