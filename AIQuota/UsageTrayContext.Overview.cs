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
        // Without any account: one tile that says nobody is logged in.
        var accounts = _accounts.Where(a => a.Role is AccountRole.Active or AccountRole.Monitored).DefaultIfEmpty(_active)
            .Select(a => new OverviewAccount(BuildViewState(a), HistoryOf(a).Records, HistoryOf(a).DailyUsage, NextFetchOf(a)));
        return new OverviewState([.. accounts], GreyscaleActive);
    }

    private DateTimeOffset? NextFetchOf(AccountState? account)
    {
        if (account is null or { NeedsLogin: true })
            return null;
        return account == _active
            ? _backoffs.WaitingUntil(account.Key, _nextPollAt) ?? _nextPollAt
            : account.NextFetchAt;
    }
}
