using Microsoft.Win32;

namespace AIQuota;

/// <summary>An on/off setting in the registry, one DWORD under <c>HKCU</c>.</summary>
internal sealed class RegistrySwitch(string valueName, bool defaultValue, string keyPath = Preferences.KeyPath)
{
    public bool IsEnabled
    {
        get
        {
            using var key = Registry.CurrentUser.OpenSubKey(keyPath, writable: false);
            return key?.GetSwitch(valueName, defaultValue) ?? defaultValue;
        }
        set
        {
            using var key = Registry.CurrentUser.CreateSubKey(keyPath, writable: true);
            key.SetSwitch(valueName, value);
        }
    }
}

/// <summary>The on/off settings of the tray menu.</summary>
internal static class Preferences
{
    public const string KeyPath = @"Software\AIQuota";

    /// <summary>The accessibility mode (high-contrast greyscale palette, see <see
    /// cref="UsagePalette.Greyscale"/>). The mode is also on while Windows High Contrast is
    /// active, whatever is saved here.</summary>
    public static readonly RegistrySwitch AccessibilityMode = new("AccessibilityMode", defaultValue: false);

    /// <summary>Automatically checking for a new version.</summary>
    public static readonly RegistrySwitch CheckForNewVersion = new("CheckForNewVersion", defaultValue: true);

    /// <summary>The session countdown: the ring drawn around the tray icon, and the blocks on
    /// the Stream Dock's Session key.</summary>
    public static readonly RegistrySwitch SessionRing = new("ShowSessionRing", defaultValue: true);

    /// <summary>The pace markers: the week's on the tray icon and the Stream Dock keys, the
    /// session's and the week's in the windows, and the matching pace values in the texts. The
    /// value's name is from when there was only the week's.</summary>
    public static readonly RegistrySwitch PaceMarkers = new("ShowWeeklyPaceMarker", defaultValue: true);

    /// <summary>Whether the local Stream Dock bridge (<see cref="StreamDock.StreamDockBridge"/>)
    /// runs. Off by default since, unlike the others, this one opens a (loopback-only) HTTP
    /// port.</summary>
    public static readonly RegistrySwitch StreamDockBridge = new("EnableStreamDockBridge", defaultValue: false);

    /// <summary>One tray icon per monitored account instead of a single one (#18).</summary>
    public static readonly RegistrySwitch IconPerAccount = new("IconPerAccount", defaultValue: false, Auth.AccountStore.KeyPath);
}

/// <summary>How an on/off setting is stored in a registry value: a DWORD, 0 for off.</summary>
internal static class RegistrySwitchValues
{
    public static bool GetSwitch(this RegistryKey key, string valueName, bool defaultValue = false) =>
        key.GetValue(valueName) is int value ? value != 0 : defaultValue;

    public static void SetSwitch(this RegistryKey key, string valueName, bool enabled) =>
        key.SetValue(valueName, enabled ? 1 : 0, RegistryValueKind.DWord);
}
