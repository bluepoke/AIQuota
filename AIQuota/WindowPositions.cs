using System.Drawing;

namespace AIQuota;

/// <summary>Where a window was placed, per arrangement of monitors - so a window put on a
/// docking station's screen is back there after the laptop was used without it (#16).</summary>
internal sealed class WindowPositions(Point? lastUsed = null, IEnumerable<KeyValuePair<string, Point>>? byLayout = null)
{
    private readonly Dictionary<string, Point> _byLayout = new(byLayout ?? []);

    /// <summary>The position used last; null until the window was first placed.</summary>
    public Point? LastUsed { get; private set; } = lastUsed;

    public IReadOnlyDictionary<string, Point> ByLayout => _byLayout;

    /// <summary>Identifies an arrangement of monitors by their bounds, e.g.
    /// "0,0,1920x1200;1920,-240,2560x1440".</summary>
    public static string LayoutOf(IEnumerable<Rectangle> monitors) => string.Join(';', monitors
        .OrderBy(m => m.X).ThenBy(m => m.Y)
        .Select(m => $"{m.X},{m.Y},{m.Width}x{m.Height}"));

    /// <summary>The window is at <paramref name="position"/> without having been put there by
    /// the user in this arrangement: remembers it if there's nothing better. Returns whether it
    /// did.</summary>
    public bool Keep(string layout, Point position) => _byLayout.TryAdd(layout, position);

    /// <summary>The user put the window there.</summary>
    public void Set(string layout, Point position)
    {
        _byLayout[layout] = position;
        LastUsed = position;
    }

    /// <summary>The window's position in this arrangement, or the one used last if it hasn't
    /// been placed in this one yet.</summary>
    public Point? For(string layout) => _byLayout.TryGetValue(layout, out var position) ? position : LastUsed;
}
