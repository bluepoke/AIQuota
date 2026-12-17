using Xunit;

namespace AIQuota.Tests;

/// <summary>The full-screen overview's (#26) layout: how the accounts are arranged.</summary>
public class OverviewLayoutTest
{
    [Theory]
    [InlineData(1, 1, 1)] // one account fills the monitor
    [InlineData(2, 2, 1)] // side by side
    [InlineData(3, 3, 1)] // three columns
    [InlineData(4, 2, 2)] // one per quadrant
    [InlineData(5, 3, 2)]
    [InlineData(6, 3, 2)]
    [InlineData(7, 3, 3)]
    [InlineData(9, 3, 3)]
    [InlineData(10, 4, 3)]
    public void ArrangesTheAccounts(int count, int columns, int rows)
    {
        Assert.Equal((columns, rows), OverviewLayout.Grid(count));
    }

    [Fact]
    public void ZeroAccountsStillGetOneTile()
    {
        Assert.Equal((1, 1), OverviewLayout.Grid(0));
    }
}
