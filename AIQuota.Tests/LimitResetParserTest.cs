using System.Text.Json;
using Xunit;

namespace AIQuota.Tests;

public class LimitResetParserTest
{
    private static readonly DateTimeOffset Now = DateTimeOffset.Parse("2026-11-24T10:00:00Z");
    private static readonly DateTimeOffset Start = DateTimeOffset.Parse("2026-11-20T00:00:00Z");
    private static readonly DateTimeOffset End = DateTimeOffset.Parse("2026-11-29T23:59:00Z");

    private static LimitResetStatus? Parse(string json) => LimitResetParser.Parse(JsonDocument.Parse(json).RootElement);

    private static LimitResetStatus Grants() => Parse("""
        { "eligible": true, "grants": [
          { "id": "g1", "resets_left": 1, "resets_total": 2, "type": "weekly",
            "starts_at": "2026-11-20T00:00:00Z", "ends_at": "2026-11-29T23:59:00Z", "paused": false, "use_requires_limit": true },
          { "id": "g2", "resets_left": 1, "type": "weekly", "gives_back_weekly": true },
          { "id": "g3", "resets_left": 3, "clears": ["five_hour"] },
          { "id": "g4", "resets_left": 1, "clears": ["five_hour", "seven_day"], "paused": true },
          { "id": "g5", "resets_left": 1, "clears": ["seven_day"], "use_requires_limit": false },
          { "resets_left": 1 },
          { "id": "g6", "resets_left": -1 }
        ] }
        """)!;

    [Fact]
    public void DerivesTheKindFromGivesBackWeeklyTypeOrClears()
    {
        var status = Grants();

        Assert.True(status.Eligible);
        Assert.Equal(
        [
            new LimitResetGrant("g1", LimitResetKind.Weekly, 1, 2, Start, End, Paused: false, UseRequiresLimit: true),
            new LimitResetGrant("g2", LimitResetKind.Model, 1, 1, null, null, Paused: false, UseRequiresLimit: true),
            new LimitResetGrant("g3", LimitResetKind.Session, 3, 3, null, null, Paused: false, UseRequiresLimit: true),
            new LimitResetGrant("g4", LimitResetKind.Full, 1, 1, null, null, Paused: true, UseRequiresLimit: true),
            new LimitResetGrant("g5", LimitResetKind.Weekly, 1, 1, null, null, Paused: false, UseRequiresLimit: false),
        ], status.Grants);
    }

    /// <summary>g4 is paused, so no full reset is offered; the two weekly grants are summed.</summary>
    [Fact]
    public void OffersTheAvailableResetsPerKind()
    {
        Assert.Equal(
        [
            new LimitResetOffer(LimitResetKind.Session, 3, null),
            new LimitResetOffer(LimitResetKind.Weekly, 2, End),
            new LimitResetOffer(LimitResetKind.Model, 1, null),
        ], Grants().Offers(Now));
    }

    [Fact]
    public void HasNoStatusWithoutAReadableBlock()
    {
        Assert.Null(LimitResetParser.Parse(null));
        Assert.Null(Parse("""{ "grants": [] }"""));
        Assert.Null(Parse("[]"));
    }
}
