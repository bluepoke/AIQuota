using System.Text.Json;
using Xunit;

namespace AIQuota.Tests;

public class WindowsReleaseSelectorTest
{
    private const string Rid = "win-x64";

    private const string PluginZip = "AIQuota-2.1.0-streamdock-plugin.zip";
    private const string FrameworkDependentZip = "AIQuota-2.1.0-win-x64-framework-dependent.zip";
    private const string SelfContainedZip = "AIQuota-2.1.0-win-x64.zip";

    [Fact]
    public void PicksBothWindowsZipsOfTheRelease()
    {
        var selected = Select(
            Release("v2.1.0", PluginZip, FrameworkDependentZip, SelfContainedZip));

        Assert.NotNull(selected);
        Assert.Equal("2.1.0", selected.Version);
        Assert.Equal("https://github.com/bluepoke/AIQuota/releases/tag/v2.1.0", selected.ReleaseUrl);
        Assert.Equal(DownloadUrl("v2.1.0", SelfContainedZip), selected.SelfContainedAssetUrl);
        Assert.Equal(DownloadUrl("v2.1.0", FrameworkDependentZip), selected.FrameworkDependentAssetUrl);
    }

    /// <summary>The framework-dependent exe doesn't start on a PC without .NET, so a release
    /// without the running variant's zip can't be installed from within the app.</summary>
    [Fact]
    public void NeverOffersTheOtherVariantsZip()
    {
        var complete = Select(Release("v2.1.0", FrameworkDependentZip, SelfContainedZip))!;
        Assert.Equal(DownloadUrl("v2.1.0", SelfContainedZip), complete.AssetUrlFor(selfContained: true));
        Assert.Equal(DownloadUrl("v2.1.0", FrameworkDependentZip), complete.AssetUrlFor(selfContained: false));

        Assert.Null(Select(Release("v2.1.0", FrameworkDependentZip))!.AssetUrlFor(selfContained: true));
        Assert.Null(Select(Release("v2.1.0", SelfContainedZip))!.AssetUrlFor(selfContained: false));
    }

    public static TheoryData<string[]> AssetOrders()
    {
        var data = new TheoryData<string[]>();
        foreach (var order in Permutations([PluginZip, FrameworkDependentZip, SelfContainedZip,
                     "AIQuota-2.1.0-win-arm64.zip", "AIQuota-2.1.0-win-x64.msix"]))
            data.Add(order);
        return data;
    }

