package eu.schicht8.aiquota.core

import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The background job runs [AccountMonitor.fetchInBackground] in what is often a fresh process:
 * what must not be forgotten between runs is kept on disk. */
class BackgroundMonitoringTest {
    private var now = Instant.parse("2026-11-24T10:00:00Z")
    private val dir: File = Files.createTempDirectory("aiquota-background").toFile()
    private var accountsReadable = true
    private val accounts = JsonFileAccountStore(File(dir, "accounts.json"), readText = { if (accountsReadable) it.readText() else throw IOException("I/O error") })
    private val tokens = InMemoryTokenStore()
    private val usage = FakeUsageSource()
    private val shown = mutableListOf<Pair<String, String>>()

    private var pollInterval = Duration.ofMinutes(5)
    private var backgroundInterval: Duration? = Duration.ofMinutes(15)

    private fun monitor() = AccountMonitor(
        accounts, tokens, usage, File(dir, "history"), clock = { now },
        pollInterval = { pollInterval }, backgroundInterval = { backgroundInterval },
        stateStore = JsonFileMonitorStateStore(File(dir, "monitor.json")),
        alerts = AlertSink { account, alerts -> alerts.forEach { shown += account.key to it.text } },
        strings = { Strings(AppLanguage.English, ZoneOffset.UTC) },
    )

    private fun savedAccount(key: String, label: String, minutesAgo: Long) {
        accounts.save(SavedAccount(key, "id-$key", label, shortName = null, addedAt = now.minus(Duration.ofMinutes(minutesAgo))))
        tokens.save(key, TokenSet("access-$key", null, null, null))
    }

    private fun ok(session: Int) = UsageFetchResult(
        UsageFetchStatus.Ok,
        UsageSnapshot(session, 10, now.plus(Duration.ofHours(2)), now.plus(Duration.ofDays(3)), now, sessionUtilization = session.toDouble(), weeklyUtilization = 10.0),
    )

    @Test
    fun `a restart keeps an account's rate-limit backoff, so the background fetch doesn't ask it early`() = runTest {
        savedAccount("work", "Work", minutesAgo = 10)
        usage.results["work"] = UsageFetchResult(UsageFetchStatus.NetworkError, error = FetchError.Http(429), rateLimited = true, retryAfter = Duration.ofHours(2))
        monitor().fetchDue()
        val start = now

        now = start.plus(Duration.ofMinutes(15))
        usage.fetched.clear()
        val restarted = monitor()
        restarted.fetchInBackground()
        assertEquals(emptyList(), usage.fetched)
        assertEquals(1, restarted.states.value.single().rateLimitStrikes)

        now = start.plus(Duration.ofHours(2))
        usage.results["work"] = ok(20)
        restarted.fetchInBackground()
        assertEquals(listOf("work"), usage.fetched)

        assertEquals(now, monitor().states.value.single().nextFetchAt, "without a backoff an account is fetched as soon as the app starts")
    }

    @Test
    fun `notifies a threshold once per account, also across restarts, naming the account when there are several`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        savedAccount("home", "Home", minutesAgo = 10)
        usage.results["work"] = ok(92)
        usage.results["home"] = ok(50)

        monitor().fetchDue()
        assertEquals(listOf("work" to "Work: Session usage (5h) at 92% · resets 12:00"), shown)

