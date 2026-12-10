using System.Net;
using System.Text;
using System.Text.Json;

namespace AIQuota.StreamDock;

/// <summary>
/// Minimal localhost-only HTTP bridge so a Stream Dock plugin process (launched by
/// Mirabox/Soomfon's Stream Dock host app - see
/// https://github.com/MiraboxSpace/StreamDock-Plugin-SDK) can mirror the tray icon's usage
/// picture onto a physical deck key and trigger a refresh from a button press, without
/// AIQuota having to speak the deck's own WebSocket plugin protocol directly.
///
/// Bound to 127.0.0.1 only (never reachable from the network). Every request must also
/// carry the <see cref="ClientHeaderName"/> header: not a secret, but a browser tab can't
/// attach a custom header without triggering a CORS preflight, and this server never
/// answers OPTIONS with permissive CORS headers - so a malicious webpage's fetch() can't
/// reach these endpoints even though nothing here is otherwise authenticated. This keeps
/// out casual/drive-by requests, not a determined local attacker (who could already do
/// anything the logged-in user can do).
///
/// Endpoints - every one takes an optional <c>account</c> query parameter (a saved account's
/// <see cref="DeckAccount.Key"/>, #25); without it they act on the active account:
/// <list type="bullet">
/// <item><c>GET /status?style=…&amp;account=…</c>: the key image and the raw percentages.</item>
/// <item><c>POST /refresh?account=…</c>: fetches the account now.</item>
/// <item><c>GET /accounts</c>: the saved accounts, for the plugin's settings panel.</item>
/// </list>
/// </summary>
public sealed class StreamDockBridge : IDisposable
{
    /// <summary>Fixed by convention with the companion JavaScript plugin (streamdock-plugin/) -
    /// not user-configurable, since both sides would need to agree on it.</summary>
    public const int Port = 51477;

    private const string ClientHeaderName = "X-AIQuota-Client";

    private readonly HttpListener _listener = new();
    private readonly Func<string?, Task> _requestRefresh;
    private readonly Action<string> _accountRequested;
    private readonly SynchronizationContext _uiContext;
    private CancellationTokenSource? _cts;

    /// <param name="requestRefresh">Refreshes an account (null: the active one); run on the
    /// UI thread.</param>
    /// <param name="accountRequested">A key asked for this account by its key - so it's kept
    /// up to date while a key shows it; run on the UI thread.</param>
    public StreamDockBridge(Func<string?, Task> requestRefresh, Action<string> accountRequested, SynchronizationContext uiContext)
    {
        _requestRefresh = requestRefresh;
        _accountRequested = accountRequested;
        _uiContext = uiContext;
        _listener.Prefixes.Add($"http://127.0.0.1:{Port}/");
    }

    public bool IsRunning => _cts is not null;

    public void Start()
    {
        if (IsRunning)
            return;
        _cts = new CancellationTokenSource();
        _listener.Start();
        _ = AcceptLoopAsync(_cts.Token);
    }

    public void Stop()
    {
        if (_cts is not { } cts)
            return;
        _cts = null;
        cts.Cancel();
        _listener.Stop();
        cts.Dispose();
    }

    private async Task AcceptLoopAsync(CancellationToken cancellationToken)
    {
        while (!cancellationToken.IsCancellationRequested)
        {
            HttpListenerContext context;
            try
            {
                context = await _listener.GetContextAsync().WaitAsync(cancellationToken);
            }
            catch (Exception) when (cancellationToken.IsCancellationRequested)
            {
                return;
            }
            catch (HttpListenerException)
            {
                return;
            }
            catch (ObjectDisposedException)
            {
                return;
            }

            _ = HandleAsync(context);
        }
    }

    private async Task HandleAsync(HttpListenerContext context)
    {
        try
        {
            if (context.Request.Headers[ClientHeaderName] is null)
            {
                context.Response.StatusCode = (int)HttpStatusCode.Forbidden;
                context.Response.Close();
                return;
            }

            var path = context.Request.Url?.AbsolutePath;
            var account = context.Request.QueryString["account"] is { Length: > 0 } key ? key : null;
            if (context.Request.HttpMethod == "GET" && path == "/status")
            {
                if (account is not null)
                    _uiContext.Post(_ => _accountRequested(account), null);
                await WriteStatusAsync(context, account);
            }
            else if (context.Request.HttpMethod == "GET" && path == "/accounts")
            {
                await WriteJsonAsync(context, DeckStatusHolder.Current.Accounts.Select(a => new
                {
                    key = a.Key,
                    name = a.Name,
                    title = a.Title,
                    active = a.Active,
                }));
            }
            else if (context.Request.HttpMethod == "POST" && path == "/refresh")
            {
                _uiContext.Post(_ => _ = _requestRefresh(account), null);
                context.Response.StatusCode = (int)HttpStatusCode.Accepted;
                context.Response.Close();
            }
            else
            {
                context.Response.StatusCode = (int)HttpStatusCode.NotFound;
                context.Response.Close();
            }
        }
        catch (Exception)
        {
            try { context.Response.Abort(); } catch (Exception) { /* response already closed */ }
        }
    }

    /// <summary>The key image for the style and account asked for, the raw percentages (for
    /// the plugin's flashing), and the account's title (for a key that shows it).</summary>
    private static Task WriteStatusAsync(HttpListenerContext context, string? accountKey)
    {
        var snapshot = DeckStatusHolder.Current.Resolve(accountKey, out var account);
        var style = DeckKeyStyles.Parse(context.Request.QueryString["style"]);
        var imageBytes = DeckKeyRenderer.Render(snapshot, style);
        return WriteJsonAsync(context, new
        {
            loggedIn = snapshot.LoggedIn,
            accountRemoved = snapshot.AccountRemoved,
            accountTitle = account?.Title,
            sessionPercent = snapshot.SessionPercent,
            weeklyPercent = snapshot.WeeklyPercent,
            creditPercent = snapshot.CreditPercent,
            image = $"data:image/png;base64,{Convert.ToBase64String(imageBytes)}",
        });
    }

    private static async Task WriteJsonAsync(HttpListenerContext context, object value)
    {
        var json = JsonSerializer.Serialize(value);
        var bytes = Encoding.UTF8.GetBytes(json);
        context.Response.ContentType = "application/json";
        context.Response.ContentLength64 = bytes.Length;
        await context.Response.OutputStream.WriteAsync(bytes);
        context.Response.Close();
    }

    public void Dispose()
    {
        Stop();
        ((IDisposable)_listener).Dispose();
    }
}
