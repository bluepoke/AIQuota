using AIQuota.Auth;
using AIQuota.History;
using AIQuota.Localization;

namespace AIQuota;

/// <summary>What a saved account is used for at the moment, i.e. whether it's polled and where
/// it's shown.</summary>
internal enum AccountRole
{
    /// <summary>Only in the account list: not polled.</summary>
    Idle,

    /// <summary>The one the menu acts on, and the flyout and the single tray icon show.</summary>
    Active,

    /// <summary>Monitored in the background by the user's choice (#18): shown next to the
    /// active one, and notified about.</summary>
    Monitored,

    /// <summary>Polled only because a Stream Dock key shows it (#25): not shown in the flyout,
    /// the mini dashboard or with a tray icon, and not notified about.</summary>
    DeckOnly,
}

/// <summary>
/// A saved account and everything the app knows about it at runtime - the same for the active
/// account and all others, so fetching and showing an account doesn't depend on which one is
/// active. Kept as long as the account is saved: switching accounts changes the <see
/// cref="Role"/>s, and shows the new active account's last known usage.
/// </summary>
internal sealed class AccountState(SavedAccount account)
{
    public SavedAccount Account { get; } = account;

    /// <summary>See <see cref="SavedAccount.Key"/>.</summary>
    public string Key => Account.Key;

    /// <summary>The account's short name or label.</summary>
    public string Name => Account.DisplayName ?? Strings.AccountUnnamed;

    public AccountRole Role { get; set; }

    /// <summary>It has a place in the windows (and an icon, with one per account), and is
    /// notified about.</summary>
    public bool IsShown => Role is AccountRole.Active or AccountRole.Monitored;

    /// <summary>Fetched whenever <see cref="NextFetchAt"/> is reached; the active account has
    /// the poll timer instead.</summary>
    public bool IsPolledInBackground => Role is AccountRole.Monitored or AccountRole.DeckOnly;

    /// <summary>The last known usage (kept through later errors): fetched, or - before the
    /// first fetch of this run - from the history.</summary>
    public UsageSnapshot? Snapshot { get; set; }

    /// <summary>Whether <see cref="Snapshot"/> was fetched this run rather than read from the
    /// history.</summary>
    public bool FetchedThisRun { get; set; }

    /// <summary>Result of the last fetch; null before the first one.</summary>
    public UsageFetchStatus? Status { get; set; }

    /// <summary>See <see cref="UsageFetchResult.ErrorText"/>.</summary>
    public Func<string>? ErrorText { get; set; }

    public bool IsFetching { get; set; }

    /// <summary>When it's fetched next, while <see cref="IsPolledInBackground"/>.</summary>
    public DateTimeOffset NextFetchAt { get; set; }

    public UsageForecast SessionForecast { get; set; } = UsageForecast.None;

    public UsageForecast WeeklyForecast { get; set; } = UsageForecast.None;

    /// <summary>Which notifications it calls for, and which have been shown.</summary>
    public UsageAlerts Alerts { get; } = new(
        () => AccountStore.LoadNotifiedLimitResets(account.Key),
        notified => AccountStore.SaveNotifiedLimitResets(account.Key, notified));

    /// <summary>Whether its profile (label, ID) has been fetched this run.</summary>
    public bool ProfileResolved { get; set; }

    /// <summary>It has no (valid) token any more: it stays in the account list, but can't be
    /// fetched until the user logs in again.</summary>
    public bool NeedsLogin => !Account.HasToken || Status is UsageFetchStatus.NotLoggedIn or UsageFetchStatus.AuthExpired;

    /// <summary>The last fetch failed; <see cref="Snapshot"/> is the usage from before.</summary>
    public bool HasError => Status == UsageFetchStatus.NetworkError;

    /// <summary>"Error fetching data (…)", while <see cref="HasError"/>.</summary>
    public string ErrorMessage => Strings.FetchError(ErrorText?.Invoke() ?? "");
}
