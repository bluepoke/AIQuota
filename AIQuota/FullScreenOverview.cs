using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using AIQuota.Localization;

namespace AIQuota;

/// <summary>
/// The full-screen overview (#26): every monitored account at once, each laid out like the
/// Android app's detail screen (see <see cref="OverviewTileRenderer"/>). Opened from the mini
/// dashboard, it covers the monitor the mini dashboard is on entirely, taskbar included.
///
/// <list type="bullet">
/// <item>Layout: one account fills the monitor, 2 are side by side, 3 in three columns, 4 one
/// per quadrant, more in a grid. Each tile's cards are one below the other, as on the Android
/// detail screen, zoomed so they fit ("zoom to fit"). Cards of the same kind are in the same row
/// and equally tall in every tile (a tile without that card leaves its row empty), and the rows
/// are stretched to fill the height.</item>
/// <item>A click on a heatmap preview shows that account's yearly heatmap in place of the
/// overview, scaled to the monitor; Esc or ← returns. A click on a limit reset banner opens the
/// usage page in the browser, in front of the overview.</item>
/// <item>The right-click menu (also Shift+F10 or the context-menu key) picks the parts shown in
/// every tile (<see cref="OverviewSettings"/>), at least one; Refresh and Close are buttons in
/// the top-right corner and in the menu. Esc closes.</item>
/// <item>Never calls the API itself: it's fed by <see cref="UsageTrayContext"/> like the flyout
/// and repaints after every fetch; the countdowns tick every second.</item>
/// <item>A normal (not always-on-top) window with a taskbar button, so it can be reached with
/// Alt+Tab when the browser is in front.</item>
/// </list>
/// </summary>
internal sealed class FullScreenOverview : Form
{
    private const float TopBarHeight = 56f;
    private const float ButtonSize = 40f;
    private const float OuterPad = 24f;
    private const float TileGap = 32f;

    /// <summary>The width of a tile's column, in logical pixels: it starts at <see
    /// cref="StartColumnWidth"/> and grows (up to <see cref="MaxColumnWidth"/>) or shrinks (down
    /// to <see cref="MinColumnWidth"/>) to the tile's shape, so a wide tile isn't mostly empty.</summary>
    private const float MinColumnWidth = 360f;
    private const float StartColumnWidth = 420f;
    private const float MaxColumnWidth = 760f;
    private const float MinZoom = 0.3f;

    private readonly Func<OverviewState> _getState;
    private readonly Func<Task> _refresh;
    private readonly Action _openUsagePage;
    private readonly OverviewSettings _settings;
    private readonly Action<OverviewSettings> _save;
    private readonly Button _backButton;
    private readonly Button _refreshButton;
    private readonly Button _closeButton;
    private readonly ToolTip _toolTip = new();
    private readonly ContextMenuStrip _menu = new();
    private readonly System.Windows.Forms.Timer _clockTimer = new() { Interval = 1000 };
    private Icon? _icon;

    private OverviewState _state;
    private OverviewPalette _palette = OverviewPalette.For(SystemTheme.IsLightTaskbar(), greyscale: false);
    private UsagePalette _usage = UsagePalette.Standard(SystemTheme.IsLightTaskbar());
    private float _dpiScale = 1f;
    private int _ticks;

    /// <summary>The monitor the overview covers, by device name - kept across display changes.</summary>
    private string? _screenName;

    // Layout of the overview, from the last ApplyLayout.
    private int _columns = 1;
    private int _rows = 1;
    /// <summary>The tiles' rows of cards, with their heights in pixels - the same in every tile.</summary>
    private List<(OverviewSlot Slot, float Height)> _cardRows = [];
    private float _columnWidth = StartColumnWidth;
    private OverviewFonts? _tileFonts;
    private Font _titleFont = null!;
    private Font _iconFont = null!;
    private float _barFontScale;

