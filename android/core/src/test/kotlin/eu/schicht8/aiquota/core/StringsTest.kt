package eu.schicht8.aiquota.core

import java.net.SocketException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class StringsTest {
    private val english = Strings(AppLanguage.English, ZoneId.of("Europe/Berlin"))
    private val german = Strings(AppLanguage.German, ZoneId.of("Europe/Berlin"))

    @Test
    fun `a ring's description names value, forecast and pace in percent`() {
        assertEquals(
            "Sitzung 30 Prozent, Prognose 52 Prozent, Pace 14 Prozent",
            german.ringDescription("Sitzung", 30, 51.6, 0.14),
        )
        assertEquals(
            "Week 31 percent, forecast 64 percent, pace 72 percent",
            english.ringDescription("Week", 31, 64.0, 0.72),
        )
    }

    @Test
    fun `a ring's description leaves out what isn't known`() {
        assertEquals("Woche 31 Prozent", german.ringDescription("Woche", 31, null, null))
        assertEquals("Session 30 percent, pace 14 percent", english.ringDescription("Session", 30, null, 0.14))
    }

    /** Tuesday, 24 Nov 2026, 09:31 in Berlin. */
    private val now = Instant.parse("2026-11-24T08:31:00Z")

    @Test
    fun `countdowns show seconds below a day, days and hours from a day on`() {
        assertEquals("4:18:29", Strings.formatClock(Duration.ofSeconds(4 * 3600 + 18 * 60 + 29)))
        assertEquals("0:00:05", Strings.formatClock(Duration.ofSeconds(5)))
        assertEquals("1d 23h", Strings.formatClock(Duration.ofHours(47).plusMinutes(10)))
        assertEquals("0:00:00", Strings.formatClock(Duration.ofSeconds(-3)))
    }

    @Test
    fun `a tile's caption has the countdown and the reset, with the weekday on another day`() {
        assertEquals("4:19:00 · Reset 13:50", german.tileCaption(Instant.parse("2026-11-24T12:50:00Z"), now))
        assertEquals("1d 23h · resets Thu 09:00", english.tileCaption(Instant.parse("2026-11-26T08:00:00Z"), now))
        assertEquals("in Kürze · Reset 09:30", german.tileCaption(Instant.parse("2026-11-24T08:30:00Z"), now))
    }

    @Test
    fun `the overview's subtitle counts accounts and names the latest fetch`() {
        assertEquals("3 Konten · Stand 09:31", german.overviewSubtitle(3, now))
        assertEquals("1 account", english.overviewSubtitle(1, null))
    }

    @Test
    fun `pace chips say whether usage is on track`() {
        assertEquals("Pace Woche 72% · gut im Plan", german.paceChip(session = false, pacePercent = 72, onTrack = true))
        assertEquals("Session pace 40% · above pace", english.paceChip(session = true, pacePercent = 40, onTrack = false))
    }

    @Test
    fun `the forecast warning names the time, and the day when it isn't today`() {
        assertEquals("Prognose: Sitzungslimit um 10:58 erreicht", german.forecastHitsLimit(true, Instant.parse("2026-11-24T09:58:00Z"), now))
        assertEquals(
            "Forecast: weekly limit reached on Fri at 14:00",
            english.forecastHitsLimit(false, Instant.parse("2026-11-27T13:00:00Z"), now),
        )
    }

    @Test
    fun `a limit reset chip names count, kind and deadline`() {
        val offer = LimitResetOffer(LimitResetKind.Full, 1, Instant.parse("2026-11-26T22:00:00Z"))
        assertEquals("1 Komplett-Reset · bis Do 23:00", german.limitResetChip(offer, now))
    }

    @Test
    fun `the details' status names the next fetch in whole minutes, rounded up`() {
        assertEquals("Stand 09:31 · nächste Abfrage in 4 Min.", german.detailsStatus(now, now.plusSeconds(190), now))
        assertEquals("Updated 09:31", english.detailsStatus(now, now, now))
    }

    @Test
    fun `below a ring the reset is today or on a weekday`() {
        assertEquals("Reset heute 13:50", german.ringResetLine(Instant.parse("2026-11-24T12:50:00Z"), now))
        assertEquals("Resets Fri 09:00", english.ringResetLine(Instant.parse("2026-11-27T08:00:00Z"), now))
    }

    @Test
    fun `the forecast chip names what is known`() {
        assertEquals("Prognose: Sitzung 52% · Woche 64%", german.forecastChip(52, 64))
        assertEquals("Forecast: week 64%", english.forecastChip(null, 64))
        assertEquals("Pace Sitzung 14%", german.paceChip(session = true, pacePercent = 14, onTrack = null))
    }

    @Test
    fun `errors are in the app's language, without the system's English messages`() {
        assertEquals("Fehler beim Abrufen (Verbindung unterbrochen)", german.fetchFailed(FetchError.ConnectionLost))
        assertEquals("Fehler beim Abrufen (Unerwartetes Antwortformat)", german.fetchFailed(FetchError.UnexpectedFormat))
        assertEquals("Unerwarteter Fehler (KeyStoreException)", german.fetchError(FetchError.Other("KeyStoreException")))
        assertEquals("Download fehlgeschlagen (zu viele Weiterleitungen)", german.updateFailed(UpdateFailure.TooManyRedirects))
        assertEquals("Download failed (too many redirects)", english.updateFailed(UpdateFailure.TooManyRedirects))
        assertEquals("Anmeldung fehlgeschlagen: Verbindung unterbrochen", german.loginError(SocketException("Connection reset")))
        assertEquals("Anmeldung fehlgeschlagen: Unerwarteter Fehler (IllegalStateException)", german.loginError(IllegalStateException("locked")))
    }

    @Test
    fun `a failed login is explained without the server's English answer`() {
        assertEquals("Anmeldung fehlgeschlagen: Anmeldung wurde abgelehnt", german.loginError(LoginError.Rejected("access_denied")))
        assertEquals("Anmeldung fehlgeschlagen: Anmeldung wurde abgelehnt (server_error)", german.loginError(LoginError.Rejected("server_error")))
        assertEquals("Login failed: Token exchange failed (HTTP 400)", english.loginError(LoginError.TokenExchangeFailed(400)))
    }

    @Test
    fun `percentages have no space before the sign, rounded as in the Windows app`() {
        assertEquals("62%", german.percent(62))
        assertEquals("12%", german.percent(12.5))
        assertEquals("14%", english.percent(13.5))
    }

    @Test
    fun `a screen reader hears each bar of the week chart`() {
        assertEquals("Mo 62%", german.chartBarDescription("Mo", 62.4, forecast = false))
        assertEquals("Forecast Fri 64%", english.chartBarDescription("Fri", 64.0, forecast = true))
        assertEquals("Di –", german.chartBarDescription("Di", null, forecast = false))
    }

    @Test
    fun `the limit reset banner names the count and until when`() {
        val offer = LimitResetOffer(LimitResetKind.Full, 1, Instant.parse("2026-11-26T22:00:00Z"))
        assertEquals("1 Komplett-Reset verfügbar", german.limitResetBannerTitle(offer))
        assertEquals("Einlösbar bis Do 23:00 · in 2d13h", german.limitResetBannerDetail(offer, now))
    }

    @Test
    fun `a card's status while refreshing and after a failed fetch keeps the last values' time`() {
        val fetched = Instant.parse("2026-11-24T07:12:00Z")
        assertEquals("Wird aktualisiert… · zuletzt 08:12", german.refreshingSince(fetched))
        assertEquals("Werte von 08:12 · 31% / 40%", german.staleValues(fetched, 31, 40))
        assertEquals("Values from 08:12 · 31% / 40%", english.staleValues(fetched, 31, 40))
    }

    @Test
    fun `the overview subtitle says when accounts are being refreshed`() {
        assertEquals("3 Konten · Stand 09:31", german.overviewSubtitle(3, now))
        assertEquals("3 Konten · Wird aktualisiert…", german.overviewSubtitle(3, now, fetching = true))
        assertEquals("1 account · Refreshing…", english.overviewSubtitle(1, null, fetching = true))
    }

    @Test
    fun `collecting data keeps the shared text and splits off its title`() {
        val text = german.collectingData(3, Duration.ofHours(1), Duration.ofMinutes(45))
        assertEquals("Sammle Daten… " + german.collectingDataHint(3, Duration.ofHours(1), Duration.ofMinutes(45)), text)
        assertEquals("2 von 3", german.collectingProgress(2, 3))
        assertEquals("2 of 3", english.collectingProgress(2, 3))
    }

    @Test
    fun `the empty heatmap's text joins both sentences`() {
        assertEquals(
            "Im letzten Jahr wurde noch keine Nutzung aufgezeichnet. Ab heute füllt sich die Übersicht mit jedem Abruf.",
            german.heatmapNoUsageYetText,
        )
    }

    @Test
    fun `the note on background updates says from which interval there's no session forecast`() {
        val delay = "Android may delay background updates to save battery."

        assertEquals(delay, english.backgroundNote(null))
        assertEquals(delay, english.backgroundNote(Duration.ofMinutes(30)))
        assertEquals(
            "$delay At intervals over 30 minutes there's no session forecast while the app is closed.",
            english.backgroundNote(Duration.ofMinutes(60)),
        )
    }
}
