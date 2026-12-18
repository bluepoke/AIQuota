using System.Text;

namespace AIQuota;

/// <summary>What <see cref="UpdateScript"/> needs to know.</summary>
/// <param name="ProcessId">The running app's process, which has to exit before its exe can be
/// replaced - waiting for exactly that one instead of a fixed delay.</param>
/// <param name="SourceExe">The downloaded new exe.</param>
/// <param name="TargetExe">The installed exe, replaced and then started.</param>
/// <param name="RelaunchArgument">Passed to the exe when it's started again.</param>
/// <param name="ManualDownloadUrl">Shown when the exe couldn't be replaced.</param>
/// <param name="Texts">What the script's window says.</param>
internal sealed record UpdateScriptParameters(
    int ProcessId, string SourceExe, string TargetExe, string StagingDirectory, string LogPath,
    string RelaunchArgument, string ManualDownloadUrl, UpdateScriptTexts Texts);

/// <summary>The texts of the script's window, in the app's language.</summary>
/// <param name="Title">Window title and heading.</param>
/// <param name="Failed">The exe couldn't be replaced.</param>
/// <param name="RetryHint">Follows <paramref name="Failed"/>; the download address comes
/// after it.</param>
/// <param name="ClosingIn">Countdown until the window closes, with a placeholder for the
/// seconds left ("{0,2}").</param>
internal sealed record UpdateScriptTexts(
    string Title, string Waiting, string Installing, string Installed, string Complete,
    string Failed, string RetryHint, string ClosingIn);

/// <summary>The PowerShell helper script of <see cref="SelfUpdater"/>: waits for the app to
/// exit, replaces its exe and starts it again. Free of WinForms, so the tests can link it.</summary>
internal static class UpdateScript
{
    /// <summary>Writes the script as UTF-8 with a byte order mark: Windows PowerShell 5.1
    /// reads a script without one in the ANSI code page, which garbles paths with umlauts.</summary>
    public static void Write(string scriptPath, UpdateScriptParameters parameters) =>
        File.WriteAllText(scriptPath, Build(parameters), new UTF8Encoding(encoderShouldEmitUTF8Identifier: true));

    private static string Build(UpdateScriptParameters p)
    {
        return $$"""
            try { Start-Transcript -Path '{{Escape(p.LogPath)}}' -Append | Out-Null } catch {}
            $Host.UI.RawUI.WindowTitle = '{{Escape(p.Texts.Title)}}'
            # Not the folder that's deleted below - also because the app, when it's started
            # again, takes over this one as its own and would keep it in use.
            Set-Location $env:TEMP

            # A background tray app has no foreground window to hand off to, so Windows
            # often opens this new console behind everything else instead of on top.
            # Force it forward so it's actually visible.
            try {
                Add-Type -Name Win32ForceForeground -Namespace AIQuota -MemberDefinition '
                    [DllImport("kernel32.dll")] public static extern IntPtr GetConsoleWindow();
                    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
                    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
                '
                $consoleWindow = [AIQuota.Win32ForceForeground]::GetConsoleWindow()
                [AIQuota.Win32ForceForeground]::ShowWindow($consoleWindow, 9) | Out-Null # SW_RESTORE
                [AIQuota.Win32ForceForeground]::SetForegroundWindow($consoleWindow) | Out-Null
            } catch {}

            Write-Host '{{Escape(p.Texts.Title)}}'
            Write-Host '{{new string('-', p.Texts.Title.Length)}}'
            Write-Host '{{Escape(p.Texts.Waiting)}}'
            Wait-Process -Id {{p.ProcessId}} -Timeout 30 -ErrorAction SilentlyContinue

            Write-Host '{{Escape(p.Texts.Installing)}}'
            # Copied next to the installed exe first and then swapped: copying over it directly
            # would leave no working exe if it breaks off, e.g. on a full disk.
            $target = '{{Escape(p.TargetExe)}}'
            $copied = $false
            for ($i = 0; $i -lt 20; $i++) {
                try {
                    Copy-Item -LiteralPath '{{Escape(p.SourceExe)}}' -Destination "$target.new" -Force -ErrorAction Stop
                    Set-ItemProperty -LiteralPath $target -Name IsReadOnly -Value $false
                    # Fails while the app is still running - renaming its exe wouldn't.
                    [System.IO.File]::Open($target, 'Open', 'ReadWrite', 'None').Dispose()
                    Remove-Item -LiteralPath "$target.old" -Force -ErrorAction SilentlyContinue
                    [System.IO.File]::Move($target, "$target.old")
                    try {
                        [System.IO.File]::Move("$target.new", $target)
                    } catch {
                        [System.IO.File]::Move("$target.old", $target)
                        throw
                    }
                    $copied = $true
                    break
                } catch {
                    Start-Sleep -Milliseconds 500
                }
            }
            Remove-Item -LiteralPath "$target.new", "$target.old" -Force -ErrorAction SilentlyContinue

            if ($copied) {
                Write-Host '{{Escape(p.Texts.Installed)}}'
                Start-Process -FilePath $target -ArgumentList '{{p.RelaunchArgument}}'
                Write-Host '{{Escape(p.Texts.Complete)}}'
            } else {
                Write-Host '{{Escape(p.Texts.Failed)}}' -ForegroundColor Red
                Write-Host '{{Escape(p.Texts.RetryHint)}}'
                Write-Host '{{p.ManualDownloadUrl}}'
                # The app has already exited: bring the installed version back.
                Start-Process -FilePath $target -ArgumentList '{{p.RelaunchArgument}}'
            }

            # Before the countdown: most people close the window as soon as the app is back. The
            # transcript would keep its file in use.
            try { Stop-Transcript | Out-Null } catch {}
            Remove-Item -LiteralPath '{{Escape(p.StagingDirectory)}}' -Recurse -Force -ErrorAction SilentlyContinue

            Write-Host ''
            for ($secondsLeft = 20; $secondsLeft -ge 1; $secondsLeft--) {
                Write-Host -NoNewline ("`r" + ('{{Escape(p.Texts.ClosingIn)}}' -f $secondsLeft))
                Start-Sleep -Seconds 1
            }
            Write-Host ''
            """;
    }

    /// <summary>Doubles embedded single quotes, the escaping PowerShell expects inside a
    /// '...' literal (e.g. a Windows username with an apostrophe in the file path).</summary>
    private static string Escape(string value) => value.Replace("'", "''");
}
