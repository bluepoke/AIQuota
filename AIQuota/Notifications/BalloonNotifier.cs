using AIQuota.Localization;

namespace AIQuota.Notifications;

/// <summary>Legacy tray balloon tips - the fallback when toasts can't be registered or shown
/// (see <see cref="ToastNotifier"/>), so warnings are never lost. Balloons have no buttons:
/// clicking the new-version balloon opens the update confirmation, clicking any other
/// opens the flyout.</summary>
internal sealed class BalloonNotifier : INotifier
{
    private const int TimeoutMs = 8000;

    private readonly NotifyIcon _notifyIcon;
    private readonly Action<NotificationAction, string?> _onAction;

    /// <summary><see cref="NotifyIcon"/> has a single <see cref="NotifyIcon.BalloonTipClicked"/>
    /// event for all balloons; this decides what a click does. Windows can also report a
    /// click on an older balloon from the notification center - it's then attributed to the
    /// most recent one, so a usage warning shown after the update notice disarms the update
    /// click (the menu entry still offers the update).</summary>
    private bool _lastWasNewVersion;

    /// <summary>The account the most recent balloon is about, if any - for the same reason.</summary>
    private string? _lastAccountKey;

    public BalloonNotifier(NotifyIcon notifyIcon, Action<NotificationAction, string?> onAction)
    {
        _notifyIcon = notifyIcon;
        _onAction = onAction;
        _notifyIcon.BalloonTipClicked += (_, _) =>
            _onAction(_lastWasNewVersion ? NotificationAction.Install : NotificationAction.OpenFlyout,
                _lastWasNewVersion ? null : _lastAccountKey);
    }

    public void ShowUsageAlert(UsageAlert alert, string text, string accountKey)
    {
        _lastWasNewVersion = false;
        _lastAccountKey = accountKey;
        var icon = alert is LimitResetsAvailableAlert ? ToolTipIcon.Info : ToolTipIcon.Warning;
        _notifyIcon.ShowBalloonTip(TimeoutMs, Strings.AppTitle, text, icon);
    }

    public void ShowNewVersion(string version)
    {
        _lastWasNewVersion = true;
        _notifyIcon.ShowBalloonTip(TimeoutMs, Strings.AppTitle, Strings.NotificationNewVersionBalloon(version), ToolTipIcon.Info);
    }

    public void ShowStreamDockPortInUse()
    {
        _lastWasNewVersion = false;
        _lastAccountKey = null;
        _notifyIcon.ShowBalloonTip(TimeoutMs, Strings.AppTitle, Strings.NotificationStreamDockPortInUse, ToolTipIcon.Warning);
    }
}
