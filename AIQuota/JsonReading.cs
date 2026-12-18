using System.Globalization;
using System.Text.Json;

namespace AIQuota;

/// <summary>Tolerant readers for API responses: a field that's missing or of an unexpected
/// shape reads as null instead of failing the whole response. The element must be an
/// object. Platform-neutral on purpose, so AIQuota.Tests can link it.</summary>
internal static class JsonReading
{
    public static string? GetString(this JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.String ? value.GetString() : null;

    /// <summary>As <see cref="GetString"/>, with an empty text as null too.</summary>
    public static string? GetNonEmptyString(this JsonElement element, string name) =>
        element.GetString(name) is { Length: > 0 } text ? text : null;

    public static double? GetNumber(this JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.Number && value.TryGetDouble(out var number)
            ? number
            : null;

    public static int? GetInt(this JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.Number && value.TryGetInt32(out var number)
            ? number
            : null;

    public static bool? GetBool(this JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind is JsonValueKind.True or JsonValueKind.False
            ? value.GetBoolean()
            : null;

    public static DateTimeOffset? GetDate(this JsonElement element, string name) =>
        element.GetString(name) is { } text
        && DateTimeOffset.TryParse(text, CultureInfo.InvariantCulture, DateTimeStyles.RoundtripKind, out var date)
            ? date
            : null;
}