    /// <summary>The account whose heatmap is shown in place of the overview, or null.</summary>
    private string? _heatmapKey;
    private DateOnly? _heatmapSelected;
    private float _heatmapZoom = 1f;
    private PointF _heatmapOrigin;
    private Font? _heatmapTitleFont;
    private Font? _heatmapLabelFont;
    private Font? _heatmapSmallFont;

    // Clickable areas and charts from the last paint, and what's under the cursor.
    private List<(RectangleF Bounds, string Key)> _heatmapPreviews = [];
    private List<RectangleF> _usagePageLinks = [];
    private List<WeekChartArea> _weekCharts = [];
    private (string Key, int Index)? _hoverBar;
    private RectangleF? _hoverArea;

    /// <param name="refresh">Refreshes every account shown.</param>
    /// <param name="save">Persists <paramref name="settings"/> after every change.</param>
    public FullScreenOverview(Func<OverviewState> getState, Func<Task> refresh, Action openUsagePage,
        OverviewSettings settings, Action<OverviewSettings> save)
    {
        _getState = getState;
        _refresh = refresh;
        _openUsagePage = openUsagePage;
        _settings = settings;
        _save = save;
        _state = getState();

        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        ShowInTaskbar = true;
        AutoScaleMode = AutoScaleMode.None;
        KeyPreview = true;
        Text = Strings.OverviewTitle;
        AccessibleName = Strings.OverviewTitle;
        SetStyle(ControlStyles.OptimizedDoubleBuffer | ControlStyles.AllPaintingInWmPaint |
                 ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);

        try
        {
            if (Environment.ProcessPath is { } exe)
                Icon = _icon = Icon.ExtractAssociatedIcon(exe);
        }
        catch (Exception ex) when (ex is ArgumentException or IOException)
        {
            // Keep the default icon.
        }

        _backButton = CreateButton(""); // Segoe MDL2 Assets "Back"
        _backButton.Click += (_, _) => ShowOverview();
        _refreshButton = CreateButton(""); // "Refresh"
        _refreshButton.Click += async (_, _) => await _refresh();
        _closeButton = CreateButton(""); // "ChromeClose"
        _closeButton.Click += (_, _) => Close();

        ContextMenuStrip = _menu;
        _menu.Opening += (_, _) => BuildMenu();
        _clockTimer.Tick += (_, _) => OnClockTick();
        Microsoft.Win32.SystemEvents.DisplaySettingsChanged += OnDisplaySettingsChanged;
    }

    private IconButton CreateButton(string glyph)
    {
        var button = new IconButton
        {
            Text = glyph,
            FlatStyle = FlatStyle.Flat,
            TabStop = true,
            UseVisualStyleBackColor = false,
        };
        button.FlatAppearance.BorderSize = 0;
        Controls.Add(button);
        return button;
    }

    // ---------------------------------------------------------------- showing & state

    /// <summary>Shows the overview covering <paramref name="screen"/> entirely.</summary>
    public void ShowOn(Screen screen)
    {
        _screenName = screen.DeviceName;
        _dpiScale = NativeMethods.DpiAt(new Point(screen.Bounds.Left + screen.Bounds.Width / 2, screen.Bounds.Top + screen.Bounds.Height / 2), DeviceDpi) / 96f;
        Bounds = screen.Bounds;
        UpdateState();
        Show();
        Activate();
        _clockTimer.Start();
    }

    /// <summary>Re-reads the state - after a fetch of any account, a setting or theme change.</summary>
    public void UpdateState()
    {
        _state = _getState();
        // The heatmap's account was removed or is no longer monitored: back to the overview.
        if (_heatmapKey is not null && _state.Accounts.All(a => a.Key != _heatmapKey))
            _heatmapKey = null;
        Text = Strings.OverviewTitle;
        AccessibleName = Strings.OverviewTitle;
        ApplyTheme();
        ApplyLayout();
        Invalidate();
    }

    private void OnClockTick()
    {
        if (!Visible)
            return;
        // Countdowns every second; everything else (offers that ended, "next fetch in") is
        // re-read every 30 seconds, like the mini dashboard.
        if (++_ticks % 30 == 0)
            UpdateState();
        else
            Invalidate();
    }

