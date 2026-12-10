namespace AIQuota.StreamDock;

/// <summary>A saved account as the Stream Dock plugin lists it (#25): its local <paramref
/// name="Key"/>, the <paramref name="Name"/> the tray menu shows for it, the shorter <paramref
/// name="Title"/> a key can show as its title, and whether it's the <paramref name="Active"/>
/// one. Nothing else - in particular no token.</summary>
public sealed record DeckAccount(string Key, string Name, string Title, bool Active);

/// <summary>Everything the bridge serves, as of the tray's last update: the <paramref
/// name="Active"/> account's snapshot (what keys without an account setting show), one
/// snapshot per account the deck can show - the active one and every account polled in the
/// background - by <see cref="DeckAccount.Key"/>, and the account list.</summary>
public sealed record DeckState(
    DeckStatusSnapshot Active,
    IReadOnlyDictionary<string, DeckStatusSnapshot> ByAccount,
    IReadOnlyList<DeckAccount> Accounts)
{
    /// <summary>What a key shows for the account it asks for: <paramref name="accountKey"/>
    /// null or empty means the active account. An account that's saved but has no snapshot
    /// yet (just asked for, not fetched yet) shows as not logged in - the "?" of "no values";
    /// an account that isn't saved any more as <see cref="DeckStatusSnapshot.AccountRemoved"/>.
    /// <paramref name="account"/>: the account shown, null for a removed one or when no
    /// account is active.</summary>
    public DeckStatusSnapshot Resolve(string? accountKey, out DeckAccount? account)
    {
        if (string.IsNullOrEmpty(accountKey))
        {
            account = Accounts.FirstOrDefault(a => a.Active);
            return Active;
        }

        account = Accounts.FirstOrDefault(a => a.Key == accountKey);
        if (account is null)
            return DeckStatusHolder.Removed;
        return ByAccount.TryGetValue(accountKey, out var snapshot) ? snapshot : DeckStatusHolder.LoggedOut;
    }
}

/// <summary>Holds the most recently computed <see cref="DeckState"/> so <see
/// cref="StreamDockBridge"/> can serve it to the plugin on request without reaching into
/// <see cref="UsageTrayContext"/>'s private fields. Written from the UI thread after every
/// change to what the keys show; read from the bridge's HTTP listener thread - the state is
/// immutable and replaced as a whole, and a single reference assignment/read is already
/// atomic in .NET, so no locking is needed.</summary>
internal static class DeckStatusHolder
{
    public static readonly DeckStatusSnapshot LoggedOut = new(
        LoggedIn: false, IsWarning: false, IsRefreshing: false,
        SessionPercent: 0, WeeklyPercent: 0, CreditPercent: null, SessionRemainingFraction: null,
        SessionNotStarted: false, ShowSessionRing: false);

    public static readonly DeckStatusSnapshot Removed = LoggedOut with { AccountRemoved = true };

    public static DeckState Current { get; set; } = new(LoggedOut, new Dictionary<string, DeckStatusSnapshot>(), []);
}
