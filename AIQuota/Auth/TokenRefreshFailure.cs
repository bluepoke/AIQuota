using System.Net;

namespace AIQuota.Auth;

public enum TokenRefreshFailureKind
{
    /// <summary>The refresh token is no longer valid: the account needs a new login.</summary>
    Rejected,

    /// <summary>Too many requests: the sign-in is still good, ask again later.</summary>
    RateLimited,

    /// <summary>Anything else (server error, timeout, blocked on the way): the sign-in is
    /// kept, as after a network error.</summary>
    Temporary,
}

/// <summary>What an unsuccessful answer to a token refresh means for the account's sign-in.</summary>
/// <param name="RetryAfter">How long the server asks to wait, if it says so.</param>
public sealed record TokenRefreshFailure(TokenRefreshFailureKind Kind, TimeSpan? RetryAfter = null)
{
    public static TokenRefreshFailure From(HttpResponseMessage response) => response.StatusCode switch
    {
        // "invalid_grant" is a 400 (RFC 6749, section 5.2).
        HttpStatusCode.BadRequest or HttpStatusCode.Unauthorized => new(TokenRefreshFailureKind.Rejected),
        HttpStatusCode.TooManyRequests => new(TokenRefreshFailureKind.RateLimited, RetryAfterOf(response)),
        _ => new(TokenRefreshFailureKind.Temporary),
    };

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
