using AIQuota.Auth;
using AIQuota.History;
using AIQuota.Localization;
using AIQuota.Notifications;
using AIQuota.StreamDock;

namespace AIQuota;

/// <summary>
/// The tray app: its menu, windows and settings. The accounts and fetching their usage are in
/// <c>UsageTrayContext.Accounts.cs</c>, the tray icons in <c>UsageTrayContext.Icons.cs</c>.
/// </summary>
public sealed partial class UsageTrayContext : ApplicationContext
{
    /// <summary>Where "Open usage page" on a usage notification and a click on an available
    /// limit reset (#21) lead.</summary>
    private const string UsagePageUrl = "https://claude.ai/settings/usage";

    private static readonly TimeSpan NewVersionCheckInterval = TimeSpan.FromHours(6);

    private readonly OAuthClient _oauth = new();
    private readonly UsageApiClient _usageApi;

    private readonly NotifyIcon _notifyIcon;
    private readonly System.Windows.Forms.Timer _newVersionCheckTimer;
    /// <summary>"Logged in as …" with the account list, add, rename and remove (#13).</summary>
    private readonly ToolStripMenuItem _accountMenu;
    private readonly ToolStripMenuItem _sessionItem;
    private readonly ToolStripMenuItem _sessionForecastItem;
    private readonly ToolStripMenuItem _weeklyItem;
    private readonly ToolStripMenuItem _weeklyForecastItem;
    private readonly ToolStripMenuItem _creditsItem;
    private readonly ToolStripMenuItem _statusItem;
    private readonly ToolStripMenuItem _loginItem;
    private readonly ToolStripMenuItem _startupItem;
    private readonly ToolStripMenuItem _showSessionRingItem;
    private readonly ToolStripMenuItem _showPaceMarkersItem;
    private readonly ToolStripMenuItem _accessibilityModeItem;
    private readonly ToolStripMenuItem _streamDockItem;
    private readonly ToolStripMenuItem _checkForNewVersionItem;
    private readonly ToolStripMenuItem _removeNotificationRegistrationItem;
    private readonly ToolStripMenuItem _newVersionAvailableItem;
    private readonly ToolStripMenuItem _refreshItem;
    private readonly ToolStripMenuItem _miniDashboardItem;
    private readonly ToolStripMenuItem _exitItem;
    private readonly ToolStripMenuItem _languageMenu;
    private readonly ToolStripMenuItem _languageGermanItem;
    private readonly ToolStripMenuItem _languageEnglishItem;
    private readonly ToolStripMenuItem _versionItem;
    private readonly ToolStripMenuItem _githubItem;
    private readonly ToolStripMenuItem _settingsMenu;
    private readonly ToolStripMenuItem _aboutMenu;
    private readonly ToolStripMenuItem _historyMenu;
    private readonly ToolStripMenuItem _historyHeatmapItem;
    private readonly ToolStripMenuItem _historyExportItem;
    private readonly ToolStripMenuItem _historyExportDailyItem;
    private readonly ToolStripMenuItem _historyClearItem;

    private readonly SynchronizationContext _uiContext;
    private StreamDockBridge? _streamDockBridge;
    private UsageFlyout? _flyout;
    private MiniDashboard? _miniDashboard;
    private UsageHeatmap? _heatmap;
    private readonly MiniDashboardSettings _miniDashboardSettings = MiniDashboardSettings.Load();

    /// <summary>Context menu lines of the additional limits, rebuilt on every refresh.</summary>
    private readonly List<ToolStripMenuItem> _limitItems = [];
    private bool _newVersionCheckInProgress;
    private bool _updateInProgress;

    private NewVersionInfo? _availableUpdate;
    private readonly INotifier _notifier;

    /// <summary>The saved accessibility-mode choice; the mode is also on while Windows High
    /// Contrast is (see <see cref="GreyscaleActive"/>).</summary>
    private bool _accessibilityModeEnabled = Preferences.AccessibilityMode.IsEnabled;

    private bool HasUpdate => _availableUpdate is not null;

    /// <summary>Windows High Contrast is on, which turns the accessibility mode on regardless
    /// of the saved choice.</summary>
    private static bool AccessibilityModeForced => SystemInformation.HighContrast;

    /// <summary>Whether the tray icon, flyout and deck keys use the greyscale palette.</summary>
    private bool GreyscaleActive => _accessibilityModeEnabled || AccessibilityModeForced;

    /// <summary>The palette the tray icon is drawn with: standard or greyscale, for the
    /// current taskbar theme.</summary>
    private UsagePalette TrayPalette => UsagePalette.For(GreyscaleActive, SystemTheme.IsLightTaskbar());

