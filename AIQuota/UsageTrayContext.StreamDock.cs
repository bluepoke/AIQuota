using AIQuota.Localization;
using AIQuota.StreamDock;

namespace AIQuota;

/// <summary>
/// What the Stream Dock keys show (#25): the active account, as always, and any other saved
/// account a key is set to. An account a key asks for is kept up to date while the key keeps
/// asking - polled like a monitored background account (#18), but "deck only": it isn't shown
/// in the flyout, the mini dashboard or with a tray icon, and isn't notified about, since the
/// user didn't turn on monitoring for it.
/// </summary>
public sealed partial class UsageTrayContext
{
    /// <summary>An account a key asked for stays polled this long after its last request -
    /// the plugin asks every 4 seconds while the key is visible.</summary>
    private static readonly TimeSpan DeckRequestTimeout = TimeSpan.FromMinutes(1);

    /// <summary>When a key last asked for each account, by <see cref="Auth.SavedAccount.Key"/>.</summary>
    private readonly Dictionary<string, DateTimeOffset> _deckRequests = [];

    /// <summary>Whether a key asked for <paramref name="accountKey"/> recently.</summary>
    private bool IsDeckRequested(string accountKey) =>
        _deckRequests.TryGetValue(accountKey, out var at) && DateTimeOffset.Now - at < DeckRequestTimeout;

    /// <summary>A key asked for an account (from <see cref="StreamDockBridge"/>, on the UI
    /// thread). An account that isn't active and isn't polled yet starts being polled.</summary>
    private void OnDeckAccountRequested(string accountKey)
    {
        if (_streamDockBridge is null || FindAccount(accountKey) is not { } account)
            return;
        _deckRequests[accountKey] = DateTimeOffset.Now;
        if (account.Role == AccountRole.Idle)
            SyncAccounts();
    }

    /// <summary>Forgets accounts no key asked for within <see cref="DeckRequestTimeout"/>, and
    /// stops polling those that were polled only for the deck. Called on the background tick.</summary>
    private void ExpireDeckRequests()
    {
        var now = DateTimeOffset.Now;
        foreach (var key in _deckRequests.Where(p => now - p.Value >= DeckRequestTimeout).Select(p => p.Key).ToList())
            _deckRequests.Remove(key);
        if (_accounts.Any(a => a.Role == AccountRole.DeckOnly && !_deckRequests.ContainsKey(a.Key)))
            SyncAccounts();
    }

    /// <summary>A short press on a key: refreshes its account, without one the active one.</summary>
    private async Task RefreshDeckAccountAsync(string? accountKey)
    {
        if (accountKey is null || accountKey == _active?.Key)
        {
            await RefreshAsync();
            return;
        }

        OnDeckAccountRequested(accountKey);
        if (FindAccount(accountKey) is { Role: not AccountRole.Idle, Account.HasToken: true } account)
            await FetchAsync(account);
    }

    private void StopDeckRequests()
    {
        _deckRequests.Clear();
        SyncAccounts();
    }

    /// <summary>Hands the bridge what the keys show now: the active account's snapshot, one
    /// per polled account and the account list. Called after everything that changes any of
    /// them - a fetch, the account list or a display setting.</summary>
    private void PublishDeckStatus()
    {
        var byAccount = _accounts
            .Where(a => a.Role != AccountRole.Idle)
            .ToDictionary(a => a.Key, BuildDeckStatusSnapshot);
        var accounts = _accounts
            .Select(a => new DeckAccount(a.Key, AccountMenuName(a.Account), a.Name, a == _active))
            .ToList();
        DeckStatusHolder.Current = new DeckState(BuildDeckStatusSnapshot(_active), byAccount, accounts);
    }

    /// <summary>What an account's keys show - the same as its tray icon (see <see
    /// cref="IconKindOf"/>), in particular "?" while it needs a login or has no values yet.</summary>
    private DeckStatusSnapshot BuildDeckStatusSnapshot(AccountState? account)
    {
        var kind = IconKindOf(account);
        if (account is null || kind == IconKind.Unavailable)
            return DeckStatusHolder.LoggedOut with { Greyscale = GreyscaleActive };

        // None if the first fetch failed.
        var usage = account.Snapshot;
        var now = DateTimeOffset.Now;
        return new DeckStatusSnapshot(
            LoggedIn: true,
            IsWarning: kind == IconKind.Warning,
            IsRefreshing: kind == IconKind.Refreshing,
            SessionPercent: usage?.SessionPercent ?? 0,
            WeeklyPercent: usage?.WeeklyPercent ?? 0,
            CreditPercent: usage?.CreditPercent,
            SessionRemainingFraction: usage?.SessionRemainingFraction(now),
            SessionNotStarted: usage is { SessionNotStarted: true },
            ShowSessionRing: _showSessionRingItem.Checked,
            WeeklyPaceFraction: usage is null ? null : ShownWeeklyPace(usage, now),
            Greyscale: GreyscaleActive,
            SessionResetsAt: usage?.SessionResetsAt,
            ShowSessionPace: _showPaceMarkersItem.Checked,
            SessionProjectedPercent: account.SessionForecast.ProjectedPercent,
            WeeklyProjectedPercent: account.WeeklyForecast.ProjectedPercent);
    }
}