    private void ApplyTheme()
    {
        var light = SystemTheme.IsLightTaskbar();
        _palette = OverviewPalette.For(light, _state.Greyscale);
        _usage = UsagePalette.For(_state.Greyscale, light);
        BackColor = _palette.Screen;
    }

    private void OnDisplaySettingsChanged(object? sender, EventArgs e)
    {
        if (IsDisposed || !IsHandleCreated)
            return;
        BeginInvoke(() =>
        {
            var screen = Screen.AllScreens.FirstOrDefault(s => s.DeviceName == _screenName) ?? Screen.FromControl(this);
            _screenName = screen.DeviceName;
            Bounds = screen.Bounds;
            ApplyLayout();
            Invalidate();
        });
    }

    protected override void OnDpiChanged(DpiChangedEventArgs e)
    {
        // Stays on its monitor: keep covering it, only lay out for the new DPI.
        e.Cancel = true;
        base.OnDpiChanged(e);
        _dpiScale = e.DeviceDpiNew / 96f;
        ApplyLayout();
        Invalidate();
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        if (_titleFont is not null)
            ApplyLayout();
    }

    // ---------------------------------------------------------------- layout

    private float D(float logical) => logical * _dpiScale;

    private RectangleF ContentArea => RectangleF.FromLTRB(
        D(OuterPad), D(TopBarHeight) + D(OuterPad) / 2f, ClientSize.Width - D(OuterPad), ClientSize.Height - D(OuterPad));

    /// <summary>Lays out the top bar's buttons and, for the overview, the grid and the zoom
    /// that makes the tallest tile fit; for the heatmap, its zoom and position.</summary>
    private void ApplyLayout()
    {
        UpdateBarFonts();
        var buttonSize = (int)Math.Round(D(ButtonSize));
        var edge = (int)Math.Round((D(TopBarHeight) - buttonSize) / 2f);
        _closeButton.Bounds = new Rectangle(ClientSize.Width - edge - buttonSize, edge, buttonSize, buttonSize);
        _refreshButton.Bounds = new Rectangle(_closeButton.Left - buttonSize - (int)D(4f), edge, buttonSize, buttonSize);
        _backButton.Bounds = new Rectangle(edge, edge, buttonSize, buttonSize);
        _backButton.Visible = _heatmapKey is not null;
        _refreshButton.Visible = _heatmapKey is null;
        _refreshButton.Enabled = _state.CanRefresh;
        SetButton(_backButton, Strings.OverviewBack);
        SetButton(_refreshButton, Strings.OverviewRefreshAll);
        SetButton(_closeButton, Strings.OverviewClose);

        if (_heatmapKey is not null)
            LayoutHeatmap();
        else
            LayoutTiles();
        AccessibleDescription = DescribeForScreenReaders();
    }

    private void SetButton(Button button, string text)
    {
        button.AccessibleName = text;
        _toolTip.SetToolTip(button, text);
        button.BackColor = _palette.Screen;
        button.ForeColor = _palette.Card.Text;
        button.FlatAppearance.MouseOverBackColor = _palette.Card.Hover;
        button.FlatAppearance.MouseDownBackColor = _palette.Card.Track;
        button.FlatAppearance.BorderColor = _palette.Screen;
    }

    private void UpdateBarFonts()
    {
        if (_barFontScale == _dpiScale && _titleFont is not null)
            return;
        var (oldTitle, oldIcon) = (_titleFont, _iconFont);
        _titleFont = new Font("Segoe UI Semibold", D(15f), FontStyle.Regular, GraphicsUnit.Pixel);
        _iconFont = new Font("Segoe MDL2 Assets", D(16f), FontStyle.Regular, GraphicsUnit.Pixel);
        // The buttons get their new font before the old one is disposed (see UsageFlyout.UpdateFonts).
        foreach (var button in new[] { _backButton, _refreshButton, _closeButton })
            button.Font = _iconFont;
        _barFontScale = _dpiScale;
        oldTitle?.Dispose();
        oldIcon?.Dispose();
    }

