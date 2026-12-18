using System.Net;
using System.Net.Sockets;
using AIQuota.Auth;
using Xunit;

namespace AIQuota.Tests;

/// <summary>The login's redirect, over real connections on this machine.</summary>
public sealed class LoopbackListenerTest : IDisposable
{
    private readonly LoopbackListener _listener = LoopbackListener.BindFirstAvailable([0])!;
    private readonly CancellationTokenSource _timeout = new(TimeSpan.FromSeconds(20));

    public void Dispose()
    {
        _listener.Dispose();
        _timeout.Dispose();
    }

    [Fact]
    public async Task ReturnsTheCodeAndShowsThePage()
    {
        var redirect = WaitForRedirect();

        var page = await Get("/callback?code=abc&state=xyz");

        Assert.Equal(new AuthCodeResult("abc", "xyz", null), await redirect);
        Assert.Contains("<h2>Signed in</h2>", page);
    }

    /// <summary>Browsers open connections in advance that they may never use.</summary>
    [Fact]
    public async Task AnIdleConnectionDoesntHoldUpTheLogin()
    {
        var redirect = WaitForRedirect();
        using var idle = new TcpClient();
        await idle.ConnectAsync(IPAddress.Loopback, _listener.Port, _timeout.Token);

        await Get("/callback?code=abc&state=xyz");

        Assert.Equal("abc", (await redirect).Code);
    }

    [Fact]
    public async Task OtherRequestsDontEndTheLogin()
    {
        var redirect = WaitForRedirect();

        using var http = new HttpClient();
        using var favicon = await http.GetAsync($"http://127.0.0.1:{_listener.Port}/favicon.ico", _timeout.Token);
        await Get("/callback?code=abc&state=xyz");

        Assert.Equal(HttpStatusCode.NotFound, favicon.StatusCode);
        Assert.Equal("abc", (await redirect).Code);
    }

    [Fact]
    public async Task PassesOnThatTheUserDeclined()
    {
        var redirect = WaitForRedirect();

        await Get("/callback?error=access_denied&state=xyz");

        Assert.Equal(new AuthCodeResult(null, "xyz", "access_denied"), await redirect);
    }

    private Task<AuthCodeResult> WaitForRedirect() =>
        _listener.WaitForRedirectAsync(_ => ("Signed in", "You can close this page."), _timeout.Token);

    private async Task<string> Get(string target)
    {
        using var http = new HttpClient();
        return await http.GetStringAsync($"http://127.0.0.1:{_listener.Port}{target}", _timeout.Token);
    }
}
