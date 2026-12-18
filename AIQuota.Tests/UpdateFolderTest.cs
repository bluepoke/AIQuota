using Xunit;

namespace AIQuota.Tests;

public sealed class UpdateFolderTest : IDisposable
{
    private readonly string _temp = Directory.CreateTempSubdirectory("AIQuota-test-").FullName;

    public void Dispose() => Directory.Delete(_temp, recursive: true);

    [Fact]
    public void RemovesWhatEarlierUpdatesLeftBehind()
    {
        var folder = UpdateFolder.Create(_temp);
        File.WriteAllText(Path.Combine(folder, "update.zip"), "zip");
        Directory.CreateDirectory(Path.Combine(folder, "extracted"));
        File.WriteAllText(Path.Combine(folder, "extracted", "AIQuota.exe"), "exe");
        UpdateFolder.Create(_temp);

        UpdateFolder.RemoveAll(_temp);

        Assert.Empty(Directory.GetFileSystemEntries(_temp));
    }

    /// <summary>The user's %TEMP% is full of other programs' files.</summary>
    [Fact]
    public void TouchesNothingElse()
    {
        string[] others = [Path.Combine(_temp, "AIQuota-update-notes"), Path.Combine(_temp, "Other-" + Guid.NewGuid()), Path.Combine(_temp, "AIQuota")];
        foreach (var other in others)
            Directory.CreateDirectory(other);
        var file = Path.Combine(_temp, "AIQuota-update-" + Guid.NewGuid());
        File.WriteAllText(file, "a file, not a folder");

        UpdateFolder.RemoveAll(_temp);

        Assert.Equal(others.Append(file).Order(), Directory.GetFileSystemEntries(_temp).Order());
    }

    /// <summary>E.g. the script of the update that has just started the app again.</summary>
    [WindowsFact]
    public void AFolderInUseDoesntKeepTheOthers()
    {
        var inUse = UpdateFolder.Create(_temp);
        for (var i = 0; i < 3; i++)
            UpdateFolder.Create(_temp);

        using (new FileStream(Path.Combine(inUse, "update.log"), FileMode.Create, FileAccess.Write, FileShare.None))
            UpdateFolder.RemoveAll(_temp);

        Assert.Equal([inUse], Directory.GetDirectories(_temp));
    }

    private sealed class WindowsFactAttribute : FactAttribute
    {
        public WindowsFactAttribute()
        {
            if (!OperatingSystem.IsWindows())
                Skip = "Only Windows refuses to delete open files.";
        }
    }
}
