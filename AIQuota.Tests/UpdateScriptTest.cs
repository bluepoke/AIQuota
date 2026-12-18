using System.Text;
using Xunit;

namespace AIQuota.Tests;

public sealed class UpdateScriptTest : IDisposable
{
    private readonly string _directory = Directory.CreateTempSubdirectory("AIQuota-test-").FullName;

    public void Dispose() => Directory.Delete(_directory, recursive: true);

    /// <summary>Windows PowerShell 5.1 reads a script without a byte order mark in the
    /// system's ANSI code page, which garbles a path like C:\Users\Jürgen.</summary>
    [Fact]
    public void ScriptIsMarkedAsUtf8SoPathsWithUmlautsSurvive()
    {
        var path = Path.Combine(_directory, "apply-update.ps1");

        UpdateScript.Write(path, new UpdateScriptParameters(
            4711, @"C:\Users\Jürgen\Temp\AIQuota.exe", @"C:\Users\Jürgen\AIQuota\AIQuota.exe", @"C:\Users\Jürgen\Temp",
            @"C:\Users\Jürgen\Temp\update.log", "--post-update", "https://example.com/releases/latest"));

        var bytes = File.ReadAllBytes(path);
        Assert.Equal([0xEF, 0xBB, 0xBF], bytes[..3]);
        Assert.Contains(@"C:\Users\Jürgen\AIQuota\AIQuota.exe", Encoding.UTF8.GetString(bytes));
    }
}
