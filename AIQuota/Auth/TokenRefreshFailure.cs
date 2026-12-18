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
        HttpStatusCode.TooManyRequests => new(TokenRefreshFailureKind.RateLimited, RateLimiting.RetryAfterOf(response)),
        _ => new(TokenRefreshFailureKind.Temporary),
    };
}
