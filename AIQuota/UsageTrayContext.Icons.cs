using AIQuota.Localization;

namespace AIQuota;

/// <summary>
/// The tray icons with their tooltips: one for the active account or, if the user wants it,
/// one per monitored account (#18).
/// </summary>
public sealed partial class UsageTrayContext
{
    private enum IconKind { Unavailable, Warning, Usage, Refreshing }

    /// <summary>Windows caps <see cref="NotifyIcon.Text"/> at 127 characters.</summary>
    private const int MaxTooltipLength = 127;

    private readonly ToolStripMenuItem _iconPerAccountItem;
    private bool _iconPerAccount = Preferences.IconPerAccount.IsEnabled;

    /// <summary>With one icon per account: which icon belongs to which account. <see
    /// cref="_notifyIcon"/> is bound to one of them (it's never disposed - the balloon
    /// fallback for notifications uses it); further icons are created as needed. An icon
    /// stays with its account when switching, so the icons don't swap places.</summary>
    private readonly Dictionary<string, NotifyIcon> _accountIcons = [];

    /// <summary>A left click on another account's icon switched to it in MouseDown.</summary>
    private bool _switchedByIconClick;

    /// <summary>Shown instead of the active account's tooltip while something else is going on
    /// (a login, an update); null otherwise.</summary>
    private string? _busyTooltip;

    /// <summary>The icon that shows the active account.</summary>
    private NotifyIcon ActiveNotifyIcon =>
        _active is not null && _accountIcons.TryGetValue(_active.Key, out var icon) ? icon : _notifyIcon;

    private void OnToggleIconPerAccount(object? sender, EventArgs e)
    {
        _iconPerAccount = !_iconPerAccount;
        Preferences.IconPerAccount.IsEnabled = _iconPerAccount;
        _iconPerAccountItem.Checked = _iconPerAccount;
        SyncAccountIcons();
    }

    /// <summary>With one icon per account, gives the active account and every monitored
    /// account an icon and removes the others; without, only <see cref="_notifyIcon"/> is
    /// shown, for the active account. Then redraws all icons.</summary>
    private void SyncAccountIcons()
    {
        var wanted = _iconPerAccount
            ? _accounts.Where(a => a.IsShown).ToList()
            : [];

        foreach (var (key, icon) in _accountIcons.Where(p => wanted.All(a => a.Key != p.Key)).ToList())
        {
            _accountIcons.Remove(key);
            if (icon != _notifyIcon)
                RemoveIcon(icon);
        }

        foreach (var account in wanted.Where(a => !_accountIcons.ContainsKey(a.Key)))
        {
            NotifyIcon icon;
            if (!_accountIcons.ContainsValue(_notifyIcon))
            {
                icon = _notifyIcon;
            }
            else
            {
                icon = new NotifyIcon
                {
                    Icon = TrayIconFactory.CreateUnavailableIcon(TrayPalette),
                    ContextMenuStrip = _notifyIcon.ContextMenuStrip,
                    Visible = true,
                };
                icon.MouseDown += OnNotifyIconMouseDown;
                icon.MouseClick += OnNotifyIconMouseClick;
            }
            _accountIcons[account.Key] = icon;
        }

        // Hidden only while all accounts that need an icon have one of their own.
        _notifyIcon.Visible = _accountIcons.Count == 0 || _accountIcons.ContainsValue(_notifyIcon);

        RenderIcons();
    }

    private static void RemoveIcon(NotifyIcon icon)
    {
        icon.Visible = false;
        icon.Icon?.Dispose();
        icon.Dispose();
    }

    private void DisposeIcons()
    {
        foreach (var icon in _accountIcons.Values.Where(i => i != _notifyIcon))
            RemoveIcon(icon);
        _accountIcons.Clear();
        RemoveIcon(_notifyIcon);
    }

    /// <summary>A left click on another account's icon switches to it first, so the flyout
    /// that opens shows that account. A right click doesn't switch: the menu always acts on
    /// the active account - otherwise an account picked in the menu would be switched back
    /// the next time the menu is opened from the same icon.</summary>
    private void OnNotifyIconMouseDown(object? sender, MouseEventArgs e)
    {
        if (e.Button != MouseButtons.Left || sender is not NotifyIcon icon || _accountIcons.Count == 0)
            return;
        var key = _accountIcons.FirstOrDefault(p => p.Value == icon).Key;
        if (key is null || key == _active?.Key || FindAccount(key) is not { } account)
            return;

        _switchedByIconClick = true;
        // Switches synchronously before its first await.
        _ = SwitchAccountAsync(account);
    }

    private void OnNotifyIconMouseClick(object? sender, MouseEventArgs e)
    {
        if (e.Button != MouseButtons.Left)
            return;
        // A click on another account's icon (#18) switched accounts in MouseDown: show that
        // account rather than closing the flyout of the previous one.
        if (_switchedByIconClick)
        {
            _switchedByIconClick = false;
            Flyout.Open(Cursor.Position);
            return;
        }
        Flyout.Toggle(Cursor.Position);
    }

    /// <summary>Redraws every icon, also when something they depend on changes independently of
    /// a fetch: update availability, a display setting, the theme or the palette.</summary>
    private void RenderIcons()
    {
        RenderIcon(_active);
        foreach (var account in _accounts.Where(a => a != _active))
            RenderIcon(account);
    }

