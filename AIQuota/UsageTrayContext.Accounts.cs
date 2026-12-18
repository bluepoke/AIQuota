using AIQuota.Auth;
using AIQuota.History;
using AIQuota.Localization;

namespace AIQuota;

/// <summary>
/// The saved accounts (#13): logging in, switching between them, and fetching their usage.
/// There's one <see cref="AccountState"/> per account and one way to fetch it, whether it's the
/// active one - fetched by the poll timer - or one polled in the background (#18), on its own
/// schedule. Each fetch is recorded in its account's history and shown and notified about
/// wherever its account appears.
/// </summary>
public sealed partial class UsageTrayContext
{
    private static readonly TimeSpan PollInterval = TimeSpan.FromMinutes(5);

    /// <summary>The poll timer ticks a moment before the poll interval is over for a fetch
    /// it started, so a wait that ends this soon counts as over.</summary>
    private static readonly TimeSpan BackoffSlack = TimeSpan.FromSeconds(30);

    /// <summary>How often due background fetches are looked for; each account itself is
    /// fetched every <see cref="PollInterval"/>.</summary>
    private static readonly TimeSpan BackgroundTick = TimeSpan.FromSeconds(15);

    /// <summary>First fetches of newly monitored accounts are this far apart, so they don't
    /// all go out at once - and stay spread out, since each continues on its own interval.</summary>
    private static readonly TimeSpan BackgroundStagger = TimeSpan.FromSeconds(30);

    /// <summary>The saved accounts, oldest first.</summary>
    private readonly List<AccountState> _accounts;

    /// <summary>The one that's shown in the menu, tooltip, flyout and heatmap. Other accounts
    /// are only fetched if they're monitored in the background (#18) or shown on a Stream Dock
    /// key (#25). Null while no account is saved.</summary>
    private AccountState? _active;

    /// <summary>Accounts waiting after a 429.</summary>
    private readonly RateLimitBackoffs _backoffs = new(PollInterval);

    /// <summary>One history per account ID, so an account's file is only ever written by one
    /// instance; accounts without a known ID use <see cref="_noHistory"/>, which records
    /// nothing.</summary>
    private readonly Dictionary<string, JsonlUsageHistory> _histories = [];
    private readonly JsonlUsageHistory _noHistory = new();

    /// <summary>Fetches the active account.</summary>
    private readonly System.Windows.Forms.Timer _timer;

    /// <summary>Fetches the accounts polled in the background that are due.</summary>
    private readonly System.Windows.Forms.Timer _backgroundTimer;

    /// <summary>When the poll timer next fetches the active account.</summary>
    private DateTimeOffset _nextPollAt;

    private bool _loginInProgress;

    /// <summary>With more than one account, the account's name is shown in the tooltip,
    /// notifications and the mini dashboard, and the flyout offers switching.</summary>
    private bool MultipleAccounts => _accounts.Count > 1;

    private AccountState? FindAccount(string? accountKey) => _accounts.FirstOrDefault(a => a.Key == accountKey);

    private JsonlUsageHistory HistoryOf(AccountState? account)
    {
        if (account?.Account.AccountId is not { } accountId)
            return _noHistory;
        if (!_histories.TryGetValue(accountId, out var history))
        {
            history = new JsonlUsageHistory();
            history.SetAccount(accountId);
            _histories[accountId] = history;
        }
        return history;
    }

    // ---------------------------------------------------------------- login

    private enum LoginLaunch { Browser, CopyLink, Cancel }

