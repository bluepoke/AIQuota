using AIQuota.History;
using Xunit;

namespace AIQuota.Tests;

public sealed class JsonlUsageHistoryTest : IDisposable
{
    private const string Account = "account-1";
    private static readonly DateTimeOffset Monday = new(2026, 12, 7, 9, 0, 0, TimeSpan.Zero);
    private static readonly DateTimeOffset WeekReset = Monday.AddDays(6);

    private readonly string _directory = Directory.CreateTempSubdirectory("AIQuota-test-").FullName;
    private DateTimeOffset _now = Monday;

    public void Dispose() => Directory.Delete(_directory, recursive: true);

    /// <summary>E.g. a virus scanner or a backup has the file open while the app starts.</summary>
    [Fact]
    public void DaysSurviveWhenTheFileIsLockedWhileLoading()
    {
        var before = OpenHistory();
        Record(before, Monday, week: 10);
        Record(before, Monday.AddHours(3), week: 22);              // Monday: 12 points
        Record(before, Monday.AddDays(1), week: 25);               // Tuesday: 3 points

        JsonlUsageHistory history;
        using (LockDailyFile())
        {
            history = OpenHistory();
            Record(history, Monday.AddDays(1).AddHours(2), week: 30);  // Tuesday: 5 more
        }
        Record(history, Monday.AddDays(1).AddHours(4), week: 31);      // Tuesday: 1 more
        Record(history, Monday.AddDays(2).AddHours(5), week: 38);      // Wednesday: 7 points; compacts

        Assert.Equal([12, 9, 7], OpenHistory().DailyUsage.Select(d => d.WeekPoints));
    }

    [Fact]
    public void ADayIsAddedLaterWhenTheFileStayedLockedUntilTheAppExited()
    {
        var before = OpenHistory();
        Record(before, Monday, week: 10);
        Record(before, Monday.AddHours(3), week: 22);              // Monday: 12 points

        using (LockDailyFile())
        {
            var history = OpenHistory();
            Record(history, Monday.AddDays(1), week: 25);          // Tuesday: 3 points
            Record(history, Monday.AddDays(1).AddHours(2), week: 30);  // and 5 more
        }

        Assert.Equal([12, 8], OpenHistory().DailyUsage.Select(d => d.WeekPoints));
        Assert.Equal([12, 8], OpenHistory().DailyUsage.Select(d => d.WeekPoints));
    }

    [Fact]
    public void TheRestOfAPartlySavedDayIsAddedLater()
    {
        var before = OpenHistory();
        Record(before, Monday, week: 10);
        Record(before, Monday.AddHours(3), week: 22);              // Monday: 12 points

        using (LockDailyFile())
            Record(OpenHistory(), Monday.AddHours(6), week: 42);   // Monday: 20 more

        Assert.Equal([32], OpenHistory().DailyUsage.Select(d => d.WeekPoints));
    }

    [Fact]
    public void AMissedDayIsAddedEvenIfTheNextStartFindsTheFileLockedToo()
    {
        var before = OpenHistory();
        Record(before, Monday, week: 10);
        Record(before, Monday.AddHours(3), week: 22);              // Monday: 12 points
        using (LockDailyFile())
            Record(OpenHistory(), Monday.AddDays(1), week: 30);    // Tuesday: 8 points

        JsonlUsageHistory history;
        using (LockDailyFile())
            history = OpenHistory();
        Record(history, Monday.AddDays(2), week: 35);              // Wednesday: 5 points

        Assert.Equal([12, 8, 5], OpenHistory().DailyUsage.Select(d => d.WeekPoints));
    }

    private JsonlUsageHistory OpenHistory()
    {
        var history = new JsonlUsageHistory(_directory, () => _now, TimeZoneInfo.Utc);
        history.SetAccount(Account);
        return history;
    }

    private void Record(JsonlUsageHistory history, DateTimeOffset time, double week)
    {
        _now = time;
        history.Append(new UsageHistoryRecord(time, Session: 0, SessionResetsAt: null, week, WeekReset));
    }

    private FileStream LockDailyFile() =>
        new(Assert.Single(Directory.GetFiles(_directory, "*.daily.jsonl")), FileMode.Open, FileAccess.ReadWrite, FileShare.None);
}
