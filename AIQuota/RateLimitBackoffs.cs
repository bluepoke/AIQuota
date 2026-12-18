namespace AIQuota;

/// <summary>
/// Which accounts are waiting after being rate limited (429), and until when. Kept per account
/// (<see cref="Auth.SavedAccount.Key"/>) and regardless of whether it's the active one or
/// monitored in the background, so a wait only ever pauses its own account and goes on when
/// the user switches accounts (#18).
/// </summary>
internal sealed class RateLimitBackoffs(TimeSpan pollInterval)
{
    /// <summary>The longest wait after repeated rate limiting, unless the server asks for more.</summary>
    private static readonly TimeSpan MaxBackoff = TimeSpan.FromHours(1);

    /// <summary>A server's Retry-After is honoured up to this.</summary>
    private static readonly TimeSpan MaxRetryAfter = TimeSpan.FromHours(6);

    /// <summary>Per waiting account how often in a row it was rate limited, and until when it waits.</summary>
    private readonly Dictionary<string, (int Strikes, DateTimeOffset Until)> _waits = [];

    /// <summary>Takes in the result of a fetch: rate limited (with the <paramref
    /// name="retryAfter"/> the server asked for, if any), or anything else, which ends the wait.
    /// The wait is the longer of the server's and one that doubles each time in a row.</summary>
    public void Record(string accountKey, bool rateLimited, TimeSpan? retryAfter, DateTimeOffset now)
    {
        if (!rateLimited)
        {
            _waits.Remove(accountKey);
            return;
        }

        var strikes = _waits.GetValueOrDefault(accountKey).Strikes + 1;
        var wait = TimeSpan.FromTicks(Math.Min(MaxBackoff.Ticks, pollInterval.Ticks << Math.Min(strikes, 10)));
        if (retryAfter > wait)
            wait = retryAfter.Value < MaxRetryAfter ? retryAfter.Value : MaxRetryAfter;
        _waits[accountKey] = (strikes, now + wait);
    }

    /// <summary>Until when the account isn't to be fetched, or null if it isn't waiting.</summary>
    public DateTimeOffset? WaitingUntil(string accountKey, DateTimeOffset now) =>
        _waits.TryGetValue(accountKey, out var wait) && wait.Until > now ? wait.Until : null;

    /// <summary>Forgets a removed account.</summary>
    public void Remove(string accountKey) => _waits.Remove(accountKey);
}