    /// <summary>
    /// Signs in through the browser and stores the token with the matching saved account:
    /// the one with the same account ID if it's already in the list (then just its token is
    /// renewed), else <paramref name="target"/> (a new login for an account whose sign-in
    /// expired), else a new account. That account then becomes the active one.
    /// </summary>
    /// <param name="target">The account to log in again; null for the first login or
    /// "Add account…".</param>
    private async Task LoginAsync(AccountState? target)
    {
        if (_loginInProgress)
            return;

        // With another account saved, the browser may still be signed in to claude.ai with
        // that one - and its session decides which account signs in - so say how to pick.
        var otherAccounts = _accounts.Count(a => a != target);
        var launch = otherAccounts == 0 ? LoginLaunch.Browser
            : AskHowToOpenLogin(target is null ? Strings.AddAccountHeading : Strings.LoginAgainHeading(target.Name));
        if (launch == LoginLaunch.Cancel)
            return;

        _loginInProgress = true;
        UpdateLoginMenuState();
        SetBusyTooltip(launch == LoginLaunch.CopyLink ? Strings.TooltipWaitingForLoginLink : Strings.TooltipLoggingIn);
        var succeeded = false;
        try
        {
            Action<string>? open = launch == LoginLaunch.CopyLink ? url => Clipboard.SetText(url) : null;
            var tokens = await _oauth.LoginAsync(open, CancellationToken.None);
            var info = await _usageApi.FetchAccountWithTokenAsync(tokens.AccessToken, CancellationToken.None);

            var account = PickAccountForLogin(target, info, out var message);
            TokenStore.Save(account.Key, tokens);
            if (info is not null)
            {
                account.ProfileResolved = true;
                account = ApplyAccountInfo(account, info);
            }

            _busyTooltip = null;
            ActivateAccount(account);
            succeeded = true;

            if (message is not null)
                MessageBox.Show(message, Strings.AppTitle, MessageBoxButtons.OK, MessageBoxIcon.Information);
        }
        catch (Exception ex)
        {
            SetBusyTooltip(null);
            MessageBox.Show(Strings.LoginFailed(ex.Message), Strings.AppTitle,
                MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
        finally
        {
            _loginInProgress = false;
            UpdateLoginMenuState();
        }

        if (succeeded)
            await RefreshAsync();
    }

    /// <summary>Asks how to open the sign-in page while another account is saved: in the
    /// browser (signs in whichever account is signed in on claude.ai there), or copy the link
    /// for a private window.</summary>
    private static LoginLaunch AskHowToOpenLogin(string heading)
    {
        var openButton = new TaskDialogButton(Strings.AddAccountOpenBrowser);
        var copyButton = new TaskDialogButton(Strings.AddAccountCopyLink);
        var page = new TaskDialogPage
        {
            Caption = Strings.AppTitle,
            Heading = heading,
            Text = Strings.AddAccountText,
            Icon = TaskDialogIcon.Information,
            Buttons = { openButton, copyButton, TaskDialogButton.Cancel },
            DefaultButton = openButton,
        };
        var result = TaskDialog.ShowDialog(page, TaskDialogStartupLocation.CenterScreen);
        return result == openButton ? LoginLaunch.Browser
            : result == copyButton ? LoginLaunch.CopyLink
            : LoginLaunch.Cancel;
    }

    /// <summary>Which saved account a fresh login belongs to (see <see cref="LoginAsync"/>),
    /// creating a new one if needed; <paramref name="message"/> tells the user when it isn't
    /// the one they presumably meant.</summary>
    private AccountState PickAccountForLogin(AccountState? target, AccountInfo? info, out string? message)
    {
        message = null;
        var signedInName = info?.DisplayLabel ?? Strings.AccountUnnamed;
        if (info?.Id is { } id && _accounts.FirstOrDefault(a => a.Account.AccountId == id) is { } existing)
        {
            var existingName = existing.Account.DisplayName ?? signedInName;
            if (target is null)
                message = Strings.LoginAccountAlreadyAdded(existingName);
            else if (existing != target)
                message = Strings.LoginDifferentExistingAccount(existingName, target.Name);
            return existing;
        }

        // A new login for an expired account - unless it's provably a different account.
        if (target is not null && (target.Account.AccountId is null || info?.Id is null))
            return target;

        if (target is not null)
            message = Strings.LoginDifferentAccount(signedInName, target.Name);
        var created = new AccountState(AccountStore.Create());
        _accounts.Add(created);
        return created;
    }

    /// <summary>Stores a fetched profile with the account. If another saved account turns out
    /// to be the same Claude account (e.g. the migrated token, added again), the two are
    /// merged: the other one keeps this one's newer token. Returns the account that remains.</summary>
    private AccountState ApplyAccountInfo(AccountState account, AccountInfo info)
    {
        if (info.Id is { } id && _accounts.FirstOrDefault(a => a != account && a.Account.AccountId == id) is { } twin)
        {
            if (TokenStore.Load(account.Key) is { } tokens)
                TokenStore.Save(twin.Key, tokens);
            twin.Account.ShortName ??= account.Account.ShortName;
            twin.ProfileResolved = true;
            if (account == _active)
            {
                _active = twin;
                AccountStore.SaveActiveKey(twin.Key);
            }
            RemoveAccount(account);
            account = twin;
        }

        account.Account.AccountId = info.Id ?? account.Account.AccountId;
        account.Account.Label = info.DisplayLabel ?? account.Account.Label;
        AccountStore.Save(account.Account);

        UpdateAccountMenu();
        SyncAccounts();
        return account;
    }

    // ---------------------------------------------------------------- switching

    /// <summary>Makes <paramref name="account"/> the active one and shows its last known usage.
    /// The previous one continues in the background if it's monitored.</summary>
    private void ActivateAccount(AccountState? account)
    {
        _active = account;
        AccountStore.SaveActiveKey(account?.Key);
        if (account is not null)
            ShowLastKnownUsage(account);
        SyncAccounts();
        ShowActiveInMenu();
    }

    /// <summary>When an account starts to be shown: the usage fetched last this run, else its
    /// newest history record, marked by its time in the status line, until the next fetch
    /// replaces it. An earlier failure is forgotten, unless the account is still waiting after
    /// being rate limited.</summary>
    private void ShowLastKnownUsage(AccountState account)
    {
        var now = DateTimeOffset.Now;
        if (!account.FetchedThisRun)
            account.Snapshot = HistoryOf(account).Records is [.., var last] ? last.ToSnapshot(now) : null;

        if (_backoffs.WaitingUntil(account.Key, now) is not null)
        {
            var limited = UsageFetchResult.ForRateLimiting();
            (account.Status, account.ErrorText) = (limited.Status, limited.ErrorText);
        }
        else
        {
            (account.Status, account.ErrorText) = (account.FetchedThisRun ? UsageFetchStatus.Ok : null, null);
        }
        UpdateForecasts(account, now);
    }

    /// <summary>Makes the account the active one. It's only fetched right away if its values
    /// aren't recent - e.g. a monitored account fetched in the background a minute ago is
    /// just shown (#18).</summary>
    private async Task SwitchAccountAsync(AccountState account)
    {
        if (account == _active && !account.NeedsLogin)
            return;
        var fetchedRecently = FetchedRecently(account);
        if (account != _active)
            ActivateAccount(account);

        if (account.NeedsLogin)
            await LoginAsync(account);
        else if (!fetchedRecently)
            await RefreshUnlessWaitingAsync();
    }

    private async Task SwitchAccountByKeyAsync(string accountKey)
    {
        if (FindAccount(accountKey) is { } account)
            await SwitchAccountAsync(account);
    }

    /// <summary>Successfully fetched within the poll interval, and the last fetch didn't
    /// fail since.</summary>
    private bool FetchedRecently(AccountState account) =>
        !IsWaiting(account)
        && account is { FetchedThisRun: true, Status: UsageFetchStatus.Ok, Snapshot: { } usage }
        && DateTimeOffset.Now - usage.FetchedAt < PollInterval;

    private void OnRenameAccountClicked()
    {
        if (_active is not { Account: var account })
            return;
        if (!RenameAccountDialog.Ask(account.Label ?? Strings.AccountUnnamed, account.ShortName, out var shortName))
            return;

        account.ShortName = shortName;
        AccountStore.Save(account);
        ShowEverything();
    }

    /// <summary>Removes the active account (its token; the history stays) and switches to
    /// the next one that's signed in, else the next one, else "not logged in".</summary>
    private async Task RemoveActiveAccountAsync()
    {
        if (_active is not { } account)
            return;
        var answer = MessageBox.Show(Strings.ConfirmRemoveAccount(account.Name), Strings.AppTitle,
            MessageBoxButtons.YesNo, MessageBoxIcon.Question, MessageBoxDefaultButton.Button2);
        if (answer != DialogResult.Yes)
            return;

        RemoveAccount(account);
        ActivateAccount(_accounts.FirstOrDefault(a => a.Account.HasToken) ?? _accounts.FirstOrDefault());
        await RefreshUnlessWaitingAsync();
    }

    private void RemoveAccount(AccountState account)
    {
        AccountStore.Remove(account.Key);
        _accounts.Remove(account);
        _backoffs.Remove(account.Key);
        _miniDashboardSettings.RemoveAccount(account.Key);
        SyncAccounts();
    }

    /// <summary>Brings the accounts' roles in line with the account list, the monitor settings,
    /// the active account and the accounts Stream Dock keys ask for (#25) - after every change
    /// to any of them. An account newly polled in the background starts with its last known
    /// values and continues one interval after them, or is fetched within moments, a little
    /// after the previous new one.</summary>
    private void SyncAccounts()
    {
        var now = DateTimeOffset.Now;
        var nextFirstFetch = now + TimeSpan.FromSeconds(5);
        foreach (var account in _accounts)
        {
            var wasPolled = account.Role is AccountRole.Monitored or AccountRole.DeckOnly;
            account.Role = account == _active ? AccountRole.Active
                : account.Account.MonitorInBackground ? AccountRole.Monitored
                : IsDeckRequested(account.Key) ? AccountRole.DeckOnly
                : AccountRole.Idle;
            if (wasPolled || account.Role is not (AccountRole.Monitored or AccountRole.DeckOnly))
                continue;

            ShowLastKnownUsage(account);
            if (account is { FetchedThisRun: true, Snapshot: { } usage })
            {
                account.NextFetchAt = usage.FetchedAt + PollInterval;
            }
            else
            {
                account.NextFetchAt = nextFirstFetch;
                nextFirstFetch += BackgroundStagger;
            }
            // Rate limited before: the wait goes on.
            if (_backoffs.WaitingUntil(account.Key, now) is { } waitingUntil)
                account.NextFetchAt = waitingUntil;
        }

        SyncAccountIcons();
        UpdateViews();
        PublishDeckStatus();
    }

    /// <summary>"Monitor in background ›": one checkable entry per account.</summary>
    private ToolStripMenuItem CreateMonitorMenu()
    {
        var menu = new ToolStripMenuItem(Strings.MenuMonitorInBackground) { Enabled = MultipleAccounts };
        foreach (var account in _accounts.Select(a => a.Account))
        {
            var item = new ToolStripMenuItem(AccountMenuName(account)) { Checked = account.MonitorInBackground };
            item.Click += (_, _) =>
            {
                account.MonitorInBackground = !account.MonitorInBackground;
                AccountStore.Save(account);
                SyncAccounts();
            };
            menu.DropDownItems.Add(item);
        }
        menu.DropDownItems.Add(new ToolStripSeparator());
        menu.DropDownItems.Add(new ToolStripMenuItem(Strings.MonitorActiveNote) { Enabled = false });
        return menu;
    }

    // ---------------------------------------------------------------- fetching

    /// <summary>Whether the account has been rate limited and isn't to be fetched yet.</summary>
    private bool IsWaiting(AccountState? account) =>
        account is not null && _backoffs.WaitingUntil(account.Key, DateTimeOffset.Now + BackoffSlack) is not null;

    private async void OnPollTimerTick(object? sender, EventArgs e)
    {
        _nextPollAt = DateTimeOffset.Now + PollInterval;
        await RefreshUnlessWaitingAsync();
    }

    private void OnBackgroundTimerTick(object? sender, EventArgs e)
    {
        ExpireDeckRequests();
        var now = DateTimeOffset.Now;
        foreach (var account in _accounts.Where(a => a.Role is AccountRole.Monitored or AccountRole.DeckOnly).ToList())
        {
            if (account.Account.HasToken && now >= account.NextFetchAt && _backoffs.WaitingUntil(account.Key, now) is null)
                _ = FetchAsync(account);
        }
    }

    /// <summary>Fetches the active account.</summary>
    private Task RefreshAsync() => _active is { } account ? FetchAsync(account) : Task.CompletedTask;

    private Task RefreshUnlessWaitingAsync() => IsWaiting(_active) ? Task.CompletedTask : RefreshAsync();

    /// <summary>The active account, and every monitored account that's signed in and not waiting
    /// out a rate limit (#18).</summary>
    private Task RefreshAllAsync()
    {
        var now = DateTimeOffset.Now;
        var accounts = _accounts.Where(a => a.Role == AccountRole.Active
            || a.Role == AccountRole.Monitored && a.Account.HasToken && _backoffs.WaitingUntil(a.Key, now) is null);
        return Task.WhenAll(accounts.ToList().Select(FetchAsync));
    }

    /// <summary>Fetches an account's usage, records it in its history and shows and notifies
    /// about it - unless it's already being fetched. The result belongs to the account, whatever
    /// happens meanwhile: it may have become active or stopped being so. Only if it was removed
    /// is the result discarded.</summary>
    private async Task FetchAsync(AccountState account)
    {
        if (account.IsFetching)
            return;
        account.IsFetching = true;
        Redraw(account);
        // Not the same one any more if it turns out to be another saved account's twin.
        var remaining = account;
        try
        {
            var result = await _usageApi.FetchAsync(account.Key, CancellationToken.None);
            if (!_accounts.Contains(account))
                return;
            _backoffs.Record(account.Key, result.RateLimited, result.RetryAfter, DateTimeOffset.Now);

            // The profile is resolved before the result is applied, so the very first fetch
            // already lands in the right account's history and feeds the forecast.
            if (result.Status == UsageFetchStatus.Ok)
                remaining = await ResolveProfileAsync(account);
            if (_accounts.Contains(remaining))
                ApplyResult(remaining, result);
        }
        finally
        {
            account.IsFetching = false;
            if (remaining == _active)
                ShowActiveInMenu();
            Redraw(remaining);
        }
    }

    /// <summary>Fetches the account's label (shown in the menu and flyout) and ID (keys the
    /// usage history) once per run. On failure both stay as they were and the next successful
    /// usage fetch tries again; without an ID, fetches aren't recorded in the history. Returns
    /// the account that remains (see <see cref="ApplyAccountInfo"/>).</summary>
    private async Task<AccountState> ResolveProfileAsync(AccountState account)
    {
        if (account.ProfileResolved
            || await _usageApi.FetchAccountAsync(account.Key, CancellationToken.None) is not { } info
            || !_accounts.Contains(account))
            return account;

        account.ProfileResolved = true;
        return ApplyAccountInfo(account, info);
    }

    private void ApplyResult(AccountState account, UsageFetchResult result)
    {
        var now = DateTimeOffset.Now;
        account.Status = result.Status;
        account.ErrorText = result.ErrorText;
        account.NextFetchAt = _backoffs.WaitingUntil(account.Key, now) ?? now + PollInterval;

        switch (result.Status)
        {
            case UsageFetchStatus.Ok when result.Snapshot is { } usage:
                HistoryOf(account).Append(UsageHistoryRecord.FromSnapshot(usage));
                account.Snapshot = usage;
                account.FetchedThisRun = true;
                UpdateForecasts(account, now);
                if (account.Role is AccountRole.Active or AccountRole.Monitored)
                    Notify(account, usage, now);
                break;

            case UsageFetchStatus.AuthExpired:
                // Only this account needs a new login; it isn't fetched until it has a token.
                TokenStore.Clear(account.Key);
                break;
        }
    }

    /// <summary>Recomputes the session and week burn-rate forecasts from the account's history
    /// (which already includes its current usage). No session forecast while no session is
    /// running.</summary>
    private void UpdateForecasts(AccountState account, DateTimeOffset now)
    {
        (account.SessionForecast, account.WeeklyForecast) = (UsageForecast.None, UsageForecast.None);
        if (account.Snapshot is not { } usage)
            return;

        var records = HistoryOf(account).Records;
        if (!usage.SessionNotStarted)
        {
            account.SessionForecast = BurnRateForecaster.Forecast(
                records.Select(r => new UsagePoint(r.Time, r.Session, r.SessionResetsAt)),
                usage.SessionResetsAt, BurnRateForecaster.Session, now);
        }
        account.WeeklyForecast = BurnRateForecaster.Forecast(
            records.Select(r => new UsagePoint(r.Time, r.Week, r.WeekResetsAt)),
            usage.WeeklyResetsAt, BurnRateForecaster.Week, now);
    }

    /// <summary>Shows the notifications an account's just fetched usage calls for, with its name
    /// if there are several accounts.</summary>
    private void Notify(AccountState account, UsageSnapshot usage, DateTimeOffset now)
    {
        foreach (var alert in account.Alerts.Evaluate(usage, account.SessionForecast, now))
        {
            var text = Strings.NotificationText(alert, now);
            _notifier.ShowUsageAlert(alert, MultipleAccounts ? $"{account.Name}: {text}" : text, account.Key);
        }
    }

    // ---------------------------------------------------------------- showing

    /// <summary>Shows everything again that an account appears in, except the menu: its icon,
    /// the windows and the Stream Dock keys.</summary>
    private void Redraw(AccountState account)
    {
        RenderIcon(account);
        UpdateViews();
        PublishDeckStatus();
    }

    /// <summary><see cref="Redraw"/> for all accounts, when something changes that all of them
    /// are drawn with: a display setting, the theme or the palette.</summary>
    private void RedrawAll()
    {
        RenderIcons();
        UpdateViews();
        PublishDeckStatus();
    }

    /// <summary><see cref="RedrawAll"/> and the menu.</summary>
    private void ShowEverything()
    {
        ShowActiveInMenu();
        RedrawAll();
    }

    /// <summary>When the account's usage was fetched, or why there is none.</summary>
    private static string StatusTextOf(AccountState? account) => account switch
    {
        null => Strings.StatusPromptLogin,
        { NeedsLogin: true } => Strings.StatusPleaseReauth,
        { HasError: true } => account.ErrorMessage,
        { Snapshot: null } => Strings.FlyoutRefreshing,
        // In the background until the first fetch, which is due shortly.
        { Status: null, Role: not AccountRole.Active } => Strings.FlyoutRefreshing,
        { Snapshot: { } usage } => Strings.StatusUpdated(usage.FetchedAt),
    };

    /// <summary>An account for the flyout, the mini dashboard and the overview - the active one
    /// together with the other monitored ones, in the account list's order. Null: no account is
    /// saved.</summary>
    private AccountViewState BuildViewState(AccountState? account)
    {
        var active = account == _active;
        return new AccountViewState(
            LoggedIn: account is { NeedsLogin: false },
            AccountLabel: active ? account?.Account.DisplayName : account?.Name,
            StatusText: StatusTextOf(account),
            IsRefreshing: account is { IsFetching: true },
            Snapshot: account?.Snapshot,
            ShowPaceMarker: _showWeeklyPaceItem.Checked,
            SessionForecast: account?.SessionForecast ?? UsageForecast.None,
            WeeklyForecast: account?.WeeklyForecast ?? UsageForecast.None,
            History: HistoryOf(account).Records,
            Greyscale: GreyscaleActive,
            HasError: account is { HasError: true },
            AccountKey: account?.Key,
            CanSwitchAccount: MultipleAccounts,
            OtherAccounts: active ? [.. _accounts.Where(a => a.Role == AccountRole.Monitored).Select(BuildViewState)] : null,
            AccountOrder: account is null ? 0 : _accounts.IndexOf(account));
    }
}
