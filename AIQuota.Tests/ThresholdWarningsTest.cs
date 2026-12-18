using Xunit;

namespace AIQuota.Tests;

public class ThresholdWarningsTest
{
    private static readonly DateTimeOffset Now = new(2026, 12, 18, 10, 0, 0, TimeSpan.Zero);
    private static readonly DateTimeOffset Reset = Now.AddHours(1);

    private readonly ThresholdWarnings _warnings = new(thresholdPercent: 90);

    [Fact]
    public void WarnsOnceFromTheThresholdOn()
    {
        Assert.False(_warnings.ShouldWarn("session", 89, Reset, Now));
        Assert.True(_warnings.ShouldWarn("session", 90, Reset, Now));
        Assert.False(_warnings.ShouldWarn("session", 97, Reset, Now));
    }

    [Fact]
    public void WarnsAgainAfterTheUsageWasBelowTheThreshold()
    {
        _warnings.ShouldWarn("session", 95, Reset, Now);
        _warnings.ShouldWarn("session", 10, Reset.AddHours(5), Now.AddHours(2));

        Assert.True(_warnings.ShouldWarn("session", 92, Reset.AddHours(5), Now.AddHours(5)));
    }

    /// <summary>The PC slept through the reset, so no fetch ever saw a low value.</summary>
    [Fact]
    public void WarnsAgainWhenTheNextWindowIsAlreadyAboveTheThreshold()
    {
        _warnings.ShouldWarn("session", 95, Reset, Now);

        Assert.True(_warnings.ShouldWarn("session", 91, Reset.AddHours(5), Now.AddHours(5)));
        Assert.False(_warnings.ShouldWarn("session", 93, Reset.AddHours(5), Now.AddHours(5.1)));
    }

    /// <summary>The API reports the same window's reset time with small differences, and
    /// sometimes moves it while the window is still running.</summary>
    [Theory]
    [InlineData(1)]
    [InlineData(45)]
    public void DoesntWarnAgainWhenTheResetTimeOfARunningWindowMoves(int minutes)
    {
        _warnings.ShouldWarn("session", 95, Reset, Now);

        Assert.False(_warnings.ShouldWarn("session", 96, Reset.AddMinutes(minutes), Now.AddMinutes(5)));
    }

    [Fact]
    public void WindowsAreIndependent()
    {
        _warnings.ShouldWarn("session", 95, Reset, Now);

        Assert.True(_warnings.ShouldWarn("week", 95, Reset, Now));
    }

    [Fact]
    public void ALimitThatWasNotReportedInBetweenIsWarnedAboutAgain()
    {
        _warnings.ShouldWarn("opus", 95, Reset, Now);
        _warnings.KeepOnly(["session", "week"]);

        Assert.True(_warnings.ShouldWarn("opus", 95, Reset, Now));
    }
}
