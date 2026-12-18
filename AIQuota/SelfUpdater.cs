using System.Diagnostics;
using System.IO.Compression;
using System.Runtime.InteropServices;

namespace AIQuota;

/// <summary>
/// Downloads a newer release zip, then hands off to a small detached PowerShell helper
/// that waits for this process to exit, replaces the running exe, and relaunches it.
///
/// The swap can't happen in-process: Windows keeps the running exe's file open for as
/// long as this process is alive, so nothing can overwrite it until after we exit. The
/// helper script is the standard workaround for a self-updating single-exe app with no
/// separate installer/updater binary.
/// </summary>
public static class SelfUpdater
{

    /// <summary>
    /// Downloads and extracts the update, then launches a helper script that will replace
    /// the running executable and restart it once this process exits. The caller is
    /// expected to exit the application right after this returns.
    /// </summary>
    public static async Task PrepareAsync(NewVersionInfo update, CancellationToken cancellationToken)
    {
        var currentExePath = Environment.ProcessPath
            ?? throw new InvalidOperationException("Could not determine the running executable's path.");

        var downloadUrl = update.AssetUrl
            ?? throw new InvalidOperationException("This release has no zip for this build.");

        var stagingDir = UpdateFolder.Create(Path.GetTempPath());
        try
        {
            await DownloadAndStartHelperAsync(downloadUrl, currentExePath, stagingDir, cancellationToken);
        }
        catch
        {
            // The helper, which would have deleted it, isn't running.
            UpdateFolder.Remove(stagingDir);
            throw;
        }
        TryBringHelperWindowToFront();
    }

    private static async Task DownloadAndStartHelperAsync(string downloadUrl, string currentExePath, string stagingDir, CancellationToken cancellationToken)
    {
        var zipPath = Path.Combine(stagingDir, "update.zip");
        var extractDir = Path.Combine(stagingDir, "extracted");

        using (var http = new HttpClient { Timeout = TimeSpan.FromMinutes(5) })
        {
            http.DefaultRequestHeaders.UserAgent.ParseAdd($"AIQuota/{AppInfo.Version}");
            using var response = await http.GetAsync(downloadUrl, HttpCompletionOption.ResponseHeadersRead, cancellationToken);
            response.EnsureSuccessStatusCode();
            await using var target = File.Create(zipPath);
            await response.Content.CopyToAsync(target, cancellationToken);
        }

        ZipFile.ExtractToDirectory(zipPath, extractDir);

        var newExePath = Directory.EnumerateFiles(extractDir, "AIQuota.exe", SearchOption.AllDirectories).FirstOrDefault()
            ?? throw new FileNotFoundException("The downloaded package doesn't contain AIQuota.exe.");

        var logPath = Path.Combine(stagingDir, "update.log");
        var scriptPath = Path.Combine(stagingDir, "apply-update.ps1");
        UpdateScript.Write(scriptPath, new UpdateScriptParameters(
            Environment.ProcessId, newExePath, currentExePath, stagingDir, logPath,
            Program.PostUpdateRelaunchArgument, $"{AppInfo.RepositoryUrl}/releases/latest"));

        Process helper;
        try
        {
            helper = Process.Start(new ProcessStartInfo("powershell.exe",
                $"-NoProfile -ExecutionPolicy Bypass -File \"{scriptPath}\"")
            {
                UseShellExecute = false,
                // Not the staging folder, which the script couldn't delete then.
                WorkingDirectory = Path.GetTempPath(),
            }) ?? throw new InvalidOperationException("powershell.exe did not start.");
        }
        catch (Exception ex) when (ex is not OperationCanceledException)
        {
            throw new InvalidOperationException(
                "Could not start the update helper (powershell.exe). Your system's security software may be blocking it.", ex);
        }

        // powershell.exe starting doesn't mean the script ran - security software can kill it
        // right after launch. Give it a moment and check, so a silent block surfaces as a
        // visible error instead of the app just disappearing with nothing having happened.
        await Task.Delay(1500, cancellationToken);
        if (helper.HasExited)
        {
            var log = File.Exists(logPath) ? File.ReadAllText(logPath).Trim() : null;
            var detail = string.IsNullOrEmpty(log) ? "" : $"\n\n{log}";
            throw new InvalidOperationException(
                $"The update helper closed immediately (exit code {helper.ExitCode}). " +
                $"Your system's security software may be blocking it.{detail}");
        }
    }

    /// <summary>
    /// A background tray app has no window of its own to hand focus off from, so Windows
    /// often leaves the new console sitting behind everything else instead of on top.
    /// PowerShell's own console has no visible window to bring forward on modern Windows:
    /// by default a new console is hosted as a tab inside Windows Terminal, and the classic
    /// "GetConsoleWindow" trick returns a null handle for a process attached to that kind of
    /// pseudo-console. So this looks for the actual top-level window from the outside -
    /// Windows Terminal if present (its default terminal since Windows 11), else classic
    /// conhost.exe - and forces that to the foreground instead. Best-effort: the update
    /// itself doesn't depend on this succeeding.
    /// </summary>
    private static void TryBringHelperWindowToFront()
    {
        try
        {
            var host = Process.GetProcessesByName("WindowsTerminal").FirstOrDefault(p => p.MainWindowHandle != IntPtr.Zero)
                ?? Process.GetProcessesByName("conhost").FirstOrDefault(p => p.MainWindowHandle != IntPtr.Zero);

            if (host is not null)
            {
                NativeMethods.ShowWindow(host.MainWindowHandle, NativeMethods.SW_RESTORE);
                NativeMethods.SetForegroundWindow(host.MainWindowHandle);
            }
        }
        catch (InvalidOperationException)
        {
            // A matched process may have exited between the lookup and the window calls.
        }
    }

    /// <summary>Whether the running build bundles the .NET runtime (self-contained) or uses
    /// the shared one installed on the machine (framework-dependent), so the update keeps the
    /// same variant. The exe's size no longer tells them apart reliably - the Windows SDK
    /// projection makes even the framework-dependent single-file exe ~25 MB. Instead: in a
    /// self-contained single-file app the core library is bundled (no file path, or one in
    /// the app's own folder); in a framework-dependent one it's loaded from the shared
    /// runtime's folder (e.g. C:\Program Files\dotnet\shared\Microsoft.NETCore.App\9.0.x).</summary>
    [System.Diagnostics.CodeAnalysis.UnconditionalSuppressMessage("SingleFile", "IL3000",
        Justification = "Intended: an empty location means the core library is bundled into the single-file exe, i.e. self-contained.")]
    internal static bool IsSelfContained()
    {
        var coreLibPath = typeof(object).Assembly.Location;
        return string.IsNullOrEmpty(coreLibPath)
            || coreLibPath.StartsWith(AppContext.BaseDirectory, StringComparison.OrdinalIgnoreCase);
    }

    private static class NativeMethods
    {
        public const int SW_RESTORE = 9;

        [DllImport("user32.dll")]
        public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

        [DllImport("user32.dll")]
        public static extern bool SetForegroundWindow(IntPtr hWnd);
    }
}
