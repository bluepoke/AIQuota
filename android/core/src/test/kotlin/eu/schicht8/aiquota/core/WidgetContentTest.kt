package eu.schicht8.aiquota.core

import kotlinx.coroutines.test.runTest
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the home screen widgets (#20) show of an account. */
class WidgetContentTest {
    private val now = Instant.parse("2026-12-09T10:00:00Z")
    private val strings = Strings(AppLanguage.English, ZoneOffset.UTC)
    private val settings = AppSettings()
    private val account = SavedAccount("work", "id-work", "Peter (p@example.com)", shortName = "Work", addedAt = now)

    private fun snapshot(fetchedAt: Instant = now.minus(Duration.ofMinutes(5))) = UsageSnapshot(
        sessionPercent = 37, weeklyPercent = 82,
        sessionResetsAt = now.plus(Duration.ofMinutes(90)), weeklyResetsAt = now.plus(Duration.ofHours(51)),
        fetchedAt = fetchedAt,
        creditUsed = BigDecimal("12.50"), creditLimit = BigDecimal("50"), creditCurrency = "EUR",
        additionalLimits = listOf(UsageLimitInfo("weekly_scoped:opus", "weekly", "Opus", 40.0, now.plus(Duration.ofDays(2)))),
    )

    private fun state(
        snapshot: UsageSnapshot? = snapshot(),
        hasToken: Boolean = true,
        status: UsageFetchStatus? = UsageFetchStatus.Ok,
        error: FetchError? = null,
    ) = AccountState(account, hasToken, snapshot, status, error, nextFetchAt = now)

    private fun content(state: AccountState?, config: WidgetConfig = WidgetConfig("work", null), settings: AppSettings = this.settings) =
        WidgetContent.account("work", state, config, settings, now, strings)

    @Test
    fun `shows the bars with percentages and short reset times, the session as a countdown`() {
        val widget = content(state(), WidgetConfig("work", WidgetKind.Bars.defaultBars))

        assertNull(widget.problem)
        assertEquals("Work", widget.name)
        assertEquals(listOf("session", "week", "credits"), widget.sections.map { it.key })
        assertEquals(listOf("37% · 1.5h", "82% · 2d3h", "25%"), widget.sections.map { it.shortText })
        val countdown = widget.sections.first().shortCountdown!!
        assertEquals("37%% · %s", countdown.text)
        assertEquals(now.plus(Duration.ofMinutes(90)), countdown.countdownTo)
        assertEquals("Updated 09:55", widget.updatedText)
        assertFalse(widget.stale)
    }

    @Test
    fun `the details show every bar with the session's reset line as a countdown`() {
        val widget = content(state())

        assertEquals(listOf("session", "week", "limit:weekly_scoped:opus", "credits"), widget.sections.map { it.key })
        val reset = widget.sections.first().lines.first()
        assertEquals("Resets 11:30 · in %s · pace 70%%", reset.text)
        assertEquals(now.plus(Duration.ofMinutes(90)), reset.countdownTo)
        assertEquals("Resets Friday 13:00 · in 2d3h · pace 70%", widget.sections[1].lines.first().text)
        assertNull(widget.sections[1].lines.first().countdownTo)
    }

    @Test
    fun `the caption adds the forecast, below it only a limit warning - limit resets are the chip`() {
        val offer = LimitResetGrant("g1", LimitResetKind.Full, 1, 1, null, now.plus(Duration.ofDays(1)), paused = false, useRequiresLimit = false)
        val withOffer = snapshot().copy(limitResets = LimitResetStatus(eligible = true, grants = listOf(offer)))
        val state = state(withOffer).copy(
            sessionForecast = UsageForecast(ForecastKind.ResetFirst, projectedPercent = 51.6),
            weeklyForecast = UsageForecast(ForecastKind.Limit, Duration.ofHours(20), projectedPercent = 100.0),
        )
        val widget = content(state)

        assertEquals(listOf("Resets 11:30 · in %s · pace 70%% · forecast 52%%"), widget.sections[0].lines.map { it.text })
        val week = widget.sections[1].lines
        assertEquals("Resets Friday 13:00 · in 2d3h · pace 70% · forecast 100%", week[0].text)
        assertEquals(2, week.size, "the limit warning stays, the limit reset line goes")
        assertTrue(week[1].emphasized)
    }

    @Test
    fun `only the chosen bars, also a chosen limit that isn't reported is just left out`() {
        val widget = content(state(), WidgetConfig("work", setOf("week", "limit:weekly_scoped:opus", "limit:gone")))
        assertEquals(listOf("week", "limit:weekly_scoped:opus"), widget.sections.map { it.key })
    }

    @Test
    fun `values older than two background intervals are stale, and the widget is redrawn when they turn stale`() {
        val fresh = content(state(snapshot(fetchedAt = now.minus(Duration.ofMinutes(29)))))
        assertFalse(fresh.stale)
        assertEquals(now.plus(Duration.ofMinutes(1)), fresh.nextChange)

        val old = content(state(snapshot(fetchedAt = now.minus(Duration.ofMinutes(30)))))
        assertTrue(old.stale)
        assertNull(old.problem, "old values are still shown, greyed out")
        assertEquals("Updated 09:30", old.updatedText)

        val withoutBackground = settings.copy(backgroundInterval = null)
        assertTrue(content(state(snapshot(fetchedAt = now.minus(Duration.ofMinutes(10)))), settings = withoutBackground).stale)
    }

    @Test
    fun `redrawn when the session's next hour has passed`() {
        val widget = content(state(snapshot(fetchedAt = now)))
        // Resets in 1.5h: one full hour is left from 10:30.
        assertEquals(now.plus(Duration.ofMinutes(30)), widget.nextChange)
        assertEquals(0.3, widget.sessionRemaining!!, 1e-9)
        assertEquals(51.0 / 168.0, 1 - widget.weeklyPace!!, 1e-9)
    }

    @Test
    fun `messages instead of bars`() {
        assertEquals(WidgetProblem.AccountRemoved, content(null).problem)
        assertEquals(WidgetProblem.LoginRequired, content(state(hasToken = false)).problem)
        assertEquals(WidgetProblem.NoData, content(state(snapshot = null, status = null)).problem)
        assertEquals(
            WidgetProblem.Offline,
            content(state(snapshot = null, status = UsageFetchStatus.NetworkError, error = FetchError.NoInternet)).problem,
        )

        val offline = state(status = UsageFetchStatus.NetworkError, error = FetchError.NoInternet)
        assertNull(content(offline).problem, "recent values are shown while briefly offline")
        val staleOffline = offline.copy(snapshot = snapshot(fetchedAt = now.minus(Duration.ofHours(1))))
        assertEquals(WidgetProblem.Offline, content(staleOffline).problem)
        val staleServerError = staleOffline.copy(error = FetchError.Http(500))
        assertNull(content(staleServerError).problem, "a server error isn't \"offline\": the old values are shown greyed out")
    }

    @Test
    fun `a window that has reset since the last fetch shows as empty`() {
        val old = snapshot().copy(sessionResetsAt = now.minus(Duration.ofMinutes(1)))
        val widget = content(state(old))
        val session = widget.sections.first()
        assertEquals("0%", session.shortText)
        assertTrue(session.section.outlineOnly)
        assertNull(widget.sessionRemaining)
    }

    @Test
    fun `the configuration survives a round trip, and an unreadable one is null`() {
        val config = WidgetConfig("work", setOf("session", "limit:weekly_scoped:opus"))
        assertEquals(config, WidgetConfig.fromJson(config.toJson()))
        assertEquals(WidgetConfig(null, null), WidgetConfig.fromJson(WidgetConfig(null, null).toJson()))
        assertNull(WidgetConfig.fromJson("not json"))
    }
}

/** A fresh process - a widget redrawn after a reboot - shows the last fetch complete, not only
 * what the history keeps. */
class PersistedSnapshotTest {
    private var now = Instant.parse("2026-12-09T10:00:00Z")
    private val dir: File = Files.createTempDirectory("aiquota-snapshot").toFile()
    private val accounts = JsonFileAccountStore(File(dir, "accounts.json"))
    private val tokens = InMemoryTokenStore()
    private val usage = FakeUsageSource()

    private fun monitor() = AccountMonitor(
        accounts, tokens, usage, File(dir, "history"), clock = { now },
        stateStore = JsonFileMonitorStateStore(File(dir, "monitor.json")),
        strings = { Strings(AppLanguage.English, ZoneOffset.UTC) },
    )

    private val snapshot = UsageSnapshot(
        37, 82, now.plus(Duration.ofHours(2)), now.plus(Duration.ofDays(3)), now,
        BigDecimal("12.50"), BigDecimal("50.00"), "EUR", 37.4, 81.6,
        listOf(UsageLimitInfo("weekly_scoped:opus", "weekly", "Opus", 40.5, now.plus(Duration.ofDays(2)), 50.0)),
        LimitResetStatus(true, listOf(LimitResetGrant("g1", LimitResetKind.Session, 1, 2, null, now.plus(Duration.ofDays(5)), false, true))),
    )

    @Test
    fun `restores the last fetch with its limits, credits and limit resets`() = runTest {
        accounts.save(SavedAccount("work", "id-work", "Work", null, now))
        tokens.save("work", TokenSet("access", null, null, null))
        usage.results["work"] = UsageFetchResult(UsageFetchStatus.Ok, snapshot)
        monitor().fetchDue()

        now = now.plus(Duration.ofMinutes(20))
        assertEquals(snapshot, monitor().states.value.single().snapshot)
    }

    @Test
    fun `a window that has reset meanwhile is restored as empty`() = runTest {
        accounts.save(SavedAccount("work", "id-work", "Work", null, now))
        tokens.save("work", TokenSet("access", null, null, null))
        usage.results["work"] = UsageFetchResult(UsageFetchStatus.Ok, snapshot)
        monitor().fetchDue()

        now = now.plus(Duration.ofHours(3))
        val restored = monitor().states.value.single().snapshot!!
        assertEquals(0, restored.sessionPercent)
        assertNull(restored.sessionResetsAt)
        assertEquals(82, restored.weeklyPercent)
        assertEquals(snapshot.additionalLimits, restored.additionalLimits)
    }

    @Test
    fun `refresh fetches only the one account`() = runTest {
        listOf("work", "home").forEach {
            accounts.save(SavedAccount(it, "id-$it", it, null, now))
            tokens.save(it, TokenSet("access-$it", null, null, null))
            usage.results[it] = UsageFetchResult(UsageFetchStatus.Ok, snapshot)
        }
        val monitor = monitor()
        monitor.fetchDue()
        usage.fetched.clear()

        monitor.refresh("home")
        assertEquals(listOf("home"), usage.fetched)
    }
}
