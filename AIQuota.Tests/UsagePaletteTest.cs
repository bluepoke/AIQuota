using Xunit;

namespace AIQuota.Tests;

public class UsagePaletteTest
{
    private static readonly UsagePalette Palette = UsagePalette.Standard(isLight: false);

    [Fact]
    public void PicksTheLevelOfAWholePercentage()
    {
        Assert.Equal(Palette.Low, Palette.ForPercent(50));
        Assert.Equal(Palette.Medium, Palette.ForPercent(51));
        Assert.Equal(Palette.Medium, Palette.ForPercent(80));
        Assert.Equal(Palette.High, Palette.ForPercent(81));
    }

    /// <summary>The forecast chip says "80%" for 80.3, so it has the colour of 80%.</summary>
    [Fact]
    public void PicksTheLevelOfAForecastAsItsPercentageIsShown()
    {
        Assert.Equal(Palette.Medium, Palette.ForPercent(80.3));
        Assert.Equal(Palette.High, Palette.ForPercent(80.6));
        Assert.Equal(Palette.Low, Palette.ForPercent(50.4));
    }
}
