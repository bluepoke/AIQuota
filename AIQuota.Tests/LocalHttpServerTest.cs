using System.Net;
using System.Net.Sockets;
using AIQuota.StreamDock;
using Xunit;

namespace AIQuota.Tests;

/// <summary>The Stream Dock bridge's port, with real connections on this machine.</summary>
public sealed class LocalHttpServerTest
{
    private static readonly TimeSpan Timeout = TimeSpan.FromSeconds(20);

    [Fact]
    public async Task AnswersRequestsWhileItRuns()
    {
        var port = FreePort();
        using var server = new LocalHttpServer(port, Reply("hello"));

        Assert.True(server.TryStart());

        Assert.Equal("hello", await Get(port));
    }

    /// <summary>Another program holds the port - the app has to be able to go on without.</summary>
    [Fact]
    public async Task StartsOnceAnotherProgramHasLeftThePort()
    {
        using var other = new TcpListener(IPAddress.Loopback, 0);
        other.Start();
        var port = ((IPEndPoint)other.LocalEndpoint).Port;
        using var server = new LocalHttpServer(port, Reply("hello"));

        Assert.False(server.TryStart());
        Assert.False(server.TryStart());
        other.Stop();

        Assert.True(server.TryStart());
        Assert.Equal("hello", await Get(port));
    }

    /// <summary>A second signed-in Windows user runs the app too.</summary>
    [Fact]
    public async Task StartsOnceAnotherInstanceHasStopped()
    {
        var port = FreePort();
        using var other = new LocalHttpServer(port, Reply("other"));
        using var server = new LocalHttpServer(port, Reply("hello"));
        Assert.True(other.TryStart());

        Assert.False(server.TryStart());
        Assert.Equal("other", await Get(port));
        other.Dispose();

        Assert.True(server.TryStart());
        Assert.Equal("hello", await Get(port));
    }

    [Fact]
    public void StartingAgainWhileItRunsChangesNothing()
    {
        using var server = new LocalHttpServer(FreePort(), Reply("hello"));
        Assert.True(server.TryStart());

        Assert.True(server.TryStart());
    }

    /// <summary>The setting is turned off while the port is in use.</summary>
    [Fact]
    public void CanBeStoppedWithoutHavingStarted()
    {
        using var other = new TcpListener(IPAddress.Loopback, 0);
        other.Start();
        var server = new LocalHttpServer(((IPEndPoint)other.LocalEndpoint).Port, Reply("hello"));
        Assert.False(server.TryStart());

        server.Dispose();
    }

    private static Func<HttpListenerContext, Task> Reply(string text) => async context =>
    {
        await context.Response.OutputStream.WriteAsync(System.Text.Encoding.UTF8.GetBytes(text));
        context.Response.Close();
    };

    private static async Task<string> Get(int port)
    {
        using var http = new HttpClient { Timeout = Timeout };
        return await http.GetStringAsync($"http://127.0.0.1:{port}/");
    }

    private static int FreePort()
    {
        using var listener = new TcpListener(IPAddress.Loopback, 0);
        listener.Start();
        return ((IPEndPoint)listener.LocalEndpoint).Port;
    }
}
