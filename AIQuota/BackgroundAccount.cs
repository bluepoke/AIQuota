using AIQuota.Auth;
using AIQuota.History;

namespace AIQuota;

/// <summary>
/// A monitored account that isn't the active one (#18): polled on its own schedule by
/// <see cref="UsageTrayContext"/>, which also records its history and notifications. The
/// active account isn't one of these - it's fetched by the tray's own refresh.
/// </summary>
internal sealed class BackgroundAccount(SavedAccount account)
{
    public SavedAccount Account { get; } = account;

    /// <summary>Polled only because a Stream Dock key shows it (#25), not because it's
    /// monitored: not shown in the flyout, the mini dashboard or with a tray icon, and not
    /// notified about.</summary>
    public bool DeckOnly { get; set; }

    /// <summary>The last successfully fetched usage (kept through later errors).</summary>
    public UsageSnapshot? Snapshot { get; set; }

    /// <summary>Result of the last fetch; null before the first one.</summary>
    public UsageFetchStatus? Status { get; set; }

    /// <summary>See <see cref="UsageFetchResult.ErrorText"/>.</summary>
    public Func<string>? ErrorText { get; set; }

    public bool IsFetching { get; set; }

    public DateTimeOffset NextFetchAt { get; set; }

    public UsageForecast SessionForecast { get; set; } = UsageForecast.None;

    public UsageForecast WeeklyForecast { get; set; } = UsageForecast.None;
}