    [Theory]
    [MemberData(nameof(AssetOrders))]
    public void PicksTheRightZipsInAnyAssetOrder(string[] assetNames)
    {
        var selected = Select(Release("v2.1.0", assetNames));

        Assert.NotNull(selected);
        Assert.Equal(DownloadUrl("v2.1.0", SelfContainedZip), selected.SelfContainedAssetUrl);
        Assert.Equal(DownloadUrl("v2.1.0", FrameworkDependentZip), selected.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void ReleaseWithOnlyThePluginZipHasNoDownload()
    {
        var selected = Select(Release("v2.1.0", PluginZip));

        Assert.NotNull(selected);
        Assert.Equal("2.1.0", selected.Version);
        Assert.Null(selected.SelfContainedAssetUrl);
        Assert.Null(selected.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void ReleaseWithoutAssetsHasNoDownload()
    {
        var selected = Select(Release("v2.1.0"));

        Assert.NotNull(selected);
        Assert.Null(selected.SelfContainedAssetUrl);
        Assert.Null(selected.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void MissingFrameworkDependentZipLeavesOnlyThatUrlEmpty()
    {
        var selected = Select(Release("v2.1.0", PluginZip, SelfContainedZip));

        Assert.NotNull(selected);
        Assert.Equal(DownloadUrl("v2.1.0", SelfContainedZip), selected.SelfContainedAssetUrl);
        Assert.Null(selected.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void MissingSelfContainedZipIsNotReplacedByAnotherZip()
    {
        var selected = Select(Release("v2.1.0", PluginZip, FrameworkDependentZip));

        Assert.NotNull(selected);
        Assert.Null(selected.SelfContainedAssetUrl);
        Assert.Equal(DownloadUrl("v2.1.0", FrameworkDependentZip), selected.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void IgnoresZipsOfAnotherVersion()
    {
        // e.g. an asset re-uploaded by hand to the wrong release
        var selected = Select(Release("v2.1.0", "AIQuota-2.0.0-win-x64.zip", "AIQuota-2.0.0-win-x64-framework-dependent.zip"));

        Assert.NotNull(selected);
        Assert.Null(selected.SelfContainedAssetUrl);
        Assert.Null(selected.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void IgnoresZipsWithTheOldAppName()
    {
        var selected = Select(Release("v1.0.6", "ClaudeUsageTray-1.0.6-win-x64.zip"));

        Assert.NotNull(selected);
        Assert.Null(selected.SelfContainedAssetUrl);
    }

    [Fact]
    public void MatchesAssetNamesCaseInsensitively()
    {
        var selected = Select(Release("v2.1.0", "aiquota-2.1.0-WIN-X64.ZIP"));

        Assert.Equal(DownloadUrl("v2.1.0", "aiquota-2.1.0-WIN-X64.ZIP"), selected?.SelfContainedAssetUrl);
    }

    [Fact]
    public void PicksTheZipsOfTheRequestedRuntime()
    {
        var release = Release("v2.1.0", SelfContainedZip, FrameworkDependentZip,
            "AIQuota-2.1.0-win-arm64.zip", "AIQuota-2.1.0-win-arm64-framework-dependent.zip");

        var arm = SelectFor("win-arm64", release);

        Assert.NotNull(arm);
        Assert.Equal(DownloadUrl("v2.1.0", "AIQuota-2.1.0-win-arm64.zip"), arm.SelfContainedAssetUrl);
        Assert.Equal(DownloadUrl("v2.1.0", "AIQuota-2.1.0-win-arm64-framework-dependent.zip"), arm.FrameworkDependentAssetUrl);
    }

    [Fact]
    public void IgnoresAndroidReleaseEvenIfNewerAndListedFirst()
    {
        var selected = Select(
            Release("android-v3.0.0", "AIQuota-3.0.0.apk"),
            Release("v2.1.0", SelfContainedZip),
            Release("v2.0.0", "AIQuota-2.0.0-win-x64.zip"));

        Assert.Equal("2.1.0", selected?.Version);
    }

    [Fact]
    public void IgnoresAndroidReleaseWithWindowsLookingAssets()
    {
        var selected = Select(
            Release("android-v2.2.0", "AIQuota-2.2.0-win-x64.zip"),
            Release("v2.1.0", SelfContainedZip));

        Assert.Equal("2.1.0", selected?.Version);
        Assert.Equal(DownloadUrl("v2.1.0", SelfContainedZip), selected?.SelfContainedAssetUrl);
    }

    [Fact]
    public void ReturnsNullWhenThereAreOnlyAndroidReleases()
    {
        Assert.Null(Select(
            Release("android-v1.1.0", "AIQuota-1.1.0.apk"),
            Release("android-v1.0.0", "AIQuota-1.0.0.apk")));
    }

    [Fact]
    public void ReturnsNullForAnEmptyList()
    {
        Assert.Null(Select());
    }

    [Fact]
    public void ReturnsNullWhenTheResponseIsNotAList()
    {
        using var document = JsonDocument.Parse("""{ "message": "API rate limit exceeded" }""");

        Assert.Null(WindowsReleaseSelector.SelectNewest(document.RootElement, Rid));
    }

    [Fact]
    public void ComparesVersionsAsNumbersNotByListOrder()
    {
        var selected = Select(
            Release("v2.9.0", "AIQuota-2.9.0-win-x64.zip"),
            Release("v2.10.0", "AIQuota-2.10.0-win-x64.zip"),
            Release("v2.1.0", SelfContainedZip));

        Assert.Equal("2.10.0", selected?.Version);
        Assert.Equal(DownloadUrl("v2.10.0", "AIQuota-2.10.0-win-x64.zip"), selected?.SelfContainedAssetUrl);
    }

    [Fact]
    public void SkipsDraftsAndPreReleases()
    {
        var selected = Select(
            Release("v2.3.0", draft: true, prerelease: false, "AIQuota-2.3.0-win-x64.zip"),
            Release("v2.2.0", draft: false, prerelease: true, "AIQuota-2.2.0-win-x64.zip"),
            Release("v2.1.0", SelfContainedZip));

        Assert.Equal("2.1.0", selected?.Version);
    }

    [Theory]
    [InlineData("2.2.0")]
    [InlineData("V2.2.0")]
    [InlineData("v2.2")]
    [InlineData("v2.2.0.1")]
    [InlineData("v2.2.0-beta")]
    [InlineData("v2.2.0 ")]
    [InlineData("release-v2.2.0")]
    public void IgnoresTagsThatAreNotExactlyVxyz(string tag)
    {
        var selected = Select(
            Release(tag, "AIQuota-2.2.0-win-x64.zip"),
            Release("v2.1.0", SelfContainedZip));

        Assert.Equal("2.1.0", selected?.Version);
    }

    [Fact]
    public void SkipsMalformedEntries()
    {
        using var document = JsonDocument.Parse($$"""
            [
              "not a release",
              { "draft": false, "prerelease": false },
              { "tag_name": null },
              { "tag_name": "v2.2.0", "assets": "none" },
              { "tag_name": "v2.1.0", "html_url": "https://example.test/v2.1.0",
                "assets": [ 42, { "name": "{{SelfContainedZip}}" },
                            { "name": "{{SelfContainedZip}}", "browser_download_url": "https://example.test/sc.zip" } ] }
            ]
            """);

        var selected = WindowsReleaseSelector.SelectNewest(document.RootElement, Rid);

        // v2.2.0 is still the newest Windows release, just without a usable asset list.
        Assert.Equal("2.2.0", selected?.Version);
        Assert.Null(selected?.ReleaseUrl);
        Assert.Null(selected?.SelfContainedAssetUrl);

        using var withoutBroken = JsonDocument.Parse(document.RootElement.GetRawText().Replace("\"v2.2.0\"", "\"android-v2.2.0\""));
        var fallback = WindowsReleaseSelector.SelectNewest(withoutBroken.RootElement, Rid);
        Assert.Equal("https://example.test/sc.zip", fallback?.SelfContainedAssetUrl);
    }

    [Fact]
    public void ZipNamesMatchTheReleaseWorkflow()
    {
        Assert.Equal(SelfContainedZip, WindowsReleaseSelector.SelfContainedZipName("2.1.0", Rid));
        Assert.Equal(FrameworkDependentZip, WindowsReleaseSelector.FrameworkDependentZipName("2.1.0", Rid));
    }

    private static WindowsRelease? Select(params object[] releases) => SelectFor(Rid, releases);

    private static WindowsRelease? SelectFor(string runtimeIdentifier, params object[] releases)
    {
        using var document = JsonDocument.Parse(JsonSerializer.Serialize(releases));
        return WindowsReleaseSelector.SelectNewest(document.RootElement, runtimeIdentifier);
    }

    private static object Release(string tag, params string[] assetNames) =>
        Release(tag, draft: false, prerelease: false, assetNames);

    private static object Release(string tag, bool draft, bool prerelease, params string[] assetNames) => new Dictionary<string, object>
    {
        ["tag_name"] = tag,
        ["draft"] = draft,
        ["prerelease"] = prerelease,
        ["html_url"] = $"https://github.com/bluepoke/AIQuota/releases/tag/{tag}",
        ["assets"] = assetNames.Select(name => new Dictionary<string, object>
        {
            ["name"] = name,
            ["browser_download_url"] = DownloadUrl(tag, name),
        }).ToArray(),
    };

    private static string DownloadUrl(string tag, string assetName) =>
        $"https://github.com/bluepoke/AIQuota/releases/download/{tag}/{assetName}";

    private static IEnumerable<string[]> Permutations(string[] items)
    {
        if (items.Length <= 1)
        {
            yield return items;
            yield break;
        }

        for (var i = 0; i < items.Length; i++)
        {
            var rest = items.Where((_, index) => index != i).ToArray();
            foreach (var tail in Permutations(rest))
                yield return [items[i], .. tail];
        }
    }
}
