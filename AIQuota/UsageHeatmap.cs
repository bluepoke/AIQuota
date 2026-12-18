using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using AIQuota.History;
using AIQuota.Localization;

namespace AIQuota;

/// <summary>What the yearly heatmap shows: the current account's daily values (see <see
/// cref="JsonlUsageHistory.DailyUsage"/>) and how to draw them.</summary>
internal sealed record HeatmapState(
    IReadOnlyList<DailyUsageRecord> Days,
    bool LoggedIn,
    string? AccountLabel,
    bool Greyscale);

/// <summary>
/// Calendar heatmap of the past year (issue #17): one square per local calendar day, in 53
/// week columns from Monday to Sunday, coloured by the share of the weekly quota used that
/// day (<see cref="DailyUsageRecord.WeekPoints"/>). Days without any sample are drawn as an
/// outline only, days in the future not at all. Hovering a day - or moving with the arrow
/// keys - shows its values.
///
/// A normal window (title bar, taskbar button), custom-painted like the flyout: laid out in
/// 96-DPI logical pixels scaled to the monitor's DPI, in the flyout's light/dark palette, and
/// in greyscale in accessibility mode. It only repaints when it's opened, after a refresh,
/// on a theme change and on hover - no timer.
/// </summary>
internal sealed class UsageHeatmap : Form
{
    private readonly Func<HeatmapState> _getState;
    private HeatmapState _state;
    private FlyoutPalette _palette = FlyoutPalette.For(SystemTheme.IsLightTaskbar());
    private UsagePalette _usage = UsagePalette.Standard(SystemTheme.IsLightTaskbar());
    private float _scale = 1f;
    private float _fontScale;
    private Icon? _icon;

    private Font _titleFont = null!;
    private Font _labelFont = null!;
    private Font _smallFont = null!;

    /// <summary>The highlighted day (hover or keyboard), shown with its values.</summary>
    private DateOnly? _selected;

    public UsageHeatmap(Func<HeatmapState> getState)
    {
        _getState = getState;
        _state = getState();

        FormBorderStyle = FormBorderStyle.FixedSingle;
        MaximizeBox = false;
        MinimizeBox = true;
        StartPosition = FormStartPosition.Manual;
        AutoScaleMode = AutoScaleMode.None;
        KeyPreview = true;
        Text = Strings.HeatmapTitle;
        AccessibleName = Strings.HeatmapTitle;
        SetStyle(ControlStyles.OptimizedDoubleBuffer | ControlStyles.AllPaintingInWmPaint |
                 ControlStyles.UserPaint | ControlStyles.ResizeRedraw | ControlStyles.Selectable, true);

        try
        {
            if (Environment.ProcessPath is { } exe)
                Icon = _icon = Icon.ExtractAssociatedIcon(exe);
        }
        catch (Exception ex) when (ex is ArgumentException or IOException)
        {
            // Keep the default icon.
        }

        ApplyTheme();
        ApplyLayout();
    }

    /// <summary>Shows the window centred on the monitor under the cursor, or brings it to the
    /// front if it's already open.</summary>
    public void ShowHeatmap()
    {
        if (Visible)
        {
            if (WindowState == FormWindowState.Minimized)
                WindowState = FormWindowState.Normal;
            Activate();
            return;
        }

        var work = Screen.FromPoint(Cursor.Position).WorkingArea;
        _scale = NativeMethods.DpiAt(Cursor.Position, DeviceDpi) / 96f;
        UpdateState();
        Location = new Point(work.Left + Math.Max(0, (work.Width - Width) / 2), work.Top + Math.Max(0, (work.Height - Height) / 2));
        Show();
        Activate();
    }

    /// <summary>Re-reads the state - after a refresh, an account switch, or a theme or palette
    /// change.</summary>
    public void UpdateState()
    {
        _state = _getState();
        Text = Strings.HeatmapTitle;
        AccessibleName = Strings.HeatmapTitle;
        ApplyTheme();
        ApplyLayout();
        UpdateAccessibleDescription();
        Invalidate();
    }

    private void ApplyTheme()
    {
        var light = SystemTheme.IsLightTaskbar();
        _palette = FlyoutPalette.For(light);
        _usage = UsagePalette.For(_state.Greyscale, light);
        BackColor = _palette.Background;
        if (IsHandleCreated)
            ApplyTitleBarTheme();
    }

