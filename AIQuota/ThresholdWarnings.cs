using AIQuota.History;

namespace AIQuota;

/// <summary>Which of an account's usage windows have already been warned about, so each is
/// warned about once until it resets or drops below the threshold again (#10, #15).</summary>
internal sealed class ThresholdWarnings(int thresholdPercent)
{
    /// <summary>Per window warned about, when it resets.</summary>
    private readonly Dictionary<string, DateTimeOffset?> _shown = [];

    /// <summary>Takes in a window's current usage and returns whether to warn about it now.</summary>
    /// <param name="window">Identifies the window, e.g. the session or an additional limit.</param>
    public bool ShouldWarn(string window, int percent, DateTimeOffset? resetsAt, DateTimeOffset now)
    {
        if (percent < thresholdPercent)
        {
            _shown.Remove(window);
            return false;
        }

        // A new window only once the one warned about has ended: until then, a different reset
        // time is the same window's, reported slightly differently.
        var tolerance = DailyUsageAggregator.SameWindowTolerance;
        var sameWindow = _shown.TryGetValue(window, out var shown)
            && !(shown <= now + tolerance && resetsAt > shown + tolerance);
        _shown[window] = resetsAt ?? shown;
        return !sameWindow;
    }

    /// <summary>Forgets windows that are no longer reported.</summary>
    public void KeepOnly(IReadOnlyCollection<string> windows)
    {
        foreach (var window in _shown.Keys.Except(windows).ToList())
            _shown.Remove(window);
    }
}
