using Xunit;

namespace AIQuota.Tests;

public class UsageWindowsTest
{
    private static readonly DateTimeOffset Reset = DateTimeOffset.Parse("2026-11-27T09:00:00Z");

    [Fact]
    public void TreatsResetTimesUpToTenMinutesApartAsTheSameWindow()
    {
        Assert.True(UsageWindows.SameWindow(Reset, Reset.AddMinutes(10)));
        Assert.True(UsageWindows.SameWindow(Reset.AddMinutes(10), Reset));
        Assert.False(UsageWindows.SameWindow(Reset, Reset.AddMinutes(11)));
    }

    [Fact]
    public void TreatsAMissingResetTimeAsAWindowOfItsOwn()
    {
        Assert.True(UsageWindows.SameWindow(null, null));
        Assert.False(UsageWindows.SameWindow(Reset, null));
    }
}
