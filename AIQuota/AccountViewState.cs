using AIQuota.History;

namespace AIQuota;

/// <summary>Everything the flyout, the mini dashboard and the full-screen overview show about
/// one account, pulled from <see cref="UsageTrayContext"/> whenever one of them opens or the
/// usage state changes - the windows themselves never call the API.</summary>
/// <param name="StatusText">When the usage was fetched, or why there is none.</param>
/// <param name="HasError">The last fetch failed; <paramref name="Snapshot"/> is the usage from
/// before.</param>
/// <param name="AccountKey">The account's <see cref="Auth.SavedAccount.Key"/>, e.g. for the mini
/// dashboard's bar selection per account; null without an account.</param>
/// <param name="CanSwitchAccount">More than one account is saved: the flyout and mini
/// dashboard offer switching, and the mini dashboard names the account.</param>
/// <param name="OtherAccounts">For the active account: the other monitored ones (#18), in the
/// account list's order - summary rows in the flyout, groups in the mini dashboard.</param>
/// <param name="AccountOrder">The account's position in the account list, so views showing
/// several accounts keep a fixed order regardless of which one is active.</param>
internal sealed record AccountViewState(
    bool LoggedIn,
    string? AccountLabel,
    string StatusText,
    bool IsRefreshing,
    UsageSnapshot? Snapshot,
    bool ShowPaceMarker,
    UsageForecast SessionForecast,
    UsageForecast WeeklyForecast,
    IReadOnlyList<UsageHistoryRecord> History,
    bool Greyscale = false,
    bool HasError = false,
    string? AccountKey = null,
    bool CanSwitchAccount = false,
    IReadOnlyList<AccountViewState>? OtherAccounts = null,
    int AccountOrder = 0)
{
    public IReadOnlyList<AccountViewState> Others => OtherAccounts ?? [];
}
