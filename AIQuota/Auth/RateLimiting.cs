using System.Net;

namespace AIQuota.Auth;

/// <summary>Reading a 429 answer - the same for the usage endpoint and the token refresh.</summary>
public static class RateLimiting
{
    /// <summary>The wait a response asks for in its <c>Retry-After</c> header, given as a
    /// number of seconds or a date; null without one or if it's already over.</summary>
    public static TimeSpan? RetryAfterOf(HttpResponseMessage response)
    {
        var wait = response.Headers.RetryAfter switch
        {
            { Delta: { } delta } => delta,
            { Date: { } date } => date - DateTimeOffset.UtcNow,
            _ => (TimeSpan?)null,
        };
        return wait > TimeSpan.Zero ? wait : null;
    }
}

/// <summary>A request was answered with 429. An <see cref="HttpRequestException"/>, so a
/// caller that doesn't care treats it like any other network error.</summary>
public sealed class RateLimitedException(TimeSpan? retryAfter) : HttpRequestException("HTTP 429", null, HttpStatusCode.TooManyRequests)
{
    public TimeSpan? RetryAfter { get; } = retryAfter;
}
