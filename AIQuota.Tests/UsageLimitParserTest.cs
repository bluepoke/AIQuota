using System.Text.Json;
using Xunit;

namespace AIQuota.Tests;

public class UsageLimitParserTest
{
    private static JsonElement Json(string json) => JsonDocument.Parse(json).RootElement;

    [Fact]
    public void ReadsAdditionalLimitsAndSkipsTheUnscopedSessionAndWeek()
    {
        var limits = UsageLimitParser.ParseAdditional(
            Json("""
                [
                  { "kind": "session", "group": "session", "percent": 10 },
                  { "kind": "weekly_all", "group": "weekly", "percent": 20 },
                  { "kind": "weekly_scoped", "group": "weekly", "percent": 41.4, "resets_at": "2026-11-30T09:00:00Z",
                    "scope": { "model": { "id": null, "display_name": "Opus" }, "surface": null } },
                  { "kind": "weekly_scoped", "group": "weekly", "percent": 5, "scope": { "surface": "claude_code" } },
                  { "kind": "weekly_extra", "group": "weekly", "percent": 3 },
                  { "kind": "broken" },
                  "not an object"
                ]
                """),
            Json("""[ { "limit_index": 2, "allowance_percent_of_weekly": 50 } ]"""));

        Assert.Equal(
        [
            new UsageLimitInfo("weekly_scoped:opus", UsageLimitGroup.Weekly, "Opus", 41.4, DateTimeOffset.Parse("2026-11-30T09:00:00Z"), 50),
            new UsageLimitInfo("weekly_scoped:claude code", UsageLimitGroup.Weekly, "Claude Code", 5, null),
            new UsageLimitInfo("weekly_extra:", UsageLimitGroup.Weekly, "Extra", 3, null),
        ], limits);
    }

    [Fact]
    public void KeepsAReadableNameForAGroupItDoesNotKnow()
    {
        var limits = UsageLimitParser.ParseAdditional(
            Json("""
                [
                  { "kind": "session_scoped", "group": "Session", "percent": 10, "scope": { "surface": "web" } },
                  { "kind": "daily_burst", "group": "daily_burst", "percent": 20 },
                  { "kind": "monthly_extra", "group": "monthly", "percent": 30 }
                ]
                """), null);

        Assert.Equal(
        [
            new UsageLimitInfo("session_scoped:web", UsageLimitGroup.Session, "Web", 10, null),
            new UsageLimitInfo("daily_burst:", UsageLimitGroup.Other, null, 20, null, OtherGroupName: "Daily Burst"),
            new UsageLimitInfo("monthly_extra:", UsageLimitGroup.Other, "Extra", 30, null, OtherGroupName: "Monthly"),
        ], limits);
    }

    [Fact]
    public void HasNoLimitsWithoutAReadableList()
    {
        Assert.Empty(UsageLimitParser.ParseAdditional(null, null));
        Assert.Empty(UsageLimitParser.ParseAdditional(Json("""{ "kind": "weekly" }"""), null));
    }
}