    private SizeF TileSize
    {
        get
        {
            var area = ContentArea;
            var gap = D(TileGap);
            return new SizeF(
                Math.Max(1f, (area.Width - gap * (_columns - 1)) / _columns),
                Math.Max(1f, (area.Height - gap * (_rows - 1)) / _rows));
        }
    }

    /// <summary>Zoom to fit, with the cards one below the other: every kind of card gets a row
    /// as tall as its tallest card among the accounts, the same in every tile, so cards of the
    /// same kind line up and are equally large (a row stays empty in a tile without that card).
    /// The column width (wider while there's room) and the zoom make the rows fit the tiles'
    /// height; what's left of the height is spread over the rows by the same factor, so the
    /// cards fill it.</summary>
    private void LayoutTiles()
    {
        (_columns, _rows) = OverviewLayout.Grid(_state.Accounts.Count);
        var tile = TileSize;
        var now = DateTimeOffset.Now;

        // Per row the tallest card of that kind, at a column width, in the rows' order.
        List<(OverviewSlot Slot, float Height)> Rows(OverviewFonts fonts, float width)
        {
            var renderer = new OverviewTileRenderer(_palette, _usage, fonts);
            var heights = new Dictionary<OverviewSlot, float>();
            foreach (var account in _state.Accounts)
            {
                foreach (var (slot, height) in renderer.Measure(account, _settings.Parts, width, now))
                    heights[slot] = Math.Max(heights.GetValueOrDefault(slot), height);
            }
            return [.. heights.OrderBy(p => p.Key.Kind).ThenBy(p => p.Key.Index).Select(p => (p.Key, p.Value))];
        }

        float Total(OverviewFonts fonts, List<(OverviewSlot Slot, float Height)> rows) =>
            new OverviewTileRenderer(_palette, _usage, fonts).HeaderHeight + rows.Sum(r => r.Height)
            + (rows.Count - 1) * OverviewTileRenderer.CardGap * fonts.Scale;

        float zoom;
        using (var logical = new OverviewFonts(1f))
        {
            var startZoom = tile.Height / Total(logical, Rows(logical, StartColumnWidth));
            _columnWidth = Math.Clamp(tile.Width / startZoom, MinColumnWidth, MaxColumnWidth);
            zoom = Math.Min(tile.Width / _columnWidth, tile.Height / Total(logical, Rows(logical, _columnWidth)));
        }
        zoom = Math.Max(MinZoom, zoom);

        // Text doesn't scale exactly linearly (hinting, wrapping): measure again at the zoom and
        // shrink a little more if it's still too tall.
        var fonts = new OverviewFonts(zoom);
        var rows = Rows(fonts, _columnWidth * zoom);
        var total = Total(fonts, rows);
        if (total > tile.Height && zoom > MinZoom)
        {
            fonts.Dispose();
            zoom = Math.Max(MinZoom, zoom * tile.Height / total * 0.995f);
            fonts = new OverviewFonts(zoom);
            rows = Rows(fonts, _columnWidth * zoom);
            total = Total(fonts, rows);
        }

        // Fill the height: every row taller by the same factor.
        var cards = rows.Sum(r => r.Height);
        var factor = cards > 0f && total < tile.Height ? (cards + tile.Height - total) / cards : 1f;
        _cardRows = [.. rows.Select(r => (r.Slot, r.Height * factor))];
        _tileFonts?.Dispose();
        _tileFonts = fonts;
    }