        shown.clear()
        now = now.plus(Duration.ofMinutes(15))
        usage.results["work"] = ok(95)
        usage.results["home"] = ok(96)
        monitor().fetchDue()
        assertEquals(listOf("home" to "Home: Session usage (5h) at 96% · resets 12:15"), shown)
    }

    /** [ok], with an additional limit at 95% that resets at the same time as the session. */
    private fun okWithLimit(session: Int) = ok(session).let {
        val limit = UsageLimitInfo("weekly:opus", "weekly", "Opus", 95.0, it.snapshot!!.sessionResetsAt)
        it.copy(snapshot = it.snapshot.copy(additionalLimits = listOf(limit)))
    }

    @Test
    fun `windows that reset between two background runs are notified again`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        usage.results["work"] = okWithLimit(92)
        monitor().fetchInBackground()
        shown.clear()

        now = now.plus(Duration.ofMinutes(125))
        usage.results["work"] = okWithLimit(91)
        monitor().fetchInBackground()

        assertEquals(listOf("Session usage (5h) at 91% · resets 14:05", "Week · Opus at 95% · resets 14:05"), shown.map { it.second })
    }

    @Test
    fun `warnings saved by an earlier version, without their reset times, aren't repeated`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        usage.results["work"] = okWithLimit(92)
        File(dir, "monitor.json").writeText(
            """{"work":{"rateLimitStrikes":0,"alerts":{"session":true,"weekly":false,"sessionForecast":false,"limits":["weekly:opus"],"limitResets":[]}}}""",
        )

        monitor().fetchInBackground()

        assertEquals(emptyList(), shown)
    }

    @Test
    fun `a single account's notifications don't name it`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        usage.results["work"] = ok(92)

        monitor().fetchDue()

        assertEquals(listOf("work" to "Session usage (5h) at 92% · resets 12:00"), shown)
    }

    /** Background runs, each in a fresh process, at [minutes] after the start: usage grows by one
     * point per minute, starting at [from] percent, in a session that resets after 3 hours. */
    private suspend fun runInBackgroundAt(vararg minutes: Long, from: Int) {
        val start = now
        for (minute in minutes) {
            now = start.plus(Duration.ofMinutes(minute))
            val session = from + minute.toInt()
            usage.results["work"] = UsageFetchResult(
                UsageFetchStatus.Ok,
                UsageSnapshot(session, 10, start.plus(Duration.ofHours(3)), start.plus(Duration.ofDays(3)), now, sessionUtilization = session.toDouble(), weeklyUtilization = 10.0),
            )
            monitor().fetchInBackground()
        }
    }

    @Test
    fun `a session heading for its limit is notified with the app closed, also when the runs are late`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)

        runInBackgroundAt(0, 16, 33, from = 45)

        assertEquals(listOf("work" to "Session limit (5h) in ~22min at current rate"), shown)
    }

    @Test
    fun `background updates every 30 minutes are enough for a session forecast, every hour isn't`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        backgroundInterval = Duration.ofMinutes(30)
        runInBackgroundAt(0, 31, 64, from = 5)
        assertEquals(ForecastKind.Limit, monitor().states.value.single().sessionForecast.kind)

        backgroundInterval = Duration.ofMinutes(60)
        assertEquals(ForecastKind.None, monitor().states.value.single().sessionForecast.kind)
    }

    @Test
    fun `every background run fetches, also when the poll interval is as long and the run a little early`() = runTest {
        savedAccount("work", "Work", minutesAgo = 10)
        usage.results["work"] = ok(20)
        for (interval in listOf(15L, 30L)) {
            pollInterval = Duration.ofMinutes(interval)
            backgroundInterval = Duration.ofMinutes(interval)
            val monitor = monitor()
            usage.fetched.clear()

            for (run in 1..3) {
                monitor.fetchInBackground()
                now = now.plus(Duration.ofMinutes(interval - 1))
            }

            assertEquals(3, usage.fetched.size, "every $interval minutes")
        }
    }

    @Test
    fun `a background run leaves out what was fetched just now, or is rate-limited`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        savedAccount("home", "Home", minutesAgo = 10)
        usage.results["work"] = ok(20)
        usage.results["home"] = UsageFetchResult(UsageFetchStatus.NetworkError, error = FetchError.Http(429), rateLimited = true, retryAfter = Duration.ofHours(1))
        pollInterval = Duration.ofMinutes(15)
        val monitor = monitor()
        monitor.fetchDue()
        usage.fetched.clear()

        now = now.plus(Duration.ofMinutes(4))
        monitor.fetchInBackground()
        assertEquals(emptyList(), usage.fetched)

        now = now.plus(Duration.ofMinutes(6))
        monitor.fetchInBackground()
        assertEquals(listOf("work"), usage.fetched)

        now = now.plus(Duration.ofMinutes(50))
        monitor.fetchInBackground()
        assertEquals(listOf("work", "work", "home"), usage.fetched, "the backoff is over")
    }

    @Test
    fun `a background run in a fresh process leaves out what was fetched just now, too`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        usage.results["work"] = ok(20)
        monitor().fetchDue()
        usage.fetched.clear()

        now = now.plus(Duration.ofMinutes(1))
        monitor().fetchInBackground()
        assertEquals(emptyList(), usage.fetched)

        now = now.plus(Duration.ofMinutes(5))
        monitor().fetchInBackground()
        assertEquals(listOf("work"), usage.fetched)
    }

    @Test
    fun `a background run right after a login fetches the account`() = runTest {
        savedAccount("work", "Work", minutesAgo = 20)
        usage.results["work"] = UsageFetchResult(UsageFetchStatus.AuthExpired)
        val monitor = monitor()
        monitor.fetchDue()
        usage.fetched.clear()

        monitor.addLogin("work", TokenSet("new", null, null, null), AccountInfo("id-work", "Work"))
        monitor.fetchInBackground()

        assertEquals(listOf("work"), usage.fetched)
    }

    @Test
    fun `a shorter poll interval applies at once, not only after the fetch already scheduled`() = runTest {
        savedAccount("work", "Work", minutesAgo = 10)
        usage.results["work"] = ok(20)
        var interval = Duration.ofMinutes(30)
        val monitor = AccountMonitor(accounts, tokens, usage, File(dir, "history"), clock = { now }, pollInterval = { interval })
        monitor.fetchDue()

        interval = Duration.ofMinutes(5)
        monitor.pollIntervalChanged()
        now = now.plus(Duration.ofMinutes(6))
        usage.fetched.clear()
        monitor.fetchDue()

        assertEquals(listOf("work"), usage.fetched)
    }

    @Test
    fun `accounts whose list can't be read at the start are back with the next fetch, and none is lost`() = runTest {
        savedAccount("a", "A", minutesAgo = 30)
        savedAccount("b", "B", minutesAgo = 20)
        usage.results["a"] = ok(20)

        accountsReadable = false
        val monitor = monitor()
        monitor.fetchDue()
        assertEquals(emptyList(), monitor.states.value)
        assertFailsWith<IOException>("a login must not replace the list") { monitor.addLogin(null, TokenSet("new", null, null, null), AccountInfo("id-c", "C")) }

        accountsReadable = true
        monitor.fetchInBackground()

        assertEquals(listOf("a", "b"), monitor.states.value.map { it.account.key })
        assertEquals(listOf("a", "b"), usage.fetched)
        assertEquals(listOf("a", "b"), accounts.loadAll().map { it.key })
    }

    @Test
    fun `an account's profile is asked again when it couldn't be saved`() = runTest {
        accounts.save(SavedAccount("work", accountId = null, label = null, shortName = null, addedAt = now))
        tokens.save("work", TokenSet("access-work", null, null, null))
        usage.results["work"] = ok(20)
        usage.profiles["work"] = AccountInfo("id-work", "Work")
        val monitor = monitor()
        usage.onFetch = { accountsReadable = false }
        monitor.fetchDue()

        usage.onFetch = { accountsReadable = true }
        now = now.plus(Duration.ofMinutes(5))
        monitor.fetchDue()

        assertEquals("id-work", monitor.states.value.single().account.accountId)
        assertEquals(listOf(20.0), monitor.history("work").map { it.session })
    }

    @Test
    fun `accounts can be moved in the list, and keep that order`() = runTest {
        savedAccount("a", "A", minutesAgo = 30)
        savedAccount("b", "B", minutesAgo = 20)
        savedAccount("c", "C", minutesAgo = 10)
        val monitor = monitor()

        monitor.move("c", -2)
        monitor.move("a", 5)

        assertEquals(listOf("c", "b", "a"), monitor.states.value.map { it.account.key })
        assertEquals(listOf("c", "b", "a"), monitor().states.value.map { it.account.key })
        monitor.rename("b", "Bee")
        assertEquals(listOf("c", "b", "a"), accounts.loadAll().map { it.key }, "renaming keeps the place")
    }
}
