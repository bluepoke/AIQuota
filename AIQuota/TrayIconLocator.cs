using System.Drawing;
using System.Reflection;
using System.Runtime.InteropServices;

namespace AIQuota;

/// <summary>Where a tray icon is on the screen, for opening the flyout next to it when it
/// wasn't the icon that was clicked (#9).</summary>
internal static class TrayIconLocator
{
    /// <summary>The middle of the icon - or of the arrow it's hidden behind, if Windows says so -
    /// or null if that can't be found out.</summary>
    public static Point? CenterOf(NotifyIcon icon)
    {
        // NotifyIcon doesn't expose how it's registered with Windows.
        if (Field(icon, "_window") is not NativeWindow { Handle: not 0 } window || Field(icon, "_id") is not uint id)
            return null;

        var identifier = new NativeMethods.NOTIFYICONIDENTIFIER
        {
            Size = (uint)Marshal.SizeOf<NativeMethods.NOTIFYICONIDENTIFIER>(),
            Window = window.Handle,
            Id = id,
        };
        if (NativeMethods.Shell_NotifyIconGetRect(ref identifier, out var rect) != 0 || rect.Right <= rect.Left || rect.Bottom <= rect.Top)
            return null;

        var center = new Point((rect.Left + rect.Right) / 2, (rect.Top + rect.Bottom) / 2);
        return Screen.AllScreens.Any(s => s.Bounds.Contains(center)) ? center : null;
    }

    private static object? Field(NotifyIcon icon, string name) =>
        typeof(NotifyIcon).GetField(name, BindingFlags.NonPublic | BindingFlags.Instance)?.GetValue(icon);

    private static class NativeMethods
    {
        [StructLayout(LayoutKind.Sequential)]
        public struct NOTIFYICONIDENTIFIER
        {
            public uint Size;
            public IntPtr Window;
            public uint Id;
            public Guid Guid;
        }

        [StructLayout(LayoutKind.Sequential)]
        public struct RECT
        {
            public int Left, Top, Right, Bottom;
        }

        [DllImport("shell32.dll")]
        public static extern int Shell_NotifyIconGetRect(ref NOTIFYICONIDENTIFIER identifier, out RECT rect);
    }
}