    /// <summary>The heatmap view: the heatmap on a card, as large as fits below the top bar.</summary>
    private void LayoutHeatmap()
    {
        var area = ContentArea;
        var cardPad = 2 * D(OuterPad);
        _heatmapZoom = Math.Max(MinZoom, Math.Min((area.Width - cardPad) / HeatmapRenderer.LogicalWidth, (area.Height - cardPad) / HeatmapRenderer.LogicalHeight));
        var width = HeatmapRenderer.LogicalWidth * _heatmapZoom;
        var height = HeatmapRenderer.LogicalHeight * _heatmapZoom;
        _heatmapOrigin = new PointF(area.X + (area.Width - width) / 2f, area.Y + (area.Height - height) / 2f);

        var old = new[] { _heatmapTitleFont, _heatmapLabelFont, _heatmapSmallFont };
        _heatmapTitleFont = new Font("Segoe UI Semibold", 14f * _heatmapZoom, FontStyle.Regular, GraphicsUnit.Pixel);
        _heatmapLabelFont = new Font("Segoe UI", 11f * _heatmapZoom, FontStyle.Regular, GraphicsUnit.Pixel);
        _heatmapSmallFont = new Font("Segoe UI", 11f * _heatmapZoom, FontStyle.Regular, GraphicsUnit.Pixel);
        foreach (var font in old)
            font?.Dispose();
    }

    private OverviewAccount? HeatmapAccount => _state.Accounts.FirstOrDefault(a => a.Key == _heatmapKey);

    /// <summary>The heatmap view's renderer; <paramref name="hoverBounds"/>: where the
    /// highlighted day's value box must stay.</summary>
    private HeatmapRenderer? CreateHeatmapRenderer(RectangleF? hoverBounds = null) =>
        _heatmapTitleFont is null || _heatmapLabelFont is null || _heatmapSmallFont is null ? null
            : new(_palette.Card, _usage, _heatmapZoom, _heatmapTitleFont, _heatmapLabelFont, _heatmapSmallFont)
            {
                Origin = _heatmapOrigin,
                HoverBounds = hoverBounds,
            };

    private string DescribeForScreenReaders()
    {
        if (HeatmapAccount is { } account)
            return HeatmapRenderer.Describe(account.Heatmap, _heatmapSelected);
        var now = DateTimeOffset.Now;
        return string.Join(". ", _state.Accounts.Select(a => OverviewTileRenderer.Describe(a, now)));
    }

    // ---------------------------------------------------------------- views

    /// <summary>Shows the yearly heatmap of the account with <paramref name="key"/> in place
    /// of the overview.</summary>
    private void ShowHeatmap(string key)
    {
        _heatmapKey = key;
        _heatmapSelected = null;
        ClearHover();
        ApplyLayout();
        Invalidate();
        _backButton.Focus();
    }

    private void ShowOverview()
    {
        _heatmapKey = null;
        _heatmapSelected = null;
        ClearHover();
        ApplyLayout();
        Invalidate();
    }

    private void ClearHover()
    {
        _hoverBar = null;
        _hoverArea = null;
        Cursor = Cursors.Default;
    }