    public UsageTrayContext()
    {
        // WinForms only installs its context when the first control is created, which hasn't
        // happened yet here - a plain SynchronizationContext would run posted work (Stream
        // Dock refreshes, toast clicks) on the thread pool instead of the UI thread.
        if (SynchronizationContext.Current is not WindowsFormsSynchronizationContext)
            SynchronizationContext.SetSynchronizationContext(new WindowsFormsSynchronizationContext());
        _uiContext = SynchronizationContext.Current!;
        _usageApi = new UsageApiClient(_oauth);

        AccountStore.MigrateLegacyToken();
        _accounts = [.. AccountStore.LoadAll().Select(a => new AccountState(a))];

        _accountMenu = new ToolStripMenuItem { Visible = false };
        // Rebuilt whenever it opens rather than on every change: a change can come from one of
        // its own items' Click, and that item must not be disposed while its handler runs.
        _accountMenu.DropDownOpening += (_, _) => RebuildAccountMenuItems();
        _sessionItem = new ToolStripMenuItem { Enabled = false };
        _sessionForecastItem = new ToolStripMenuItem { Enabled = false, Visible = false };
        _weeklyItem = new ToolStripMenuItem { Enabled = false };
        _weeklyForecastItem = new ToolStripMenuItem { Enabled = false, Visible = false };
        _creditsItem = new ToolStripMenuItem { Enabled = false, Visible = false };
        _statusItem = new ToolStripMenuItem { Enabled = false };
        _loginItem = new ToolStripMenuItem();
        // The first login, or a new one for the active account if its sign-in has expired.
        _loginItem.Click += async (_, _) => await LoginAsync(_active);
        _startupItem = new ToolStripMenuItem { CheckOnClick = false, Checked = StartupManager.IsEnabled() };
        _startupItem.Click += OnToggleStartup;
        _showSessionRingItem = new ToolStripMenuItem { CheckOnClick = false, Checked = Preferences.SessionRing.IsEnabled };
        _showSessionRingItem.Click += OnToggleSessionRing;
        _showPaceMarkersItem = new ToolStripMenuItem { CheckOnClick = false, Checked = Preferences.PaceMarkers.IsEnabled };
        _showPaceMarkersItem.Click += OnTogglePaceMarkers;
        _accessibilityModeItem = new ToolStripMenuItem { CheckOnClick = false };
        _accessibilityModeItem.Click += OnToggleAccessibilityMode;
        _iconPerAccountItem = new ToolStripMenuItem { CheckOnClick = false, Checked = _iconPerAccount };
        _iconPerAccountItem.Click += OnToggleIconPerAccount;
        _streamDockItem = new ToolStripMenuItem { CheckOnClick = false, Checked = Preferences.StreamDockBridge.IsEnabled };
        _streamDockItem.Click += OnToggleStreamDock;
        _checkForNewVersionItem = new ToolStripMenuItem { CheckOnClick = false, Checked = Preferences.CheckForNewVersion.IsEnabled };
        _checkForNewVersionItem.Click += OnToggleNewVersionCheck;
        // Only the zip build registers itself for notifications; the MSIX package's
        // registration goes away with the package.
        _removeNotificationRegistrationItem = new ToolStripMenuItem { Visible = !ToastNotifier.IsPackaged };
        _removeNotificationRegistrationItem.Click += OnRemoveNotificationRegistrationClicked;
        _newVersionAvailableItem = new ToolStripMenuItem { Visible = false };
        _newVersionAvailableItem.Click += (_, _) => OnNewVersionClicked();
        _refreshItem = new ToolStripMenuItem();
        _miniDashboardItem = new ToolStripMenuItem { CheckOnClick = false };
        _miniDashboardItem.Click += (_, _) =>
        {
            if (_miniDashboardItem.Checked)
                CloseMiniDashboard();
            else
                ShowMiniDashboard();
        };
        _refreshItem.Click += async (_, _) => await RefreshAsync();
        _exitItem = new ToolStripMenuItem();
        _exitItem.Click += (_, _) => ExitThread();

        _languageGermanItem = new ToolStripMenuItem(Strings.MenuLanguageGerman, null, (_, _) => Strings.SetLanguage(AppLanguage.German));
        _languageEnglishItem = new ToolStripMenuItem(Strings.MenuLanguageEnglish, null, (_, _) => Strings.SetLanguage(AppLanguage.English));
        _languageMenu = new ToolStripMenuItem();
        _languageMenu.DropDownItems.Add(_languageGermanItem);
        _languageMenu.DropDownItems.Add(_languageEnglishItem);

        _versionItem = new ToolStripMenuItem { Enabled = false };
        _githubItem = new ToolStripMenuItem();
        _githubItem.Click += (_, _) =>
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(AppInfo.RepositoryUrl) { UseShellExecute = true });

