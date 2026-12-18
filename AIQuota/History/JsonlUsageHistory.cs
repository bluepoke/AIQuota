using System.Diagnostics;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace AIQuota.History;

/// <summary>
/// Local, per-account history of usage fetches - the data source for the burn-rate forecast
/// (<see cref="BurnRateForecaster"/>), the charts and the CSV export. Nothing in it ever leaves
/// the machine. Stored as JSON Lines - one <see cref="UsageHistoryRecord"/>
/// per line - in <c>%LOCALAPPDATA%\AIQuota\history\</c>, one file per account. The file name
/// is a hash of the account ID, so switching accounts never mixes data and the account's
/// email doesn't show up in a file name. A record is appended per fetch (a few hundred bytes
/// every 5 minutes), and the whole file is read into memory when an account is loaded -
/// small enough at <see cref="Retention"/> days that a database would be overkill.
///
/// Next to it, <c>&lt;hash&gt;.daily.jsonl</c> keeps one <see cref="DailyUsageRecord"/> per
/// local calendar day for the yearly heatmap, for <see cref="DailyRetention"/> days. Every
/// append adds the updated current day as a new line (the last line of a date wins), so the
/// file is never rewritten on a fetch; it's compacted to one line per day when it's loaded
/// and once a day. Without a daily file - the first start after the update - it's
/// backfilled from the raw history.
///
/// Storage problems (disk full, no permission, a corrupt line) must never break the tray
/// app: write failures are traced and otherwise ignored, unreadable lines are skipped.
/// </summary>
public sealed class JsonlUsageHistory
{
    /// <summary>Records older than this are dropped: covers the previous weekly window plus
    /// some margin.</summary>
    public static readonly TimeSpan Retention = TimeSpan.FromDays(35);

    /// <summary>Daily values older than this are dropped: a full year in the heatmap, plus
    /// some margin.</summary>
    public static readonly TimeSpan DailyRetention = TimeSpan.FromDays(400);

