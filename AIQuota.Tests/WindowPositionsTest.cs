using System.Drawing;
using Xunit;

namespace AIQuota.Tests;

public class WindowPositionsTest
{
    private static readonly Rectangle Laptop = new(0, 0, 1920, 1200);
    private static readonly Rectangle DeskScreen = new(1920, -240, 2560, 1440);

    private static readonly string Docked = WindowPositions.LayoutOf([Laptop, DeskScreen]);
    private static readonly string Undocked = WindowPositions.LayoutOf([Laptop]);

    private readonly WindowPositions _positions = new();

    [Fact]
    public void HasNoPositionBeforeTheWindowWasPlaced()
    {
        Assert.Null(_positions.For(Docked));
    }

    [Fact]
    public void IsBackInItsPlaceAfterUndockingMovingAndDockingAgain()
    {
        _positions.Set(Docked, new Point(4000, 100));
        _positions.Set(Undocked, new Point(50, 60));

        Assert.Equal(new Point(4000, 100), _positions.For(Docked));
        Assert.Equal(new Point(50, 60), _positions.For(Undocked));
    }

    /// <summary>E.g. it was placed before positions were kept per arrangement.</summary>
    [Fact]
    public void IsBackInItsPlaceEvenIfItWasNeverMovedThere()
    {
        var positions = new WindowPositions(lastUsed: new Point(4000, 100));
        positions.Keep(Docked, new Point(4000, 100));
        positions.Set(Undocked, new Point(50, 60));

        Assert.Equal(new Point(4000, 100), positions.For(Docked));
    }

    [Fact]
    public void KeepingAPositionNeverReplacesTheOneTheUserChose()
    {
        _positions.Set(Docked, new Point(4000, 100));

        Assert.False(_positions.Keep(Docked, new Point(1, 2)));
        Assert.True(_positions.Keep(Undocked, new Point(1, 2)));

        Assert.Equal(new Point(4000, 100), _positions.For(Docked));
        Assert.Equal(new Point(4000, 100), _positions.LastUsed);
    }

    [Fact]
    public void StartsFromTheLastPositionInANewArrangement()
    {
        _positions.Set(Docked, new Point(4000, 100));

        Assert.Equal(new Point(4000, 100), _positions.For(Undocked));
    }

    /// <summary>Windows lists the monitors in no particular order.</summary>
    [Fact]
    public void TheOrderOfTheMonitorsDoesntMatter()
    {
        Assert.Equal(Docked, WindowPositions.LayoutOf([DeskScreen, Laptop]));
    }

    [Fact]
    public void AMonitorOnTheOtherSideIsAnotherArrangement()
    {
        Assert.NotEqual(Docked, WindowPositions.LayoutOf([Laptop, DeskScreen with { X = -2560 }]));
    }
}