    // ---------------------------------------------------------------- painting

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(_palette.Screen);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        if (_usage.IsGreyscale)
            g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.AntiAliasGridFit;
        DrawAll(g);
    }

    /// <summary>Draws the whole window - also used by the screenshot tool.</summary>
    private void DrawAll(Graphics g)
    {
        // Top bar: the title (after the back button in the heatmap view).
        var titleLeft = _heatmapKey is null ? D(OuterPad) : _backButton.Right + D(8f);
        var title = _heatmapKey is null ? Strings.OverviewTitle : Strings.HeatmapTitle;
        UsageBarRenderer.DrawText(g, title, _titleFont, _palette.Card.Text,
            new RectangleF(titleLeft, 0, _refreshButton.Left - D(8f) - titleLeft, D(TopBarHeight)));

        if (_heatmapKey is not null && HeatmapAccount is { } account)
        {
            var card = RectangleF.Inflate(new RectangleF(_heatmapOrigin,
                new SizeF(HeatmapRenderer.LogicalWidth * _heatmapZoom, HeatmapRenderer.LogicalHeight * _heatmapZoom)), D(8f), D(8f));
            using (var path = UsageBarRenderer.RoundedRect(card, D(24f)))
            using (var fill = new SolidBrush(_palette.Card.Background))
            using (var border = new Pen(_palette.Card.Border, Math.Max(1f, D(1f))))
            {
                g.FillPath(fill, path);
                g.DrawPath(border, path);
            }
            CreateHeatmapRenderer(card)?.Draw(g, account.Heatmap, _heatmapSelected);
            return;
        }

        DrawTiles(g);
    }

    private void DrawTiles(Graphics g)
    {
        if (_tileFonts is not { } fonts)
            return;
        var renderer = new OverviewTileRenderer(_palette, _usage, fonts) { HoverBar = _hoverBar, HoverArea = _hoverArea };
        var area = ContentArea;
        var tile = TileSize;
        var gap = D(TileGap);
        var contentWidth = _columnWidth * fonts.Scale;
        var now = DateTimeOffset.Now;

        for (var i = 0; i < _state.Accounts.Count; i++)
        {
            var column = i % _columns;
            var row = i / _columns;
            var x = area.X + column * (tile.Width + gap);
            var y = area.Y + row * (tile.Height + gap);
            var previousClip = g.Clip;
            g.SetClip(new RectangleF(x, y, tile.Width, tile.Height));
            renderer.Draw(g, _state.Accounts[i], _settings.Parts, x + (tile.Width - contentWidth) / 2f, y, contentWidth, _cardRows, now);
            g.Clip = previousClip;
        }

        // Thin dividers between the tiles, in the middle of the gaps.
        using (var divider = new Pen(_palette.Card.Border, Math.Max(1f, D(1f))))
        {
            for (var column = 1; column < _columns; column++)
            {
                var x = area.X + column * (tile.Width + gap) - gap / 2f;
                g.DrawLine(divider, x, area.Top, x, area.Bottom);
            }
            for (var row = 1; row < _rows; row++)
            {
                var y = area.Y + row * (tile.Height + gap) - gap / 2f;
                g.DrawLine(divider, area.Left, y, area.Right, y);
            }
        }

        _heatmapPreviews = renderer.HeatmapPreviews;
        _usagePageLinks = renderer.UsagePageLinks;
        _weekCharts = renderer.WeekCharts;
    }

    // ---------------------------------------------------------------- mouse & keyboard

    protected override void OnMouseMove(MouseEventArgs e)
    {
        base.OnMouseMove(e);
        if (_heatmapKey is not null)
        {
            HighlightDay(CreateHeatmapRenderer()?.DayAt(e.Location));
            return;
        }

        (string Key, int Index)? bar = null;
        foreach (var chart in _weekCharts)
        {
            if (!chart.Plot.Contains(e.Location))
                continue;
            for (var i = 0; i < chart.Bars.Count; i++)
            {
                // The bar's column plus half the gap on each side.
                var column = chart.Bars[i];
                var gapHalf = i + 1 < chart.Bars.Count ? (chart.Bars[i + 1].Left - column.Right) / 2f : column.Width;
                if (e.X >= column.Left - gapHalf && e.X < column.Right + gapHalf)
                {
                    bar = (chart.Key, i);
                    break;
                }
            }
        }
        RectangleF? area = _heatmapPreviews.Select(p => (RectangleF?)p.Bounds).FirstOrDefault(r => r!.Value.Contains(e.Location))
            ?? _usagePageLinks.Select(r => (RectangleF?)r).FirstOrDefault(r => r!.Value.Contains(e.Location));

        if (bar != _hoverBar || area != _hoverArea)
        {
            _hoverBar = bar;
            _hoverArea = area;
            Cursor = area is null ? Cursors.Default : Cursors.Hand;
            Invalidate();
        }
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        if (_heatmapKey is not null)
        {
            HighlightDay(null);
            return;
        }
        if (_hoverBar is not null || _hoverArea is not null)
        {
            ClearHover();
            Invalidate();
        }
    }

    protected override void OnMouseClick(MouseEventArgs e)
    {
        base.OnMouseClick(e);
        if (e.Button != MouseButtons.Left || _heatmapKey is not null)
            return;
        foreach (var (bounds, key) in _heatmapPreviews)
        {
            if (bounds.Contains(e.Location))
            {
                ShowHeatmap(key);
                return;
            }
        }
        if (_usagePageLinks.Any(r => r.Contains(e.Location)))
            _openUsagePage();
    }

    private void HighlightDay(DateOnly? day)
    {
        if (day == _heatmapSelected)
            return;
        _heatmapSelected = day;
        AccessibleDescription = DescribeForScreenReaders();
        AccessibilityNotifyClients(AccessibleEvents.DescriptionChange, -1);
        Invalidate();
    }

    /// <summary>Esc: from the heatmap back to the overview, from the overview back to the mini
    /// dashboard. In the heatmap, the arrow keys move the highlighted day.</summary>
    protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
    {
        if (keyData == Keys.Escape)
        {
            if (_heatmapKey is not null)
                ShowOverview();
            else
                Close();
            return true;
        }
        if (_heatmapKey is not null)
        {
            var next = HeatmapRenderer.Step(_heatmapSelected, keyData, out var handled);
            if (handled)
            {
                HighlightDay(next);
                return true;
            }
        }
        return base.ProcessCmdKey(ref msg, keyData);
    }

    // ---------------------------------------------------------------- menu

    private void BuildMenu()
    {
        foreach (var item in _menu.Items.Cast<ToolStripItem>().ToList())
            item.Dispose();
        _menu.Items.Clear();

        if (_heatmapKey is not null)
        {
            _menu.Items.Add(new ToolStripMenuItem(Strings.OverviewBack, null, (_, _) => ShowOverview()));
        }
        else
        {
            _menu.Items.Add(new ToolStripMenuItem(Strings.OverviewParts) { Enabled = false });
            foreach (var part in OverviewSettings.AllParts)
            {
                var item = new ToolStripMenuItem(PartName(part)) { Checked = _settings.Parts.Contains(part) };
                item.Click += (_, _) => TogglePart(part);
                _menu.Items.Add(item);
            }
            _menu.Items.Add(new ToolStripSeparator());
            _menu.Items.Add(new ToolStripMenuItem(Strings.OverviewRefreshAll, null, async (_, _) => await _refresh()) { Enabled = _state.CanRefresh });
        }
        _menu.Items.Add(new ToolStripMenuItem(Strings.OverviewClose, null, (_, _) => Close()));
    }

    private static string PartName(OverviewPart part) => part switch
    {
        OverviewPart.Rings => Strings.OverviewPartRings,
        OverviewPart.FurtherLimits => Strings.OverviewPartFurtherLimits,
        OverviewPart.LimitResets => Strings.OverviewPartLimitResets,
        OverviewPart.WeekChart => Strings.OverviewPartWeekChart,
        _ => Strings.OverviewPartHeatmap,
    };

    /// <summary>Shows or hides a part in every tile - but never the last one that's shown.</summary>
    private void TogglePart(OverviewPart part)
    {
        if (_settings.Parts.Contains(part))
        {
            if (_settings.Parts.Count == 1)
                return;
            _settings.Parts.Remove(part);
        }
        else
        {
            _settings.Parts.Add(part);
        }
        _save(_settings);
        ClearHover();
        ApplyLayout();
        Invalidate();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            Microsoft.Win32.SystemEvents.DisplaySettingsChanged -= OnDisplaySettingsChanged;
            _clockTimer.Dispose();
            _toolTip.Dispose();
            _menu.Dispose();
            _tileFonts?.Dispose();
            _titleFont?.Dispose();
            _iconFont?.Dispose();
            _heatmapTitleFont?.Dispose();
            _heatmapLabelFont?.Dispose();
            _heatmapSmallFont?.Dispose();
            _icon?.Dispose();
        }
        base.Dispose(disposing);
    }

    /// <summary>Flat icon button that never becomes the window's default button (see
    /// <see cref="MiniDashboard"/>).</summary>
    private sealed class IconButton : Button
    {
        public override void NotifyDefault(bool value) => base.NotifyDefault(false);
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
