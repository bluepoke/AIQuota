namespace AIQuota;

/// <summary>The full-screen overview's (#26) layout arithmetic, free of WinForms so the tests
/// can link it: how the accounts are arranged on the monitor.</summary>
internal static class OverviewLayout
{
    /// <summary>Columns and rows for <paramref name="count"/> accounts: 1-3 side by side, 4 as
    /// 2×2, more in a grid that's at least as wide as it's tall.</summary>
    public static (int Columns, int Rows) Grid(int count)
    {
        if (count <= 3)
            return (Math.Max(1, count), 1);
        if (count == 4)
            return (2, 2);
        var columns = (int)Math.Ceiling(Math.Sqrt(count));
        return (columns, (int)Math.Ceiling(count / (double)columns));
    }
}
