using System.Net;
using System.Net.Http.Headers;
using AIQuota.Auth;
using Xunit;

namespace AIQuota.Tests;

public class TokenRefreshFailureTest
{
    [Theory]
    [InlineData(HttpStatusCode.BadRequest)] // {"error": "invalid_grant"}, RFC 6749 section 5.2
    [InlineData(HttpStatusCode.Unauthorized)]
    public void ARejectedRefreshTokenEndsTheSignIn(HttpStatusCode status)
    {
        Assert.Equal(TokenRefreshFailureKind.Rejected, FailureFor(status).Kind);
    }

    [Fact]
    public void RateLimitingKeepsTheSignInAndSaysHowLongToWait()
    {
        using var response = new HttpResponseMessage(HttpStatusCode.TooManyRequests);
        response.Headers.RetryAfter = new RetryConditionHeaderValue(TimeSpan.FromMinutes(10));

        var failure = TokenRefreshFailure.From(response);

        Assert.Equal(TokenRefreshFailureKind.RateLimited, failure.Kind);
        Assert.Equal(TimeSpan.FromMinutes(10), failure.RetryAfter);
    }

    [Theory]
    [InlineData(HttpStatusCode.RequestTimeout)]
    [InlineData(HttpStatusCode.Forbidden)]
    [InlineData(HttpStatusCode.InternalServerError)]
    [InlineData(HttpStatusCode.ServiceUnavailable)]
    public void AnyOtherErrorKeepsTheSignIn(HttpStatusCode status)
    {
        Assert.Equal(TokenRefreshFailureKind.Temporary, FailureFor(status).Kind);
    }

    private static TokenRefreshFailure FailureFor(HttpStatusCode status)
    {
        using var response = new HttpResponseMessage(status);
        return TokenRefreshFailure.From(response);
    }
}