        _settingsMenu = new ToolStripMenuItem();
        _settingsMenu.DropDownItems.Add(_startupItem);
        _settingsMenu.DropDownItems.Add(_showSessionRingItem);
        _settingsMenu.DropDownItems.Add(_showPaceMarkersItem);
        _settingsMenu.DropDownItems.Add(_accessibilityModeItem);
        _settingsMenu.DropDownItems.Add(_iconPerAccountItem);
        _settingsMenu.DropDownItems.Add(_streamDockItem);
        _settingsMenu.DropDownItems.Add(_checkForNewVersionItem);
        _settingsMenu.DropDownItems.Add(_languageMenu);
        _settingsMenu.DropDownItems.Add(_removeNotificationRegistrationItem);

        _aboutMenu = new ToolStripMenuItem();
        _aboutMenu.DropDownItems.Add(_githubItem);
        _aboutMenu.DropDownItems.Add(_versionItem);

        _historyHeatmapItem = new ToolStripMenuItem();
        _historyHeatmapItem.Click += (_, _) => ShowHeatmap();
        _historyExportItem = new ToolStripMenuItem();
        _historyExportItem.Click += OnExportHistoryClicked;
        _historyExportDailyItem = new ToolStripMenuItem();
        _historyExportDailyItem.Click += OnExportDailyClicked;
        _historyClearItem = new ToolStripMenuItem();
        _historyClearItem.Click += OnClearHistoryClicked;
        _historyMenu = new ToolStripMenuItem();
        _historyMenu.DropDownItems.Add(_historyHeatmapItem);
        _historyMenu.DropDownItems.Add(new ToolStripSeparator());
        _historyMenu.DropDownItems.Add(_historyExportItem);
        _historyMenu.DropDownItems.Add(_historyExportDailyItem);
        _historyMenu.DropDownItems.Add(_historyClearItem);

        // Tooltips: only the limit reset lines (#21) have one.
        var menu = new ContextMenuStrip { ShowItemToolTips = true };
        // With the limit resets that are still available now: the last fetch may be a while
        // ago, e.g. while the PC is offline (#21).
        menu.Opening += (_, _) => ShowLimitMenuItems();
        menu.Items.Add(_accountMenu);
        menu.Items.Add(_sessionItem);
        menu.Items.Add(_sessionForecastItem);
        menu.Items.Add(_weeklyItem);
        menu.Items.Add(_weeklyForecastItem);
        menu.Items.Add(_creditsItem);
        menu.Items.Add(_statusItem);
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(_refreshItem);
        menu.Items.Add(_miniDashboardItem);
        menu.Items.Add(_loginItem);
        menu.Items.Add(_historyMenu);
        menu.Items.Add(_settingsMenu);
        menu.Items.Add(_aboutMenu);
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(_newVersionAvailableItem);
        menu.Items.Add(_exitItem);

        _notifyIcon = new NotifyIcon
        {
            Icon = TrayIconFactory.CreateUnavailableIcon(TrayPalette),
            ContextMenuStrip = menu,
            Visible = true,
        };
        // Left-click opens the flyout. A double-click no longer refreshes (the flyout's refresh
        // button and "Refresh now" do that): the flyout must open on the first click without
        // waiting to see whether a second one follows, and keeps open on the second.
        _notifyIcon.MouseDown += OnNotifyIconMouseDown;
        _notifyIcon.MouseClick += OnNotifyIconMouseClick;
        _notifier = ToastNotifier.Create(_notifyIcon, OnNotificationAction, _uiContext);

        _timer = new System.Windows.Forms.Timer { Interval = (int)PollInterval.TotalMilliseconds };
        _timer.Tick += OnPollTimerTick;
        _timer.Start();
        _nextPollAt = DateTimeOffset.Now + PollInterval;
        _backgroundTimer = new System.Windows.Forms.Timer { Interval = (int)BackgroundTick.TotalMilliseconds };
        _backgroundTimer.Tick += OnBackgroundTimerTick;
        _backgroundTimer.Start();

        _newVersionCheckTimer = new System.Windows.Forms.Timer { Interval = (int)NewVersionCheckInterval.TotalMilliseconds };
        _newVersionCheckTimer.Tick += async (_, _) => await CheckForNewVersionAsync();
        _newVersionCheckTimer.Start();

        Strings.LanguageChanged += () =>
        {
            ApplyStaticMenuTexts();
            ShowEverything();
        };

        Microsoft.Win32.SystemEvents.UserPreferenceChanged += OnSystemPreferenceChanged;