    private static readonly TimeSpan TrimInterval = TimeSpan.FromDays(1);

    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
    };

    private static readonly Encoding Utf8NoBom = new UTF8Encoding(encoderShouldEmitUTF8Identifier: false);

    private readonly string _directory;
    private readonly Func<DateTimeOffset> _now;
    private readonly TimeZoneInfo _zone;
    private string? _filePath;
    private string? _dailyFilePath;
    private List<UsageHistoryRecord> _records = [];
    private List<DailyUsageRecord> _daily = [];
    /// <summary>Lines were appended to the daily file since it was last compacted.</summary>
    private bool _dailyHasExtraLines;
    /// <summary>The daily file exists but couldn't be read (e.g. locked by another program):
    /// <see cref="_daily"/> is incomplete, so the file must not be written until it has been
    /// read. Tried again with every sample.</summary>
    private bool _dailyUnreadable;
    /// <summary>Samples that came while the daily file was unreadable, each with the one
    /// before it - added to their days once it has been read.</summary>
    private readonly List<(UsageHistoryRecord? Previous, UsageHistoryRecord Record)> _missedByDaily = [];
    private DateTimeOffset _lastTrim;

    /// <param name="directory">Where the history files live; defaults to
    /// <see cref="DefaultDirectory"/>.</param>
    /// <param name="now">Clock, injectable for testing.</param>
    /// <param name="zone">Time zone that defines a "day" for the daily values; defaults to
    /// the local one.</param>
    public JsonlUsageHistory(string? directory = null, Func<DateTimeOffset>? now = null, TimeZoneInfo? zone = null)
    {
        _directory = directory ?? DefaultDirectory;
        _now = now ?? (() => DateTimeOffset.Now);
        _zone = zone ?? TimeZoneInfo.Local;
    }

    public static string DefaultDirectory { get; } = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "AIQuota", "history");

    /// <summary>The account whose history is currently loaded; null while signed out, in
    /// which case <see cref="Append"/> does nothing and <see cref="Records"/> is empty.</summary>
    public string? AccountId { get; private set; }

    /// <summary>All records of the current account, oldest first.</summary>
    public IReadOnlyList<UsageHistoryRecord> Records => _records;

    /// <summary>Per-day values of the current account for the yearly heatmap, oldest first -
    /// kept much longer than <see cref="Records"/>, and updated with every <see
    /// cref="Append"/>.</summary>
    public IReadOnlyList<DailyUsageRecord> DailyUsage => _daily;

    /// <summary>Switches to (and loads) the history of the given account.</summary>
    public void SetAccount(string? accountId)
    {
        if (accountId == AccountId)
            return;

        AccountId = accountId;
        _filePath = accountId is null ? null : Path.Combine(_directory, FileNameFor(accountId) + ".jsonl");
        _dailyFilePath = accountId is null ? null : Path.Combine(_directory, FileNameFor(accountId) + ".daily.jsonl");
        // Emptied first: Load() trims, which must not write the previous account's days.
        ForgetDaily();
        _missedByDaily.Clear();
        Load();
        LoadDaily();
        CatchUpDaily();
    }

    public void Append(UsageHistoryRecord record)
    {
        if (_filePath is null)
            return;

        var previous = _records.Count > 0 ? _records[^1] : null;
        _records.Add(record);
        try
        {
            Directory.CreateDirectory(_directory);
            File.AppendAllText(_filePath, Serialize(record) + "\n", Utf8NoBom);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not append to usage history {_filePath}: {ex.Message}");
        }

        AppendDaily(previous, record);

        if (_now() - _lastTrim >= TrimInterval)
            Trim(rewriteAnyway: false);
    }

    /// <summary>Deletes the stored history of every account, not just the current one -
    /// the raw samples and the daily values.</summary>
    public void Clear()
    {
        _records = [];
        ForgetDaily();
        _missedByDaily.Clear();
        try
        {
            if (Directory.Exists(_directory))
            {
                foreach (var file in Directory.EnumerateFiles(_directory, "*.jsonl"))
                    File.Delete(file);
            }
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not clear usage history in {_directory}: {ex.Message}");
        }
    }

    /// <summary>Reads the current account's file, skipping lines that can't be parsed (e.g.
    /// one cut off by a crash or power loss mid-write), then trims old records. If anything
    /// was skipped - or the file doesn't end with a newline, which would glue the next
    /// appended record onto a broken line - the file is rewritten clean.</summary>
    private void Load()
    {
        _records = [];
        if (_filePath is null || !File.Exists(_filePath))
        {
            _lastTrim = _now();
            return;
        }

        var needsRewrite = false;
        try
        {
            var content = File.ReadAllText(_filePath, Utf8NoBom);
            needsRewrite = content.Length > 0 && !content.EndsWith('\n');
            foreach (var line in content.Split('\n'))
            {
                if (string.IsNullOrWhiteSpace(line))
                    continue;

                if (TryParse(line) is { } record)
                    _records.Add(record);
                else
                    needsRewrite = true;
            }
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not read usage history {_filePath}: {ex.Message}");
            return;
        }

        _records.Sort((a, b) => a.Time.CompareTo(b.Time));
        Trim(needsRewrite);
    }

    private void Trim(bool rewriteAnyway)
    {
        _lastTrim = _now();
        var cutoff = _lastTrim - Retention;
        var removed = _records.RemoveAll(r => r.Time < cutoff);
        if (removed > 0 || rewriteAnyway)
            Rewrite();
        TrimDaily(rewriteAnyway: false);
    }

    // ---------------------------------------------------------------- daily values

    /// <summary>Adds <paramref name="record"/> to its day and appends that day's new state to
    /// the daily file. A sample older than the newest one so far is left out there (the raw
    /// history keeps it).</summary>
    private void AppendDaily(UsageHistoryRecord? previous, UsageHistoryRecord record)
    {
        if (_dailyFilePath is null || (previous is not null && record.Time < previous.Time))
            return;

        if (!_dailyUnreadable)
        {
            SaveDay(AddToDay(previous, record));
            return;
        }

        _missedByDaily.Add((previous, record));
        LoadDaily();
        CatchUpDaily();
    }

    /// <summary>Adds what the daily file as just read doesn't have, because it couldn't be read
    /// before: this run's samples, and those of earlier runs that ended before it could, from
    /// the raw history. As long as it's still unreadable, this run's samples are only shown.</summary>
    private void CatchUpDaily()
    {
        var lastSaved = _daily.Count > 0 ? _daily[^1].Date : (DateOnly?)null;
        foreach (var (previous, record) in _missedByDaily)
            AddToDay(previous, record);
        if (_dailyUnreadable)
            return;

        var changed = _missedByDaily.Count > 0;
        _missedByDaily.Clear();
        // Only the last day that was saved, which may be incomplete, and later ones.
        foreach (var raw in DailyUsageAggregator.Build(_records, _zone).Where(d => d.Date >= lastSaved))
        {
            var index = _daily.FindIndex(d => d.Date == raw.Date);
            var day = index < 0 ? raw : DailyUsageAggregator.Merge(_daily[index], raw);
            if (index < 0)
                _daily.Add(day);
            else if (day != _daily[index])
                _daily[index] = day;
            else
                continue;
            changed = true;
        }
        if (!changed)
            return;
        _daily.Sort((a, b) => a.Date.CompareTo(b.Date));
        TrimDaily(rewriteAnyway: true);
    }

    private DailyUsageRecord AddToDay(UsageHistoryRecord? previous, UsageHistoryRecord record)
    {
        var date = DailyUsageAggregator.DayOf(record.Time, _zone);
        var index = _daily.FindLastIndex(d => d.Date == date);
        var day = DailyUsageAggregator.Add(index >= 0 ? _daily[index] : null, previous, record, _zone);
        if (index >= 0)
        {
            _daily[index] = day;
            _dailyHasExtraLines = true;
        }
        else
        {
            _daily.Add(day);
            _daily.Sort((a, b) => a.Date.CompareTo(b.Date));
        }
        return day;
    }

    private void SaveDay(DailyUsageRecord day)
    {
        try
        {
            Directory.CreateDirectory(_directory);
            File.AppendAllText(_dailyFilePath!, SerializeDaily(day) + "\n", Utf8NoBom);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not append to daily usage {_dailyFilePath}: {ex.Message}");
        }
    }

    private void ForgetDaily()
    {
        _daily = [];
        _dailyHasExtraLines = false;
        _dailyUnreadable = false;
    }

    /// <summary>Reads the current account's daily file - the last line of each date wins -
    /// or, if there is none yet, backfills it from the raw history.</summary>
    private void LoadDaily()
    {
        ForgetDaily();
        if (_dailyFilePath is null)
            return;

        if (!File.Exists(_dailyFilePath))
        {
            if (_records.Count > 0)
            {
                _daily = DailyUsageAggregator.Build(_records, _zone);
                _missedByDaily.Clear(); // already among the records
                TrimDaily(rewriteAnyway: true);
            }
            return;
        }

        var needsRewrite = false;
        try
        {
            var content = File.ReadAllText(_dailyFilePath, Utf8NoBom);
            needsRewrite = content.Length > 0 && !content.EndsWith('\n');
            var byDate = new Dictionary<DateOnly, DailyUsageRecord>();
            foreach (var line in content.Split('\n'))
            {
                if (string.IsNullOrWhiteSpace(line))
                    continue;

                if (TryParseDaily(line) is { } day)
                {
                    needsRewrite |= byDate.ContainsKey(day.Date);
                    byDate[day.Date] = day;
                }
                else
                {
                    needsRewrite = true;
                }
            }
            _daily = [.. byDate.Values.OrderBy(d => d.Date)];
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not read daily usage {_dailyFilePath}: {ex.Message}");
            _dailyUnreadable = true;
            return;
        }

        TrimDaily(needsRewrite);
    }

    /// <summary>Drops days beyond <see cref="DailyRetention"/> and compacts the daily file to
    /// one line per day if anything changed - never before the file has been read, which
    /// would replace it with only the days since.</summary>
    private void TrimDaily(bool rewriteAnyway)
    {
        if (_dailyUnreadable)
            return;
        var cutoff = DateOnly.FromDateTime((_now() - DailyRetention).Date);
        var removed = _daily.RemoveAll(d => d.Date < cutoff);
        if (removed > 0 || rewriteAnyway || _dailyHasExtraLines)
            RewriteFile(_dailyFilePath, _daily.Select(SerializeDaily));
        _dailyHasExtraLines = false;
    }

    /// <summary>Replaces the file with the in-memory records - written to a temp file first
    /// and then moved over the original, so a crash mid-write can't lose the history.</summary>
    private void Rewrite() => RewriteFile(_filePath, _records.Select(Serialize));

    private void RewriteFile(string? path, IEnumerable<string> lines)
    {
        if (path is null)
            return;

        try
        {
            Directory.CreateDirectory(_directory);
            var builder = new StringBuilder();
            foreach (var line in lines)
                builder.Append(line).Append('\n');
            AtomicFile.Write(path, stream => stream.Write(Utf8NoBom.GetBytes(builder.ToString())));
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Trace.TraceWarning($"AIQuota: could not rewrite {path}: {ex.Message}");
        }
    }

    private static string Serialize(UsageHistoryRecord record) => JsonSerializer.Serialize(record, JsonOptions);

    private static string SerializeDaily(DailyUsageRecord day) => JsonSerializer.Serialize(day, JsonOptions);

    private static DailyUsageRecord? TryParseDaily(string line)
    {
        try
        {
            var day = JsonSerializer.Deserialize<DailyUsageRecord>(line, JsonOptions);
            return day is not null && day.Date != default ? day : null;
        }
        catch (JsonException)
        {
            return null;
        }
    }

    private static UsageHistoryRecord? TryParse(string line)
    {
        try
        {
            var record = JsonSerializer.Deserialize<UsageHistoryRecord>(line, JsonOptions);
            // A line without a timestamp isn't usable for anything.
            return record is not null && record.Time != default ? record : null;
        }
        catch (JsonException)
        {
            return null;
        }
    }

    private static string FileNameFor(string accountId)
    {
        var hash = SHA256.HashData(Encoding.UTF8.GetBytes(accountId));
        return Convert.ToHexStringLower(hash.AsSpan(0, 8));
    }
}
