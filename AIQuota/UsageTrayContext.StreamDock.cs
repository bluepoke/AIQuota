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
        if (_streamDockBridge is null || _accounts.All(a => a.Key != accountKey))
            return;
        _deckRequests[accountKey] = DateTimeOffset.Now;
        if (accountKey != _active?.Key && !_backgroundAccounts.ContainsKey(accountKey))
            SyncBackgroundAccounts();
    }

    /// <summary>Forgets accounts no key asked for within <see cref="DeckRequestTimeout"/>, and
    /// stops polling those that were polled only for the deck. Called on the background tick.</summary>
    private void ExpireDeckRequests()
    {
        var now = DateTimeOffset.Now;
        foreach (var key in _deckRequests.Where(p => now - p.Value >= DeckRequestTimeout).Select(p => p.Key).ToList())
            _deckRequests.Remove(key);
        if (_backgroundAccounts.Values.Any(b => b.DeckOnly && !_deckRequests.ContainsKey(b.Account.Key)))
            SyncBackgroundAccounts();
    }

    /// <summary>A short press on a key: refreshes its account - the active one through the
    /// tray's own refresh, another one right away in the background.</summary>
    private async Task RefreshDeckAccountAsync(string? accountKey)
    {
        if (accountKey is null || accountKey == _active?.Key)
        {
            await RefreshAsync();
            return;
        }

        OnDeckAccountRequested(accountKey);
        if (_backgroundAccounts.TryGetValue(accountKey, out var background) && !background.IsFetching && background.Account.HasToken)
            await FetchBackgroundAsync(background);
    }

    private void StopDeckRequests()
    {
        _deckRequests.Clear();
        SyncBackgroundAccounts();
    }

    /// <summary>Hands the bridge what the keys show now: the active account's snapshot, one
    /// per polled account and the account list. Called after everything that changes any of
    /// them - a new icon, a background fetch, the account list or a display setting.</summary>
    private void PublishDeckStatus()
    {
        var active = BuildDeckStatusSnapshot();
        var byAccount = new Dictionary<string, DeckStatusSnapshot>();
        if (_active is not null)
            byAccount[_active.Key] = active;
        foreach (var background in _backgroundAccounts.Values)
            byAccount[background.Account.Key] = BuildDeckStatusSnapshot(background);

        var accounts = _accounts
            .Select(a => new DeckAccount(a.Key, AccountMenuName(a), a.DisplayName ?? Strings.AccountUnnamed, a == _active))
            .ToList();
        DeckStatusHolder.Current = new DeckState(active, byAccount, accounts);
    }

    /// <summary>A background account's counterpart of <see cref="BuildDeckStatusSnapshot()"/>:
    /// the same state its own tray icon is drawn from (see <see cref="RenderBackgroundIcon"/>) -
    /// "?" while it needs a login or has no values yet, the warning after a failed fetch.</summary>
    private DeckStatusSnapshot BuildDeckStatusSnapshot(BackgroundAccount background)
    {
        if (!background.Account.HasToken || background.Snapshot is not { } snapshot)
            return DeckStatusHolder.LoggedOut with { Greyscale = GreyscaleActive };

        var paceOn = _showWeeklyPaceItem.Checked;
        return new DeckStatusSnapshot(
            LoggedIn: true,
            IsWarning: background.Status == UsageFetchStatus.NetworkError && !background.IsFetching,
            IsRefreshing: background.IsFetching,
            SessionPercent: snapshot.SessionPercent,
            WeeklyPercent: snapshot.WeeklyPercent,
            CreditPercent: CreditPercentOf(snapshot),
            SessionRemainingFraction: SessionRemainingFraction(snapshot),
            SessionNotStarted: snapshot.SessionResetsAt is null,
            ShowSessionRing: _showSessionRingItem.Checked,
            WeeklyPaceFraction: paceOn && snapshot.WeeklyResetsAt is { } weekReset
                ? UsageWindows.WeeklyPaceFraction(weekReset, DateTimeOffset.Now)
                : null,
            Greyscale: GreyscaleActive,
            SessionResetsAt: snapshot.SessionResetsAt,
            ShowSessionPace: paceOn,
            SessionProjectedPercent: background.SessionForecast.ProjectedPercent,
            WeeklyProjectedPercent: background.WeeklyForecast.ProjectedPercent);
    }
}
