using System.Net;
using System.Net.Sockets;
using System.Text;

namespace AIQuota.Auth;

public sealed record AuthCodeResult(string? Code, string? State, string? Error);

/// <summary>
/// Minimal raw-socket HTTP listener for the OAuth loopback redirect. Deliberately
/// uses TcpListener rather than HttpListener: HttpListener's http.sys URL prefixes
/// can require a URL ACL reservation (admin rights) on some Windows configurations,
/// while binding a plain socket to 127.0.0.1 never does.
/// </summary>
public sealed class LoopbackListener : IDisposable
{
    /// <summary>How long a connection gets to send its request; a browser on the same
    /// machine needs milliseconds.</summary>
    private static readonly TimeSpan ConnectionTimeout = TimeSpan.FromSeconds(2);

    private readonly TcpListener _listener;
    public int Port { get; }

    private LoopbackListener(TcpListener listener, int port)
    {
        _listener = listener;
        Port = port;
    }

    /// <summary>Listens on the first of <paramref name="candidatePorts"/> that's free; null
    /// if none is.</summary>
    public static LoopbackListener? BindFirstAvailable(IEnumerable<int> candidatePorts)
    {
        foreach (var port in candidatePorts)
        {
            try
            {
                var listener = new TcpListener(IPAddress.Loopback, port);
                listener.Start();
                return new LoopbackListener(listener, ((IPEndPoint)listener.LocalEndpoint).Port);
            }
            catch (SocketException)
            {
                // Port already in use - try the next candidate.
            }
        }

        return null;
    }

    /// <summary>Waits for the redirect to <c>/callback</c>. Other requests (e.g. for a
    /// favicon) are answered with 404, and a connection that sends nothing within <see
    /// cref="ConnectionTimeout"/> - browsers open some in advance - is dropped.</summary>
    /// <param name="describe">Heading and text of the page the browser then shows.</param>
    public async Task<AuthCodeResult> WaitForRedirectAsync(
        Func<AuthCodeResult, (string Heading, string Text)> describe, CancellationToken cancellationToken)
    {
        while (true)
        {
            using var client = await _listener.AcceptTcpClientAsync(cancellationToken);
            using var connection = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
            connection.CancelAfter(ConnectionTimeout);
            AuthCodeResult? result = null;
            try
            {
                using var stream = client.GetStream();
                result = await ReadRedirectAsync(stream, connection.Token);
                if (result is null)
                {
                    await RespondAsync(stream, "404 Not Found", "", connection.Token);
                }
                else
                {
                    var (heading, text) = describe(result);
                    await RespondAsync(stream, "200 OK",
                        $"<html><body style='font-family:sans-serif'><h2>{WebUtility.HtmlEncode(heading)}</h2><p>{WebUtility.HtmlEncode(text)}</p></body></html>",
                        connection.Token);
                }
            }
            catch (Exception ex) when (ex is IOException || (ex is OperationCanceledException && !cancellationToken.IsCancellationRequested))
            {
                // This connection is of no use. A redirect that was already read counts anyway.
            }
            if (result is not null)
                return result;
        }
    }

    /// <summary>The redirect's parameters, or null for any other request.</summary>
    private static async Task<AuthCodeResult?> ReadRedirectAsync(NetworkStream stream, CancellationToken cancellationToken)
    {
        // Expect: "GET /callback?code=...&state=... HTTP/1.1"
        var parts = (await ReadLineAsync(stream, cancellationToken) ?? "").Split(' ');
        var target = (parts.Length >= 2 ? parts[1] : "").Split('?', 2);

        // Drain remaining headers so the client doesn't see a connection reset.
        while (!string.IsNullOrEmpty(await ReadLineAsync(stream, cancellationToken))) { }

        if (target[0] != "/callback")
            return null;
        var parsed = ParseQueryString(target.Length > 1 ? target[1] : "");
        return new AuthCodeResult(
            parsed.GetValueOrDefault("code"),
            parsed.GetValueOrDefault("state"),
            parsed.GetValueOrDefault("error"));
    }

    private static async Task RespondAsync(NetworkStream stream, string status, string body, CancellationToken cancellationToken)
    {
        var bodyBytes = Encoding.UTF8.GetBytes(body);
        var head = Encoding.ASCII.GetBytes(
            $"HTTP/1.1 {status}\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            $"Content-Length: {bodyBytes.Length}\r\n" +
            "Connection: close\r\n\r\n");
        await stream.WriteAsync(head, cancellationToken);
        await stream.WriteAsync(bodyBytes, cancellationToken);
    }

    private static Dictionary<string, string> ParseQueryString(string query)
    {
        var result = new Dictionary<string, string>();
        foreach (var pair in query.Split('&', StringSplitOptions.RemoveEmptyEntries))
        {
            var idx = pair.IndexOf('=');
            var key = idx >= 0 ? pair[..idx] : pair;
            var value = idx >= 0 ? pair[(idx + 1)..] : "";
            result[Uri.UnescapeDataString(key)] = Uri.UnescapeDataString(value.Replace('+', ' '));
        }
        return result;
    }

    private static async Task<string?> ReadLineAsync(NetworkStream stream, CancellationToken cancellationToken)
    {
        var buffer = new List<byte>();
        var single = new byte[1];
        while (true)
        {
            var read = await stream.ReadAsync(single.AsMemory(0, 1), cancellationToken);
            if (read == 0)
                return buffer.Count == 0 ? null : Encoding.ASCII.GetString(buffer.ToArray());
            if (single[0] == '\n')
            {
                if (buffer.Count > 0 && buffer[^1] == '\r')
                    buffer.RemoveAt(buffer.Count - 1);
                return Encoding.ASCII.GetString(buffer.ToArray());
            }
            buffer.Add(single[0]);
        }
    }

    public void Dispose() => _listener.Stop();
}