    /// <summary>Dark title bar in the dark theme (Windows 10 2004+ / 11).</summary>
    private void ApplyTitleBarTheme()
    {
        const int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
        var dark = _usage.IsLight ? 0 : 1;
        _ = NativeMethods.DwmSetWindowAttribute(Handle, DWMWA_USE_IMMERSIVE_DARK_MODE, ref dark, sizeof(int));
    }

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        ApplyTitleBarTheme();
        // The handle now knows the monitor it's on.
        _scale = DeviceDpi / 96f;
        ApplyLayout();
    }

    protected override void OnDpiChanged(DpiChangedEventArgs e)
    {
        // Lay out for the new DPI ourselves, at Windows' suggested position.
        e.Cancel = true;
        base.OnDpiChanged(e);
        _scale = e.DeviceDpiNew / 96f;
        Location = e.SuggestedRectangle.Location;
        ApplyLayout();
        Invalidate();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _titleFont?.Dispose();
            _labelFont?.Dispose();
            _smallFont?.Dispose();
            _icon?.Dispose();
        }
        base.Dispose(disposing);
    }

    // ---------------------------------------------------------------- layout

    private float S(float logical) => logical * _scale;

    private void ApplyLayout()
    {
        UpdateFonts();
        ClientSize = new Size((int)Math.Ceiling(S(HeatmapRenderer.LogicalWidth)), (int)Math.Ceiling(S(HeatmapRenderer.LogicalHeight)));
    }

    private void UpdateFonts()
    {
        if (_fontScale == _scale && _titleFont is not null)
            return;

        var old = new Font?[] { _titleFont, _labelFont, _smallFont };
        _titleFont = new Font("Segoe UI Semibold", S(14f), FontStyle.Regular, GraphicsUnit.Pixel);
        _labelFont = new Font("Segoe UI", S(11f), FontStyle.Regular, GraphicsUnit.Pixel);
        _smallFont = new Font("Segoe UI", S(11f), FontStyle.Regular, GraphicsUnit.Pixel);
        _fontScale = _scale;
        foreach (var font in old)
            font?.Dispose();
    }

    /// <summary>The shared heatmap drawing (#17, #26) for the current palette and scale, filling
    /// the window.</summary>
    private HeatmapRenderer Renderer => new(_palette, _usage, _scale, _titleFont, _labelFont, _smallFont);

    // ---------------------------------------------------------------- painting

    protected override void OnPaint(PaintEventArgs e) => DrawAll(e.Graphics);

    /// <summary>Draws the whole window - also used by the screenshot tool.</summary>
    private void DrawAll(Graphics g)
    {
        g.Clear(_palette.Background);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        if (_usage.IsGreyscale)
            g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.AntiAliasGridFit;
        Renderer.Draw(g, _state, _selected);
    }

    // ---------------------------------------------------------------- hover & keyboard

    protected override void OnMouseMove(MouseEventArgs e)
    {
        base.OnMouseMove(e);
        Highlight(Renderer.DayAt(e.Location));
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        Highlight(null);
    }

    /// <summary>Arrow keys move the highlighted day (up/down within a week, left/right by a
    /// week), starting at today; Esc closes the window.</summary>
    protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
    {
        var next = HeatmapRenderer.Step(_selected, keyData, out var handled);
        if (handled)
        {
            Highlight(next);
            return true;
        }
        if (keyData == Keys.Escape)
        {
            Close();
            return true;
        }
        return base.ProcessCmdKey(ref msg, keyData);
    }

    private void Highlight(DateOnly? date)
    {
        if (date == _selected)
            return;
        _selected = date;
        UpdateAccessibleDescription();
        Invalidate();
    }

    /// <summary>For screen readers: the summary, plus the highlighted day's values.</summary>
    private void UpdateAccessibleDescription()
    {
        AccessibleDescription = HeatmapRenderer.Describe(_state, _selected);
        AccessibilityNotifyClients(AccessibleEvents.DescriptionChange, -1);
    }

    private static class NativeMethods
    {
        [StructLayout(LayoutKind.Sequential)]
        private readonly struct POINT(int x, int y)
        {
            public readonly int X = x;
            public readonly int Y = y;
        }

        [DllImport("user32.dll")]
        private static extern IntPtr MonitorFromPoint(POINT pt, uint flags);

        [DllImport("shcore.dll")]
        private static extern int GetDpiForMonitor(IntPtr monitor, int dpiType, out uint dpiX, out uint dpiY);

        [DllImport("dwmapi.dll")]
        public static extern int DwmSetWindowAttribute(IntPtr hwnd, int attribute, ref int value, int size);

        /// <summary>Effective DPI of the monitor at <paramref name="point"/>, else <paramref name="fallback"/>.</summary>
        public static int DpiAt(Point point, int fallback)
        {
            try
            {
                var monitor = MonitorFromPoint(new POINT(point.X, point.Y), 2 /* MONITOR_DEFAULTTONEAREST */);
                if (GetDpiForMonitor(monitor, 0 /* MDT_EFFECTIVE_DPI */, out var dpiX, out _) == 0 && dpiX > 0)
                    return (int)dpiX;
            }
            catch (Exception ex) when (ex is DllNotFoundException or EntryPointNotFoundException)
            {
                // Fall through.
            }
            return fallback;
        }
    }
}
