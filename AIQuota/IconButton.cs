using System.Drawing;

namespace AIQuota;

/// <summary>Flat button with a single glyph, as in the flyout, the mini dashboard and the
/// full-screen overview. It never becomes the window's default button: a flat button that is
/// the default draws a rectangle in its text colour despite BorderSize 0, which showed up
/// around the mini dashboard's close button once the window lost focus.</summary>
internal sealed class IconButton : Button
{
    // Segoe MDL2 Assets
    public const string BackGlyph = "\uE72B";
    public const string RefreshGlyph = "\uE72C";
    public const string FullScreenGlyph = "\uE740";
    public const string CalendarGlyph = "\uE787";
    public const string OpenInNewWindowGlyph = "\uE8A7";
    public const string CloseGlyph = "\uE8BB";

    public IconButton(string glyph)
    {
        Text = glyph;
        FlatStyle = FlatStyle.Flat;
        TabStop = true;
        UseVisualStyleBackColor = false;
        FlatAppearance.BorderSize = 0;
    }

    public override void NotifyDefault(bool value) => base.NotifyDefault(false);

    /// <summary>Colours the button for the current theme, on <paramref name="background"/>.</summary>
    public void ApplyColors(FlyoutPalette palette, Color background)
    {
        BackColor = background;
        ForeColor = palette.Text;
        FlatAppearance.MouseOverBackColor = palette.Hover;
        FlatAppearance.MouseDownBackColor = palette.Track;
        // Any border WinForms still draws (BorderSize 0 doesn't cover every state) blends in.
        FlatAppearance.BorderColor = background;
    }

    /// <summary>Says what the button does, as tooltip and for screen readers.</summary>
    public void Describe(string text, ToolTip toolTip)
    {
        AccessibleName = text;
        toolTip.SetToolTip(this, text);
    }
}
