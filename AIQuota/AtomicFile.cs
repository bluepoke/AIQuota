namespace AIQuota;

/// <summary>Replaces files without ever leaving a half-written one behind.</summary>
internal static class AtomicFile
{
    /// <summary>Replaces the contents of <paramref name="path"/> with what <paramref
    /// name="write"/> writes. If that fails, or the app is ended meanwhile, the previous
    /// contents stay: a temp file is written first and then moved over the original.</summary>
    public static void Write(string path, Action<Stream> write)
    {
        var tempPath = path + ".tmp";
        try
        {
            using (var stream = File.Create(tempPath))
            {
                write(stream);
                // On the disk before it replaces the original, also if the power fails.
                stream.Flush(flushToDisk: true);
            }
            File.Move(tempPath, path, overwrite: true);
        }
        catch
        {
            File.Delete(tempPath);
            throw;
        }
    }
}
