using System.Text;
using Xunit;

namespace AIQuota.Tests;

public sealed class UpdateScriptTest : IDisposable
{
    private readonly string _directory = Directory.CreateTempSubdirectory("AIQuota-test-").FullName;

    private static readonly UpdateScriptTexts Texts = new(
        "AIQuota-Update", "Warten…", "Installieren…", "Installiert.", "Fertig.",
        "Konnte AIQuota.exe nicht ersetzen - geht's noch?", "Später erneut versuchen:", "Schließt in {0,2} Sekunde(n)... ");

    public void Dispose() => Directory.Delete(_directory, recursive: true);

    /// <summary>Windows PowerShell 5.1 reads a script without a byte order mark in the
    /// system's ANSI code page, which garbles a path like C:\Users\Jürgen.</summary>
    [Fact]
    public void ScriptIsMarkedAsUtf8SoPathsWithUmlautsSurvive()
    {
        var path = Path.Combine(_directory, "apply-update.ps1");

        UpdateScript.Write(path, new UpdateScriptParameters(
            4711, @"C:\Users\Jürgen\Temp\AIQuota.exe", @"C:\Users\Jürgen\AIQuota\AIQuota.exe", @"C:\Users\Jürgen\Temp",
            @"C:\Users\Jürgen\Temp\update.log", "--post-update", "https://example.com/releases/latest", Texts));

        var bytes = File.ReadAllBytes(path);
        Assert.Equal([0xEF, 0xBB, 0xBF], bytes[..3]);
        Assert.Contains(@"C:\Users\Jürgen\AIQuota\AIQuota.exe", Encoding.UTF8.GetString(bytes));
    }

    /// <summary>The script's window belongs to the app, so it speaks the app's language.</summary>
    [Fact]
    public void ScriptShowsTheGivenTexts()
    {
        var path = Path.Combine(_directory, "apply-update.ps1");

        UpdateScript.Write(path, new UpdateScriptParameters(
            4711, @"C:\Temp\AIQuota.exe", @"C:\AIQuota\AIQuota.exe", @"C:\Temp", @"C:\Temp\update.log",
            "--post-update", "https://example.com/releases/latest", Texts));

        var script = File.ReadAllText(path);
        Assert.Contains("WindowTitle = 'AIQuota-Update'", script);
        Assert.Contains("Write-Host 'Warten…'", script);
        Assert.Contains("Write-Host 'Installieren…'", script);
        Assert.Contains("Write-Host 'Installiert.'", script);
        Assert.Contains("Write-Host 'Fertig.'", script);
        Assert.Contains("Write-Host 'Konnte AIQuota.exe nicht ersetzen - geht''s noch?'", script);
        Assert.Contains("Write-Host 'Später erneut versuchen:'", script);
        Assert.Contains("'Schließt in {0,2} Sekunde(n)... ' -f $secondsLeft", script);
    }
}
