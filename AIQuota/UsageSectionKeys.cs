namespace AIQuota;

/// <summary>Stable identifiers of what usage is shown and warned about for: the session, the
/// week, the credits and each additional limit. The mini dashboard saves them as its bar
/// selection. Free of WinForms, so the tests can link it.</summary>
internal static class UsageSectionKeys
{
    public const string Session = "session";
    public const string Week = "week";
    public const string Credits = "credits";

    public static string Limit(UsageLimitInfo limit) => "limit:" + limit.Key;
}
