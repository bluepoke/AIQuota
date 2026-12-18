using System.Drawing;
using System.Runtime.InteropServices;

namespace AIQuota;

/// <summary>Windows calls that several of the app's windows need.</summary>
internal static class WindowHelpers
{
    /// <summary>Effective DPI of the monitor at <paramref name="point"/>, else <paramref name="fallback"/>.</summary>
    public static int DpiAt(Point point, int fallback)
    {
        try
        {
            var monitor = NativeMethods.MonitorFromPoint(new NativeMethods.POINT(point.X, point.Y), 2 /* MONITOR_DEFAULTTONEAREST */);
            if (NativeMethods.GetDpiForMonitor(monitor, 0 /* MDT_EFFECTIVE_DPI */, out var dpiX, out _) == 0 && dpiX > 0)
                return (int)dpiX;
        }
        catch (Exception ex) when (ex is DllNotFoundException or EntryPointNotFoundException)
        {
            // Fall through.
        }
        return fallback;
    }

    /// <summary>Windows 11: rounds a borderless window's corners like the system flyouts.
    /// Windows 10 ignores this; such a window draws a plain 1px border there instead.</summary>
    public static void RoundCorners(IntPtr handle) =>
        SetAttribute(handle, 33 /* DWMWA_WINDOW_CORNER_PREFERENCE */, 2 /* DWMWCP_ROUND */);

    /// <summary>Dark title bar in the dark theme (Windows 10 2004+ / 11).</summary>
    public static void SetDarkTitleBar(IntPtr handle, bool dark) =>
        SetAttribute(handle, 20 /* DWMWA_USE_IMMERSIVE_DARK_MODE */, dark ? 1 : 0);

    private static void SetAttribute(IntPtr handle, int attribute, int value) =>
        _ = NativeMethods.DwmSetWindowAttribute(handle, attribute, ref value, sizeof(int));

    private static class NativeMethods
    {
        [StructLayout(LayoutKind.Sequential)]
        public readonly struct POINT(int x, int y)
        {
            public readonly int X = x;
            public readonly int Y = y;
        }

        [DllImport("user32.dll")]
        public static extern IntPtr MonitorFromPoint(POINT pt, uint flags);

        [DllImport("shcore.dll")]
        public static extern int GetDpiForMonitor(IntPtr monitor, int dpiType, out uint dpiX, out uint dpiY);

        [DllImport("dwmapi.dll")]
        public static extern int DwmSetWindowAttribute(IntPtr hwnd, int attribute, ref int value, int size);
    }
}
