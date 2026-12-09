using System.Text.Json;
using Xunit;

namespace AIQuota.Tests;

public class WindowsReleaseSelectorTest
{
    private const string Rid = "win-x64";

    [Fact]
    public void PicksBothWindowsZipsOfTheRelease()
    {
        var selected = Select(
            Release("v2.1.0",
                "AIQuota-2.1.0-streamdock-plugin.zip",
                "AIQuota-2.1.0-win-x64-framework-dependent.zip",
                "AIQuota-2.1.0-win-x64.zip"));

        Assert.NotNull(selected);
        Assert.Equal("2.1.0", selected.Version);
        Assert.Equal("https://github.com/bluepoke/AIQuota/releases/tag/v2.1.0", selected.ReleaseUrl);
        Assert.Equal(DownloadUrl("v2.1.0", "AIQuota-2.1.0-win-x64.zip"), selected.SelfContainedAssetUrl);
        Assert.Equal(DownloadUrl("v2.1.0", "AIQuota-2.1.0-win-x64-framework-dependent.zip"), selected.FrameworkDependentAssetUrl);
    }

    private static WindowsRelease? Select(params object[] releases)
    {
        using var document = JsonDocument.Parse(JsonSerializer.Serialize(releases));
        return WindowsReleaseSelector.SelectNewest(document.RootElement, Rid);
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
}
