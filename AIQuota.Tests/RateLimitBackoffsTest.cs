using Xunit;

namespace AIQuota.Tests;

public class RateLimitBackoffsTest
{
    private static readonly DateTimeOffset Now = new(2026, 12, 18, 10, 0, 0, TimeSpan.Zero);

    private readonly RateLimitBackoffs _backoffs = new(pollInterval: TimeSpan.FromMinutes(5));

    [Fact]
    public void OnlyTheRateLimitedAccountWaits()
    {
        _backoffs.Record("private", rateLimited: true, retryAfter: TimeSpan.FromHours(2), Now);

        Assert.Equal(Now.AddHours(2), _backoffs.WaitingUntil("private", Now.AddMinutes(30)));
        Assert.Null(_backoffs.WaitingUntil("work", Now.AddMinutes(30)));
    }

    [Fact]
    public void ResultsOfOtherAccountsDontEndTheWait()
    {
        _backoffs.Record("private", rateLimited: true, retryAfter: TimeSpan.FromHours(2), Now);
        _backoffs.Record("work", rateLimited: false, retryAfter: null, Now.AddMinutes(1));

        Assert.Equal(Now.AddHours(2), _backoffs.WaitingUntil("private", Now.AddMinutes(30)));
    }

    [Fact]
    public void TheWaitIsOverInTime()
    {
        _backoffs.Record("private", rateLimited: true, retryAfter: TimeSpan.FromHours(2), Now);

        Assert.Null(_backoffs.WaitingUntil("private", Now.AddHours(2)));
    }

    [Fact]
    public void RepeatedRateLimitingDoublesTheWaitUpToAnHour()
    {
        var waits = new List<double>();
        for (var i = 0; i < 5; i++)
        {
            _backoffs.Record("private", rateLimited: true, retryAfter: null, Now);
            waits.Add((_backoffs.WaitingUntil("private", Now)!.Value - Now).TotalMinutes);
        }

        Assert.Equal([10, 20, 40, 60, 60], waits);
    }

    [Fact]
    public void ASuccessfulFetchStartsOver()
    {
        _backoffs.Record("private", rateLimited: true, retryAfter: null, Now);
        _backoffs.Record("private", rateLimited: true, retryAfter: null, Now);
        _backoffs.Record("private", rateLimited: false, retryAfter: null, Now);
        Assert.Null(_backoffs.WaitingUntil("private", Now));

        _backoffs.Record("private", rateLimited: true, retryAfter: null, Now);
        Assert.Equal(Now.AddMinutes(10), _backoffs.WaitingUntil("private", Now));
    }

    [Fact]
    public void AnExcessiveRetryAfterIsCutToSixHours()
    {
        _backoffs.Record("private", rateLimited: true, retryAfter: TimeSpan.FromDays(3), Now);

        Assert.Equal(Now.AddHours(6), _backoffs.WaitingUntil("private", Now));
    }
}
