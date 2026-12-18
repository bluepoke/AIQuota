using System.Diagnostics;

namespace AIQuota;

/// <summary>The folder in <c>%TEMP%</c> that an update is downloaded to and installed from (see
/// <see cref="SelfUpdater"/>).</summary>
internal static class UpdateFolder
{
    private const string Prefix = "AIQuota-update-";

    /// <summary>Creates a new one in <paramref name="tempDirectory"/> and returns its path.</summary>
    public static string Create(string tempDirectory)
    {
        var path = Path.Combine(tempDirectory, Prefix + Guid.NewGuid());
        Directory.CreateDirectory(path);
        return path;
    }

    /// <summary>Removes those that earlier updates left behind in <paramref
    /// name="tempDirectory"/>. One that's still in use is left for the next time.</summary>
    public static void RemoveAll(string tempDirectory)
    {
        try
        {
            foreach (var path in Directory.EnumerateDirectories(tempDirectory, Prefix + "*"))
            {
                if (Guid.TryParse(Path.GetFileName(path)[Prefix.Length..], out _))
                    Remove(path);
            }
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not look for old update folders in {tempDirectory}: {ex.Message}");
        }
    }

    /// <summary>Deletes the folder, unless it's in use.</summary>
    public static void Remove(string path)
    {
        try
        {
            Directory.Delete(path, recursive: true);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not delete {path}: {ex.Message}");
        }
    }
}