        ApplyStaticMenuTexts();
        var activeKey = AccountStore.LoadActiveKey();
        ActivateAccount(FindAccount(activeKey)
            ?? _accounts.FirstOrDefault(a => a.Account.HasToken)
            ?? _accounts.FirstOrDefault());
        if (_streamDockItem.Checked)
            StartStreamDockBridge();
        if (_miniDashboardSettings.IsOpen)
            ShowMiniDashboard();
        _ = RefreshAsync();
        _ = CheckForNewVersionAsync();
    }

    private void ApplyStaticMenuTexts()
    {
        _iconPerAccountItem.Text = Strings.MenuIconPerAccount;
        _startupItem.Text = Strings.MenuStartup;
        _showSessionRingItem.Text = Strings.MenuShowSessionRing;
        _showPaceMarkersItem.Text = Strings.MenuShowPaceMarkers;
        ApplyAccessibilityMenuState();
        _streamDockItem.Text = Strings.MenuEnableStreamDock;
        _checkForNewVersionItem.Text = Strings.MenuCheckForNewVersion;
        _removeNotificationRegistrationItem.Text = Strings.MenuRemoveNotificationRegistration;
        if (_availableUpdate is not null)
            _newVersionAvailableItem.Text = Strings.MenuNewVersionAvailable(_availableUpdate.Version);
        _refreshItem.Text = Strings.MenuRefresh;
        _miniDashboardItem.Text = Strings.MenuMiniDashboard;
        _exitItem.Text = Strings.MenuExit;
        _languageMenu.Text = Strings.MenuLanguage;
        _languageGermanItem.Checked = Strings.Current == AppLanguage.German;
        _languageEnglishItem.Checked = Strings.Current == AppLanguage.English;
        _versionItem.Text = Strings.VersionLabel(AppInfo.Version);
        _githubItem.Text = Strings.MenuGitHub;
        _settingsMenu.Text = Strings.MenuSettings;
        _aboutMenu.Text = Strings.MenuAbout;
        _historyMenu.Text = Strings.MenuHistory;
        _historyHeatmapItem.Text = Strings.MenuHistoryHeatmap;
        _historyExportItem.Text = Strings.MenuHistoryExport;
        _historyExportDailyItem.Text = Strings.MenuHistoryExportDaily;
        _historyClearItem.Text = Strings.MenuHistoryClear;
    }

    // ---------------------------------------------------------------- menu

    /// <summary>The "Logged in as …" entry; its submenu is rebuilt when it opens.</summary>
    private void UpdateAccountMenu()
    {
        _accountMenu.Visible = _active is not null;
        if (_active is not null)
            _accountMenu.Text = _active.NeedsLogin ? _active.Name + Strings.AccountLoginRequiredSuffix : Strings.UserLabel(_active.Name);
        if (!_accountMenu.HasDropDownItems)
            RebuildAccountMenuItems();
    }

    private void RebuildAccountMenuItems()
    {
        foreach (var item in _accountMenu.DropDownItems.Cast<ToolStripItem>().ToList())
            item.Dispose();
        _accountMenu.DropDownItems.Clear();
        _accountMenu.DropDownItems.AddRange([.. CreateAccountItems(withManagement: true)]);
    }

    /// <summary>"Work – Name (email)" with a short name, else the short name or label.</summary>
    private static string AccountMenuName(SavedAccount account) =>
        account is { ShortName: { } shortName, Label: { } label }
            ? $"{shortName} – {label}"
            : account.DisplayName ?? Strings.AccountUnnamed;

    /// <summary>The account list (active one checked, a click switches) and "Add account…" -
    /// for the tray menu, the flyout's ▾ button and the mini dashboard's menu. <paramref
    /// name="withManagement"/> adds "Rename…" and "Remove active account…".</summary>
    private List<ToolStripItem> CreateAccountItems(bool withManagement)
    {
        var items = new List<ToolStripItem>();
        foreach (var account in _accounts)
        {
            var name = AccountMenuName(account.Account);
            if (account.NeedsLogin)
                name += Strings.AccountLoginRequiredSuffix;
            var item = new ToolStripMenuItem(name) { Checked = account == _active, Enabled = !_loginInProgress };
            item.Click += async (_, _) => await SwitchAccountAsync(account);
            items.Add(item);
        }

        items.Add(new ToolStripSeparator());
        items.Add(new ToolStripMenuItem(Strings.MenuAddAccount, null, async (_, _) => await LoginAsync(null)) { Enabled = !_loginInProgress });
        if (withManagement)
        {
            items.Add(CreateMonitorMenu());
            items.Add(new ToolStripMenuItem(Strings.MenuRenameAccount, null, (_, _) => OnRenameAccountClicked()) { Enabled = _active is not null });
            items.Add(new ToolStripMenuItem(Strings.MenuRemoveAccount, null, async (_, _) => await RemoveActiveAccountAsync()) { Enabled = _active is not null && !_loginInProgress });
        }
        return items;
    }

    // ---------------------------------------------------------------- history, menus

    private void OnExportHistoryClicked(object? sender, EventArgs e) =>
        ExportCsv(HistoryOf(_active).Records, Strings.HistoryExportDialogTitle, "AIQuota-history", UsageHistoryCsv.Write);

    private void OnExportDailyClicked(object? sender, EventArgs e) =>
        ExportCsv(HistoryOf(_active).DailyUsage, Strings.HistoryExportDailyDialogTitle, "AIQuota-daily", UsageHistoryCsv.WriteDaily);

    /// <summary>Asks where to save <paramref name="rows"/> and writes them there with <paramref
    /// name="write"/> - or says that there's nothing to export yet.</summary>
    private static void ExportCsv<T>(IReadOnlyList<T> rows, string dialogTitle, string fileNamePrefix, Action<string, IReadOnlyList<T>> write)
    {
        if (rows.Count == 0)
        {
            MessageBox.Show(Strings.HistoryEmpty, Strings.AppTitle, MessageBoxButtons.OK, MessageBoxIcon.Information);
            return;
        }

        using var dialog = new SaveFileDialog
        {
            Title = dialogTitle,
            Filter = Strings.HistoryCsvFilter,
            DefaultExt = "csv",
            AddExtension = true,
            OverwritePrompt = true,
            FileName = $"{fileNamePrefix}-{DateTime.Now:yyyy-MM-dd}.csv",
        };
        if (dialog.ShowDialog() != DialogResult.OK)
            return;

        try
        {
            write(dialog.FileName, rows);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            MessageBox.Show(Strings.HistoryExportFailed(ex.Message), Strings.AppTitle, MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }

    /// <summary>Opens the yearly heatmap (see <see cref="UsageHeatmap"/>), or brings it to
    /// the front. It's disposed when closed and created anew the next time.</summary>
    private void ShowHeatmap()
    {
        if (_heatmap is null || _heatmap.IsDisposed)
        {
            _heatmap = new UsageHeatmap(BuildHeatmapState);
            // A closed modeless form disposes itself.
            _heatmap.FormClosed += (_, _) => _heatmap = null;
        }
        _heatmap.ShowHeatmap();
    }

    private HeatmapState BuildHeatmapState() => new(
        Days: HistoryOf(_active).DailyUsage,
        LoggedIn: _active is { NeedsLogin: false },
        AccountLabel: _active?.Account.DisplayName,
        Greyscale: GreyscaleActive);

    private void OnClearHistoryClicked(object? sender, EventArgs e)
    {
        var answer = MessageBox.Show(Strings.ConfirmClearHistory, Strings.AppTitle,
            MessageBoxButtons.YesNo, MessageBoxIcon.Warning, MessageBoxDefaultButton.Button2);
        if (answer != DialogResult.Yes)
            return;

        // Deletes every account's files; the cached instances are dropped and reloaded empty.
        HistoryOf(_active).Clear();
        _histories.Clear();
        foreach (var account in _accounts)
            UpdateForecasts(account, DateTimeOffset.Now);
        ShowEverything();
    }

    private void OnToggleStartup(object? sender, EventArgs e)
    {
        var enable = !_startupItem.Checked;
        StartupManager.SetEnabled(enable);
        _startupItem.Checked = StartupManager.IsEnabled();
    }

    /// <summary>Redraws the tray icon right away when the Windows light/dark theme or High
    /// Contrast changes, so its colours (picked per-theme in <see cref="UsagePalette"/>) stay
    /// legible instead of waiting for the next usage poll.</summary>
    private void OnSystemPreferenceChanged(object? sender, Microsoft.Win32.UserPreferenceChangedEventArgs e)
    {
        if (e.Category == Microsoft.Win32.UserPreferenceCategory.General ||
            e.Category == Microsoft.Win32.UserPreferenceCategory.Color ||
            e.Category == Microsoft.Win32.UserPreferenceCategory.Accessibility)
        {
            ApplyAccessibilityMenuState();
            RedrawAll();
        }
    }

    private UsageFlyout Flyout => _flyout ??= new UsageFlyout(() => BuildViewState(_active), RefreshAsync, ShowMiniDashboard, ShowHeatmap)
    {
        CreateAccountItems = () => CreateAccountItems(withManagement: false),
        SwitchAccount = key => _ = SwitchAccountByKeyAsync(key),
        OpenUsagePage = OpenUsagePage,
    };

    /// <summary>Opens the flyout next to the active account's tray icon, when something other
    /// than a click on it asks for it - at the cursor if the icon can't be located.</summary>
    private void OpenFlyoutAtIcon() => Flyout.Open(TrayIconLocator.CenterOf(ActiveNotifyIcon) ?? Cursor.Position);

    /// <summary>claude.ai's usage settings in the browser.</summary>
    private static void OpenUsagePage() =>
        System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(UsagePageUrl) { UseShellExecute = true });

    /// <summary>Shows the mini dashboard (see <see cref="MiniDashboard"/>) and remembers that
    /// it's open, so it reopens on the next start.</summary>
    private void ShowMiniDashboard()
    {
        _miniDashboard ??= new MiniDashboard(() => BuildViewState(_active), RefreshAsync,
            openFlyout: OpenFlyoutAtIcon,
            close: CloseMiniDashboard,
            _miniDashboardSettings, settings => settings.Save())
        {
            CreateAccountItems = () => CreateAccountItems(withManagement: false),
            OpenFullScreen = ShowFullScreenOverview,
        };
        // While the full-screen overview is open, it comes back when the overview closes.
        if (!_miniDashboard.Visible && _overview is null)
            _miniDashboard.ShowDashboard();
        _miniDashboardSettings.IsOpen = true;
        _miniDashboardSettings.Save();
        _miniDashboardItem.Checked = true;
    }

    private void CloseMiniDashboard()
    {
        _miniDashboard?.HideDashboard();
        _miniDashboardSettings.IsOpen = false;
        _miniDashboardSettings.Save();
        _miniDashboardItem.Checked = false;
    }

    /// <summary>A button or the body of a notification was clicked (see <see
    /// cref="INotifier"/>). Only the new-version notification's "Install…" leads to the
    /// update flow - and only if an update is still pending, e.g. not after the app was
    /// restarted by a click on an old notification. A click on a usage notification of an
    /// account that isn't the active one switches to it first (#18).</summary>
    private async void OnNotificationAction(NotificationAction action, string? accountKey)
    {
        switch (action)
        {
            case NotificationAction.OpenUsagePage:
                OpenUsagePage();
                break;
            case NotificationAction.Install:
                OnNewVersionClicked();
                break;
            default:
                var switchTask = accountKey is not null && accountKey != _active?.Key
                    ? SwitchAccountByKeyAsync(accountKey)
                    : Task.CompletedTask;
                OpenFlyoutAtIcon();
                await switchTask;
                break;
        }
    }

    /// <summary>Zip build only: removes the notification registration (see <see
    /// cref="ToastNotifier.RemoveRegistration"/>) and exits, as a clean-up before deleting
    /// the app.</summary>
    private void OnRemoveNotificationRegistrationClicked(object? sender, EventArgs e)
    {
        var answer = MessageBox.Show(Strings.ConfirmRemoveNotificationRegistration, Strings.AppTitle,
            MessageBoxButtons.YesNo, MessageBoxIcon.Question, MessageBoxDefaultButton.Button2);
        if (answer != DialogResult.Yes)
            return;

        try
        {
            ToastNotifier.RemoveRegistration();
        }
        catch (Exception)
        {
            // Nothing was registered (toasts were unavailable), or it's already gone.
        }
        ExitThread();
    }

    /// <summary>Re-reads the state of every window that has been created - each only repaints
    /// while it's open.</summary>
    private void UpdateViews()
    {
        _flyout?.UpdateState();
        _miniDashboard?.UpdateState();
        _heatmap?.UpdateState();
        _overview?.UpdateState();
    }

    private void OnToggleSessionRing(object? sender, EventArgs e)
    {
        var enable = !_showSessionRingItem.Checked;
        Preferences.SessionRing.IsEnabled = enable;
        _showSessionRingItem.Checked = enable;
        RedrawAll();
    }

    /// <summary>Shows or hides the pace markers and the matching pace values everywhere (see
    /// <see cref="Preferences.PaceMarkers"/>), right away.</summary>
    private void OnTogglePaceMarkers(object? sender, EventArgs e)
    {
        var enable = !_showPaceMarkersItem.Checked;
        Preferences.PaceMarkers.IsEnabled = enable;
        _showPaceMarkersItem.Checked = enable;
        ShowEverything();
    }

    /// <summary>Switches the accessibility mode (greyscale palette) and redraws the tray icon,
    /// the flyout and - via the deck snapshot - the Stream Dock keys right away.</summary>
    private void OnToggleAccessibilityMode(object? sender, EventArgs e)
    {
        _accessibilityModeEnabled = !_accessibilityModeEnabled;
        Preferences.AccessibilityMode.IsEnabled = _accessibilityModeEnabled;
        ApplyAccessibilityMenuState();
        RedrawAll();
    }

    /// <summary>The menu entry shows the saved choice, or - while Windows High Contrast forces
    /// the mode on - checked and disabled, with a note saying why.</summary>
    private void ApplyAccessibilityMenuState()
    {
        var forced = AccessibilityModeForced;
        _accessibilityModeItem.Checked = forced || _accessibilityModeEnabled;
        _accessibilityModeItem.Enabled = !forced;
        _accessibilityModeItem.Text = forced ? Strings.MenuAccessibilityModeForced : Strings.MenuAccessibilityMode;
    }

    private void OnToggleStreamDock(object? sender, EventArgs e)
    {
        var enable = !_streamDockItem.Checked;
        Preferences.StreamDockBridge.IsEnabled = enable;
        _streamDockItem.Checked = enable;

        if (enable)
            StartStreamDockBridge();
        else
            StopStreamDockBridge();
    }

    private void StartStreamDockBridge()
    {
        if (_streamDockBridge is not null)
            return;
        _streamDockBridge = new StreamDockBridge(RefreshDeckAccountAsync, OnDeckAccountRequested, _uiContext);
        // Tried again on every background tick, without further notifications.
        if (!_streamDockBridge.TryStart())
            _notifier.ShowStreamDockPortInUse();
        PublishDeckStatus();
    }

    private void StopStreamDockBridge()
    {
        _streamDockBridge?.Dispose();
        _streamDockBridge = null;
        StopDeckRequests();
    }

    private void OnToggleNewVersionCheck(object? sender, EventArgs e)
    {
        var enable = !_checkForNewVersionItem.Checked;
        Preferences.CheckForNewVersion.IsEnabled = enable;
        _checkForNewVersionItem.Checked = enable;

        if (enable)
        {
            _ = CheckForNewVersionAsync();
        }
        else
        {
            _availableUpdate = null;
            _newVersionAvailableItem.Visible = false;
            RenderIcons();
        }
    }

    private async Task CheckForNewVersionAsync()
    {
        if (_newVersionCheckInProgress || !Preferences.CheckForNewVersion.IsEnabled)
            return;
        _newVersionCheckInProgress = true;
        try
        {
            var newVersion = await NewVersionChecker.CheckAsync(CancellationToken.None);
            if (newVersion is null)
                return;

            var isNewlyDetected = _availableUpdate?.Version != newVersion.Version;
            _availableUpdate = newVersion;
            _newVersionAvailableItem.Text = Strings.MenuNewVersionAvailable(newVersion.Version);
            _newVersionAvailableItem.Visible = true;
            RenderIcons();

            if (isNewlyDetected)
                _notifier.ShowNewVersion(newVersion.Version);
        }
        finally
        {
            _newVersionCheckInProgress = false;
        }
    }

    private async void OnNewVersionClicked()
    {
        if (_availableUpdate is not { } update || _updateInProgress)
            return;

        if (!UpdateConfirmDialog.Confirm(update))
            return;

        // No zip for this build in the release (e.g. renamed assets, or only the Stream Dock
        // plugin): let the user download it from the release page instead of failing.
        if (!update.CanInstallInApp)
        {
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(update.ReleaseUrl) { UseShellExecute = true });
            return;
        }

        _updateInProgress = true;
        _newVersionAvailableItem.Enabled = false;
        SetBusyTooltip(Strings.TooltipUpdating);
        try
        {
            await SelfUpdater.PrepareAsync(update, CancellationToken.None);
            ExitThread();
        }
        catch (Exception ex)
        {
            MessageBox.Show(Strings.UpdateFailed(ex.Message), Strings.AppTitle,
                MessageBoxButtons.OK, MessageBoxIcon.Error);
            _newVersionAvailableItem.Enabled = true;
            _updateInProgress = false;
            SetBusyTooltip(null);
        }
    }

    /// <summary>"Log in…" while there's no account, "Log in again as …" while the active
    /// account's sign-in has expired; hidden otherwise.</summary>
    private void UpdateLoginMenuState()
    {
        _loginItem.Visible = _active is null or { NeedsLogin: true };
        _loginItem.Text = _active is null ? Strings.MenuLogin : Strings.MenuLoginAgain(_active.Name);
        _loginItem.Enabled = !_loginInProgress;
    }

    /// <summary>Shows the active account's usage, status and login state in the menu.</summary>
    private void ShowActiveInMenu()
    {
        var usage = ActiveUsage;
        var weeklyPacePercent = usage is null ? null : ShownWeeklyPacePercent(usage, DateTimeOffset.Now);

        _sessionItem.Text = usage is null ? Strings.MenuSessionEmpty : Strings.SessionLabel(usage.SessionPercent,
            usage.SessionNotStarted ? Strings.SessionNotStartedSuffix : Strings.FormatReset(usage.SessionResetsAt));
        _weeklyItem.Text = usage is null ? Strings.MenuWeeklyEmpty
            : Strings.WeeklyLabel(usage.WeeklyPercent, Strings.FormatReset(usage.WeeklyResetsAt)) + Strings.PaceSuffix(weeklyPacePercent);
        ShowForecast(_sessionForecastItem, usage is null ? UsageForecast.None : _active!.SessionForecast);
        ShowForecast(_weeklyForecastItem, usage is null ? UsageForecast.None : _active!.WeeklyForecast);

        var credits = usage is { CreditUsed: { } used, CreditLimit: { } limit, CreditCurrency: { } currency }
            ? Strings.CreditsLabel(used, limit, currency)
            : null;
        _creditsItem.Text = credits;
        _creditsItem.Visible = credits is not null;

        ShowLimitMenuItems();
        _statusItem.Text = StatusTextOf(_active);
        UpdateLoginMenuState();
        UpdateAccountMenu();
    }

    /// <summary>The active account's last known usage; null while it needs a login.</summary>
    private UsageSnapshot? ActiveUsage => _active is { NeedsLogin: false } ? _active.Snapshot : null;

    /// <summary>A forecast as an indented line under its session/week menu entry: "limit in ~X"
    /// or "on track to reset first", hidden when there's no forecast.</summary>
    private static void ShowForecast(ToolStripMenuItem item, UsageForecast forecast)
    {
        item.Text = forecast.Kind switch
        {
            ForecastKind.Limit => Strings.ForecastLimitIn(forecast.TimeToLimit),
            ForecastKind.ResetFirst => Strings.ForecastResetFirst,
            _ => "",
        };
        item.Visible = forecast.Kind != ForecastKind.None;
    }

    /// <summary>The additional limits of the last known usage, and its limit resets that
    /// haven't ended yet.</summary>
    private void ShowLimitMenuItems() => ApplyLimitMenuItems(
        ActiveUsage?.AdditionalLimits ?? [], ActiveUsage?.LimitResets?.Offers(DateTimeOffset.Now) ?? []);

    /// <summary>One disabled menu line per additional limit (e.g. a model's weekly limit):
    /// limits of the session window right under the session entries, all others under the
    /// week entries, each group sorted by name. Replaces the lines of the previous refresh,
    /// so a limit that's no longer reported disappears. Below them, one line per kind of
    /// available limit reset (#21) - 5-hour resets in the session group, all others in the
    /// week group; a click on one opens the usage page.</summary>
    private void ApplyLimitMenuItems(IReadOnlyList<UsageLimitInfo> limits, IReadOnlyList<LimitResetOffer> resetOffers)
    {
        var menu = _notifyIcon.ContextMenuStrip!;
        foreach (var item in _limitItems)
        {
            menu.Items.Remove(item);
            item.Dispose();
        }
        _limitItems.Clear();

        void InsertAfter(ToolStripItem anchor, IEnumerable<UsageLimitInfo> group, IEnumerable<LimitResetOffer> offers)
        {
            var index = menu.Items.IndexOf(anchor);
            foreach (var limit in group.OrderBy(Strings.LimitLabel, StringComparer.CurrentCultureIgnoreCase))
            {
                var item = new ToolStripMenuItem(Strings.LimitMenuLabel(limit)) { Enabled = false };
                menu.Items.Insert(++index, item);
                _limitItems.Add(item);
            }
            foreach (var offer in offers)
            {
                var item = new ToolStripMenuItem(Strings.LimitResetMenuLabel(offer)) { ToolTipText = Strings.LimitResetMenuToolTip };
                item.Click += (_, _) => OpenUsagePage();
                menu.Items.Insert(++index, item);
                _limitItems.Add(item);
            }
        }

        InsertAfter(_sessionForecastItem, limits.Where(l => l.IsSessionGroup), resetOffers.Where(o => o.IsSessionKind));
        InsertAfter(_weeklyForecastItem, limits.Where(l => !l.IsSessionGroup), resetOffers.Where(o => !o.IsSessionKind));
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            Microsoft.Win32.SystemEvents.UserPreferenceChanged -= OnSystemPreferenceChanged;
            _timer.Dispose();
            _newVersionCheckTimer.Dispose();
            _streamDockBridge?.Dispose();
            _flyout?.Dispose();
            _miniDashboard?.Dispose();
            _heatmap?.Dispose();
            _overview?.Dispose();
            _backgroundTimer.Dispose();
            DisposeIcons();
        }
        base.Dispose(disposing);
    }
}
