namespace AIQuota.Notifications;

/// <summary>What the user chose on a notification, handled by <see cref="UsageTrayContext"/>.</summary>
internal enum NotificationAction
{
    /// <summary>Clicked a usage notification itself (not a button): open the tray flyout.</summary>
    OpenFlyout,

    /// <summary>"Open usage page": claude.ai's usage settings in the browser.</summary>
    OpenUsagePage,

    /// <summary>"Install…" on the new-version notification: the update confirmation.</summary>
    Install,
}

/// <summary>Shows the app's notifications - as Windows toasts (<see cref="ToastNotifier"/>),
/// or as tray balloon tips where toasts aren't available (<see cref="BalloonNotifier"/>).
/// What the user then clicks comes back as a <see cref="NotificationAction"/> on the UI
/// thread, with the account key of the usage notification it was (or null).</summary>
internal interface INotifier
{
    /// <summary>Shows a usage notification. Each kind replaces its own previous notification
    /// instead of stacking up - for an additional limit, that of the same limit.</summary>
    /// <param name="accountKey">The account it's about (<see cref="Auth.SavedAccount.Key"/>):
    /// each account's notifications replace only its own, and a click on one reports it.</param>
    void ShowUsageAlert(UsageAlert alert, string text, string accountKey);

    void ShowNewVersion(string version);

    /// <summary>The Stream Dock keys can't be served, since another program holds the port.</summary>
    void ShowStreamDockPortInUse();
}
