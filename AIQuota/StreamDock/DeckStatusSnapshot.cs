namespace AIQuota.StreamDock;

/// <summary>Latest usage state needed to render the Stream Dock key image and JSON status -
/// a small, render-only projection of what <see cref="UsageTrayContext"/> already tracks
/// for the tray icon, so <see cref="StreamDockBridge"/> doesn't need access to its private
/// fields.</summary>
/// <param name="SessionRemainingFraction">Session time left, regardless of <paramref
/// name="ShowSessionRing"/> - the Session key always shows its countdown.</param>
/// <param name="ShowSessionRing">Whether the tray icon shows its countdown ring (the combined
/// key no longer shows a countdown).</param>
/// <param name="WeeklyPaceFraction">Elapsed fraction of the current 7-day window, where the
/// weekly pace marker is drawn on the Combined and Week keys; null when the marker is turned
/// off or there's no weekly reset time.</param>
/// <param name="SessionResetsAt">When the running session resets; null before one starts or
/// without usage data. The combined key works out its session pace from it when it's drawn,
/// so it stays current between two fetches.</param>
/// <param name="ShowSessionPace">Whether the combined key draws the session's pace tick (the
/// tray menu's pace marker setting, which also turns the weekly one on/off).</param>
/// <param name="SessionProjectedPercent">The session forecast's projected usage at its reset
/// (see <see cref="History.UsageForecast.ProjectedPercent"/>), drawn as the combined key's
/// striped projection arc; null without a forecast. Likewise <paramref
/// name="WeeklyProjectedPercent"/> for the week.</param>
/// <param name="AccountRemoved">The key asks for an account that isn't saved any more (#25):
/// it shows that instead of falling back to another account.</param>
/// <param name="Greyscale">Accessibility mode is on: the keys use the high-contrast
/// greyscale palette (see <see cref="UsagePalette.Greyscale"/>).</param>
public sealed record DeckStatusSnapshot(
    bool LoggedIn,
    bool IsWarning,
    bool IsRefreshing,
    int SessionPercent,
    int WeeklyPercent,
    int? CreditPercent,
    double? SessionRemainingFraction,
    bool SessionNotStarted,
    bool ShowSessionRing,
    double? WeeklyPaceFraction = null,
    bool Greyscale = false,
    DateTimeOffset? SessionResetsAt = null,
    bool ShowSessionPace = false,
    double? SessionProjectedPercent = null,
    double? WeeklyProjectedPercent = null,
    bool AccountRemoved = false);
