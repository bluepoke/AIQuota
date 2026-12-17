using Microsoft.Win32;

namespace AIQuota;

/// <summary>The parts of an account's tile in the full-screen overview (#26), in the order
/// they're drawn - the cards of the Android app's detail screen.</summary>
internal enum OverviewPart
{
    /// <summary>Session and week as rings, the pace and forecast chips, the forecast warnings.</summary>
    Rings,
    /// <summary>Additional limits (#15) and credits.</summary>
    FurtherLimits,
    /// <summary>A banner per available limit reset (#21).</summary>
    LimitResets,
    /// <summary>The last 7 days with the week's forecast.</summary>
    WeekChart,
    /// <summary>The last weeks of the yearly heatmap (#17); a click opens it in full screen.</summary>
    HeatmapPreview,
}

/// <summary>What the full-screen overview (<see cref="FullScreenOverview"/>) remembers - the
/// parts shown in every tile, from its right-click menu - saved under
/// <c>HKCU\Software\AIQuota\Overview</c>.</summary>
internal sealed class OverviewSettings
{
    private const string KeyPath = @"Software\AIQuota\Overview";

    public static readonly IReadOnlyList<OverviewPart> AllParts = Enum.GetValues<OverviewPart>();

    /// <summary>The parts shown, for all tiles; everything by default. Never empty - the
    /// menu keeps the last one.</summary>
    public HashSet<OverviewPart> Parts { get; } = [.. AllParts];

    public static OverviewSettings Load()
    {
        var settings = new OverviewSettings();
        using var key = Registry.CurrentUser.OpenSubKey(KeyPath, writable: false);
        if (key?.GetValue("Parts") is string[] names)
        {
            var parts = names.Select(n => Enum.TryParse<OverviewPart>(n, out var part) ? (OverviewPart?)part : null)
                .OfType<OverviewPart>()
                .ToList();
            // A saved but empty (or entirely unknown) list falls back to everything.
            if (parts.Count > 0)
            {
                settings.Parts.Clear();
                settings.Parts.UnionWith(parts);
            }
        }
        return settings;
    }

    public void Save()
    {
        using var key = Registry.CurrentUser.CreateSubKey(KeyPath, writable: true);
        key.SetValue("Parts", AllParts.Where(Parts.Contains).Select(p => p.ToString()).ToArray(), RegistryValueKind.MultiString);
    }
}
