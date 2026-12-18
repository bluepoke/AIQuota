using System.Net;

namespace AIQuota.StreamDock;

/// <summary>
/// Answers HTTP requests on one port of 127.0.0.1 - never reachable from the network. The port
/// may be taken, by another program or by the app of a second signed-in Windows user: starting
/// then fails without an exception and can be tried again at any time. Free of WinForms, so the
/// tests can link it.
/// </summary>
/// <param name="handle">Answers one request and closes its response; called on a background
/// thread and not waited for.</param>
internal sealed class LocalHttpServer(int port, Func<HttpListenerContext, Task> handle) : IDisposable
{
    private HttpListener? _listener;

    /// <summary>Starts listening, if it isn't already. False: the port can't be opened.</summary>
    public bool TryStart()
    {
        if (_listener is not null)
            return true;

        // A new one for every attempt: a listener that failed to start can't be used again.
        var listener = new HttpListener();
        listener.Prefixes.Add($"http://127.0.0.1:{port}/");
        try
        {
            listener.Start();
        }
        catch (HttpListenerException)
        {
            listener.Close();
            return false;
        }

        _listener = listener;
        _ = AcceptLoopAsync(listener);
        return true;
    }

    private async Task AcceptLoopAsync(HttpListener listener)
    {
        while (true)
        {
            HttpListenerContext context;
            try
            {
                context = await listener.GetContextAsync().ConfigureAwait(false);
            }
            // How a pending or new wait ends once the listener is closed.
            catch (Exception ex) when (ex is HttpListenerException or ObjectDisposedException or InvalidOperationException)
            {
                return;
            }

            _ = handle(context);
        }
    }

    /// <summary>Stops listening and frees the port.</summary>
    public void Dispose()
    {
        _listener?.Close();
        _listener = null;
    }
}