    /// <summary>Draws an account's icon and sets its tooltip, if it has one. Without an <paramref
    /// name="account"/>: the icon of the app while nobody is logged in.</summary>
    private void RenderIcon(AccountState? account)
    {
        NotifyIcon notifyIcon;
        if (account is null || account == _active)
            notifyIcon = ActiveNotifyIcon;
        else if (_accountIcons.TryGetValue(account.Key, out var own) && own != ActiveNotifyIcon)
            notifyIcon = own;
        else
            return;

        var old = notifyIcon.Icon;
        notifyIcon.Icon = CreateIcon(account);
        old?.Dispose();
        notifyIcon.Text = FitTooltip(TooltipsOf(account));
    }

    /// <summary>What an account's icon and its Stream Dock key show: its bars, dimmed while a
    /// fetch is in flight, a warning after a failed fetch, or "?" while it needs a login or has
    /// no data yet.</summary>
    private static IconKind IconKindOf(AccountState? account) => account switch
    {
        null or { NeedsLogin: true } => IconKind.Unavailable,
        { IsFetching: true, Snapshot: not null } => IconKind.Refreshing,
        { HasError: true } => IconKind.Warning,
        { Snapshot: null } => IconKind.Unavailable,
        _ => IconKind.Usage,
    };

    private Icon CreateIcon(AccountState? account)
    {
        var kind = IconKindOf(account);
        if (kind == IconKind.Warning)
            return TrayIconFactory.CreateWarningIcon(TrayPalette, HasUpdate);
        if (kind == IconKind.Unavailable || account?.Snapshot is not { } usage)
            return TrayIconFactory.CreateUnavailableIcon(TrayPalette, HasUpdate);

        var now = DateTimeOffset.Now;
        var values = new TrayIconValues(usage.SessionPercent, usage.WeeklyPercent, usage.CreditPercent,
            ShownSessionRemaining(usage, now),
            usage.SessionNotStarted, ShownWeeklyPace(usage, now));
        return TrayIconFactory.CreateUsageIcon(TrayPalette, values, refreshing: kind == IconKind.Refreshing, HasUpdate);
    }

    /// <summary>What's left of the session, for the countdown (see <see
    /// cref="UsageSnapshot.SessionRemainingFraction"/>); null when it's turned off in the menu.</summary>
    private double? ShownSessionRemaining(UsageSnapshot usage, DateTimeOffset now) =>
        _showSessionRingItem.Checked ? usage.SessionRemainingFraction(now) : null;

    /// <summary>The weekly pace marker's position (see <see cref="UsageSnapshot.WeeklyPaceFraction"/>);
    /// null when the marker is turned off in the menu.</summary>
    private double? ShownWeeklyPace(UsageSnapshot usage, DateTimeOffset now) =>
        _showPaceMarkersItem.Checked ? usage.WeeklyPaceFraction(now) : null;

    /// <summary><see cref="ShownWeeklyPace"/> as a whole percentage, for the tooltip and menu.</summary>
    private int? ShownWeeklyPacePercent(UsageSnapshot usage, DateTimeOffset now) =>
        ShownWeeklyPace(usage, now) is { } pace ? (int)Math.Round(pace * 100) : null;

    /// <summary>The tooltip, followed by shorter variants for when everything together (plus the
    /// "update available" line) would exceed <see cref="MaxTooltipLength"/>: first the weekly
    /// pace is dropped, then the forecast - rather than cutting off the end.</summary>
    private string[] TooltipsOf(AccountState? account)
    {
        var active = account == _active;
        if (active && _busyTooltip is { } busy)
            return [busy];
        if (account is null)
            return [Strings.TooltipNotLoggedIn];
        if (account.NeedsLogin)
            return [active ? Strings.TooltipAuthExpired : account.Name + Strings.AccountLoginRequiredSuffix];
        if (account.HasError)
            return [active ? account.ErrorMessage : $"{account.Name} – {account.ErrorMessage}"];
        if (account.Snapshot is not { } usage)
            return [Strings.TooltipLoadingAccount(account.Name)];

        string Summary(int? pacePercent, bool withForecast) => Strings.TooltipSummary(
            usage.SessionPercent, usage.SessionResetsAt, usage.WeeklyPercent, usage.WeeklyResetsAt,
            usage.FetchedAt, usage.CreditPercent, pacePercent,
            withForecast ? account.SessionForecast.LimitIn : null,
            withForecast ? account.WeeklyForecast.LimitIn : null,
            title: MultipleAccounts ? account.Name : null);

        string[] summaries = [Summary(null, withForecast: true), Summary(null, withForecast: false)];
        return active
            ? [Summary(ShownWeeklyPacePercent(usage, DateTimeOffset.Now), withForecast: true), .. summaries]
            : summaries;
    }

    /// <summary>Sets or (with null) ends what the active account's tooltip says instead.</summary>
    private void SetBusyTooltip(string? text)
    {
        _busyTooltip = text;
        RenderIcon(_active);
    }

    /// <summary>The first candidate that fits in <see cref="MaxTooltipLength"/> together with
    /// the update line, else the last one, truncated.</summary>
    private string FitTooltip(IReadOnlyList<string> candidates)
    {
        var text = candidates.Select(WithUpdateLine).FirstOrDefault(t => t.Length <= MaxTooltipLength)
            ?? WithUpdateLine(candidates[^1]);
        return text.Length <= MaxTooltipLength ? text : text[..MaxTooltipLength];
    }

    private string WithUpdateLine(string text) =>
        _availableUpdate is { } update
            ? $"{text}\n{Strings.TooltipUpdateAvailable(update.Version)}"
            : text;
}
