using System.Text.Json;

namespace AIQuota;

public sealed record WindowsRelease(
    string Version,
    string? ReleaseUrl,
    string? SelfContainedAssetUrl,
    string? FrameworkDependentAssetUrl);

public static class WindowsReleaseSelector
{
    public static WindowsRelease? SelectNewest(JsonElement releases, string runtimeIdentifier) =>
        throw new NotImplementedException();
}
