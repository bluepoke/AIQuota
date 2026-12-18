using System.Text.Json;
using System.Text.RegularExpressions;

namespace AIQuota;

/// <summary>
/// The newest Windows release and the download URLs of its two zip variants for one runtime
/// identifier. Either URL is null if the release has no zip of that variant for the runtime.
/// </summary>
public sealed record WindowsRelease(
    string Version,
    string? ReleaseUrl,
    string? SelfContainedAssetUrl,
    string? FrameworkDependentAssetUrl)
{
    /// <summary>The zip that keeps the running build's variant, or null if the release doesn't
    /// have it.</summary>
    public string? AssetUrlFor(bool selfContained) =>
        selfContained ? SelfContainedAssetUrl : FrameworkDependentAssetUrl;
}

/// <summary>
/// Picks the newest Windows release from the GitHub "list releases" response
/// (<c>GET /repos/{owner}/{repo}/releases</c>) and the matching zips from its assets.
///
/// Only published (not draft, not pre-release) releases tagged exactly <c>vX.Y.Z</c> count -
/// every other tag, e.g. the Android app's <c>android-vX.Y.Z</c>, is ignored, whatever its
/// version or "latest" flag. Of the assets, only the zips named exactly as
/// .github/workflows/release.yml names them count (see <see cref="SelfContainedZipName"/>
/// and <see cref="FrameworkDependentZipName"/>); every other asset, e.g. the Stream Dock plugin
/// zip, is ignored. Platform-neutral on purpose, so AIQuota.Tests can link and test it.
/// </summary>
public static partial class WindowsReleaseSelector
{
    private const string AssetPrefix = "AIQuota-";
    private const string FrameworkDependentSuffix = "-framework-dependent";

    /// <summary>The self-contained zip's name, e.g. "AIQuota-2.1.0-win-x64.zip". Keep in sync
    /// with the "zip artifact" step of the build job in .github/workflows/release.yml.</summary>
    public static string SelfContainedZipName(string version, string runtimeIdentifier) =>
        $"{AssetPrefix}{version}-{runtimeIdentifier}.zip";

    /// <summary>The framework-dependent zip's name, e.g.
    /// "AIQuota-2.1.0-win-x64-framework-dependent.zip". Keep in sync with the "determine build
    /// variant" and "zip artifact" steps of the build job in .github/workflows/release.yml.</summary>
    public static string FrameworkDependentZipName(string version, string runtimeIdentifier) =>
        $"{AssetPrefix}{version}-{runtimeIdentifier}{FrameworkDependentSuffix}.zip";

    /// <summary>Returns the newest Windows release in <paramref name="releases"/> (compared by
    /// version number, not by position in the list) with its zips for
    /// <paramref name="runtimeIdentifier"/> (e.g. "win-x64"), or null if there is none.</summary>
    public static WindowsRelease? SelectNewest(JsonElement releases, string runtimeIdentifier)
    {
        if (releases.ValueKind != JsonValueKind.Array)
            return null;

        JsonElement? newest = null;
        Version? newestVersion = null;
        string? newestVersionText = null;

        foreach (var release in releases.EnumerateArray())
        {
            if (release.ValueKind != JsonValueKind.Object ||
                IsTrue(release, "draft") ||
                IsTrue(release, "prerelease") ||
                GetString(release, "tag_name") is not { } tag)
                continue;

            var match = WindowsTagPattern().Match(tag);
            if (!match.Success || !Version.TryParse(match.Groups["version"].Value, out var version))
                continue;

            if (newestVersion is null || version > newestVersion)
            {
                newest = release;
                newestVersion = version;
                newestVersionText = match.Groups["version"].Value;
            }
        }

        if (newest is not { } selected || newestVersionText is null)
            return null;

        return new WindowsRelease(
            newestVersionText,
            GetString(selected, "html_url"),
            FindAssetUrl(selected, SelfContainedZipName(newestVersionText, runtimeIdentifier)),
            FindAssetUrl(selected, FrameworkDependentZipName(newestVersionText, runtimeIdentifier)));
    }

    private static string? FindAssetUrl(JsonElement release, string assetName)
    {
        if (!release.TryGetProperty("assets", out var assets) || assets.ValueKind != JsonValueKind.Array)
            return null;

        foreach (var asset in assets.EnumerateArray())
        {
            if (asset.ValueKind == JsonValueKind.Object &&
                string.Equals(GetString(asset, "name"), assetName, StringComparison.OrdinalIgnoreCase) &&
                GetString(asset, "browser_download_url") is { } url)
                return url;
        }

        return null;
    }

    private static string? GetString(JsonElement element, string propertyName) =>
        element.TryGetProperty(propertyName, out var property) &&
        property.ValueKind == JsonValueKind.String &&
        property.GetString() is { Length: > 0 } value
            ? value
            : null;

    private static bool IsTrue(JsonElement element, string propertyName) =>
        element.TryGetProperty(propertyName, out var property) && property.ValueKind == JsonValueKind.True;

    /// <summary>"v" followed by exactly three numeric parts. release.yml runs for every tag
    /// matching 'v*.*.*' and names the zips after the tag without its "v".</summary>
    [GeneratedRegex(@"^v(?<version>[0-9]+\.[0-9]+\.[0-9]+)$", RegexOptions.CultureInvariant)]
    private static partial Regex WindowsTagPattern();
}
