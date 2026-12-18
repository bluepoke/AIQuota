using Xunit;

namespace AIQuota.Tests;

public sealed class AtomicFileTest : IDisposable
{
    private readonly string _directory = Directory.CreateTempSubdirectory("AIQuota-test-").FullName;
    private string FilePath => Path.Combine(_directory, "token.dat");

    public void Dispose() => Directory.Delete(_directory, recursive: true);

    [Fact]
    public void ReplacesTheContentsAndLeavesNothingElseBehind()
    {
        File.WriteAllText(FilePath, "the previous, longer contents");

        AtomicFile.Write(FilePath, stream => stream.Write("new"u8));

        Assert.Equal("new", File.ReadAllText(FilePath));
        Assert.Equal([FilePath], Directory.GetFiles(_directory));
    }

    [Fact]
    public void AnInterruptedWriteKeepsThePreviousContents()
    {
        File.WriteAllText(FilePath, "previous");

        Assert.Throws<IOException>(() => AtomicFile.Write(FilePath, stream =>
        {
            stream.Write("half of the n"u8);
            stream.Flush();
            throw new IOException("disk full");
        }));

        Assert.Equal("previous", File.ReadAllText(FilePath));
    }
}
