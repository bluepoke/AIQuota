namespace AIQuota;

/// <summary>
/// The full-screen overview (#26): opened from the mini dashboard on the monitor it's on, with
/// the active account and every account monitored in the background (#18). While it's open the
/// mini dashboard is hidden; closing it brings the mini dashboard back unchanged.
/// </summary>
public sealed partial class UsageTrayContext
{
    private readonly OverviewSettings _overviewSettings = OverviewSettings.Load();
    private FullScreenOverview? _overview;

    /// <summary>When the poll timer next fetches the active account.</summary>
    private DateTimeOffset _nextPollAt;

    /// <summary>Opens the overview on the mini dashboard's monitor (or brings it to the front)
    /// and hides the mini dashboard until it's closed.</summary>
    private void ShowFullScreenOverview()
    {
        if (_overview is { IsDisposed: false })
        {
            _overview.Activate();
            return;
        }

        var screen = _miniDashboard is { Visible: true } dashboard ? Screen.FromControl(dashboard) : Screen.FromPoint(Cursor.Position);
        _miniDashboard?.HideDashboard();

        _overview = new FullScreenOverview(BuildOverviewState, RefreshAllAsync, OpenUsagePage, _overviewSettings, settings => settings.Save());
        // A closed modeless form disposes itself.
        _overview.FormClosed += (_, _) =>
        {
            _overview = null;
            if (_miniDashboardSettings.IsOpen)
                _miniDashboard?.ShowDashboard();
        };
        _overview.ShowOn(screen);
    }

    /// <summary>The active account and the other monitored ones, in the account list's order,
    /// each with its history, daily values and next fetch.</summary>
    private OverviewState BuildOverviewState()
    {
        var active = BuildActiveViewState();
        DateTimeOffset? nextActiveFetch = _active is null ? null : _backoffs.WaitingUntil(_active.Key, _nextPollAt) ?? _nextPollAt;
        var accounts = new List<OverviewAccount>
        {
            new(active, _history.Records, _history.DailyUsage, active.LoggedIn ? nextActiveFetch : null),
        };
        foreach (var other in active.Others)
        {
            var account = _accounts.FirstOrDefault(a => a.Key == other.AccountKey);
            var history = HistoryFor(account?.AccountId);
            DateTimeOffset? nextFetch = other.LoggedIn && other.AccountKey is { } key && _backgroundAccounts.TryGetValue(key, out var background)
                ? background.NextFetchAt
                : null;
            accounts.Add(new OverviewAccount(other, history.Records, history.DailyUsage, nextFetch));
        }
        return new OverviewState([.. accounts.OrderBy(a => a.State.AccountOrder)], GreyscaleActive);
    }

    /// <summary>The overview's Refresh: the active account, and every monitored account that's
    /// signed in, not being fetched and not waiting out a rate limit (#18).</summary>
    private async Task RefreshAllAsync()
    {
        var now = DateTimeOffset.Now;
        var fetches = new List<Task> { RefreshAsync() };
        foreach (var background in _backgroundAccounts.Values.ToList())
        {
            if (background.DeckOnly || !background.Account.HasToken || background.IsFetching)
                continue;
            if (_backoffs.WaitingUntil(background.Account.Key, now) is not null)
                continue;
            fetches.Add(FetchBackgroundAsync(background));
        }
        await Task.WhenAll(fetches);
    }
}
