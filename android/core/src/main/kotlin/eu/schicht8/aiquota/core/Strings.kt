package eu.schicht8.aiquota.core

import kotlinx.coroutines.TimeoutCancellationException
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AppLanguage { English, German }

/**
 * All user-visible text, in German and English - the texts and formats of the Windows app's
 * AIQuota/Localization/Strings.cs, so both apps read the same. Times are shown in [zone].
 * Numbers and durations are formatted by hand, independent of the device's locale, as on
 * Windows.
 */
class Strings(val language: AppLanguage, val zone: ZoneId = ZoneId.systemDefault()) {
    private fun t(de: String, en: String) = if (language == AppLanguage.German) de else en

    // ------------------------------------------------------------------ app and accounts

    val appTitle get() = "AIQuota"
    val accountUnnamed get() = t("Konto (Name noch unbekannt)", "Account (name not known yet)")

    /** The account's short name or profile label, or that it isn't known yet. */
    fun accountName(account: SavedAccount): String = account.displayName ?: accountUnnamed
    val addAccount get() = t("Konto hinzufügen", "Add account")
    val noAccountsTitle get() = t("Noch kein Konto", "No account yet")
    /** Below [noAccountsTitle] on the empty overview. */
    val noAccounts get() = t(
        "Melde dich mit deinem Claude-Konto an, um seine Nutzung zu sehen.",
        "Log in with your Claude account to see its usage.",
    )
    val featureCountdown get() = t("Sitzung und Woche mit Reset-Countdown", "Session and week with reset countdown")
    val featureNotify get() = t("Hinweis bei 90% und vor dem Sitzungslimit", "Alerts at 90% and before the session limit")
    val featureWidgets get() = t("Widgets für den Startbildschirm", "Home screen widgets")
    val addingAccount get() = t("Konto wird hinzugefügt", "Adding account")
    val logInWithClaude get() = t("Mit Claude anmelden", "Log in with Claude")
    val loginOpensBrowser get() = t("Die Anmeldung öffnet deinen Browser.", "Logging in opens your browser.")
    val loginRequired get() = t("Anmeldung erforderlich", "Login required")
    val logIn get() = t("Anmelden", "Log in")
    val logInAgain get() = t("Erneut anmelden", "Log in again")
    val rename get() = t("Umbenennen", "Rename")
    val remove get() = t("Entfernen", "Remove")
    val moreOptions get() = t("Weitere Optionen", "More options")
    val refresh get() = t("Aktualisieren", "Refresh")
    val dialogOk get() = "OK"
    val dialogCancel get() = t("Abbrechen", "Cancel")
    val renameAccountTitle get() = t("Konto umbenennen", "Rename account")
    fun renameAccountPrompt(label: String) = t(
        "Kurzname für $label (z. B. \"Privat\" oder \"Arbeit\"). Leer lassen, um den Namen aus dem Konto zu verwenden.",
        "Short name for $label (e.g. \"Private\" or \"Work\"). Leave empty to use the account's own name.",
    )
    fun confirmRemoveAccount(name: String) = t(
        "Das Konto \"$name\" aus AI Quota entfernen?\n\nSeine Anmeldung wird von diesem Gerät gelöscht. Sein Nutzungsverlauf bleibt erhalten.",
        "Remove the account \"$name\" from AI Quota?\n\nIts sign-in is deleted from this device. Its usage history is kept.",
    )

    // Login
    val addAccountHeading get() = t("Weiteres Claude-Konto hinzufügen", "Add another Claude account")
    fun loginAgainHeading(name: String) = t("Erneut anmelden als $name", "Log in again as $name")
    val addAccountText get() = t(
        "Die Anmeldung verwendet das Konto, mit dem du gerade im Browser bei claude.ai angemeldet bist.\n\nUm ein anderes Konto anzumelden, wechsle vorher auf claude.ai das Konto - oder kopiere den Anmeldelink und öffne ihn in einem privaten Browser-Tab.",
        "The sign-in uses the account you're currently signed in with on claude.ai in your browser.\n\nTo sign in with a different account, switch accounts on claude.ai first - or copy the sign-in link and open it in a private browser tab.",
    )
    val addAccountOpenBrowser get() = t("Im Browser öffnen", "Open in browser")
    val addAccountCopyLink get() = t("Link kopieren", "Copy link")
    val loginInProgress get() = t("Warte auf die Anmeldung im Browser…", "Waiting for the sign-in in the browser…")
    val loginNoBrowserHint get() = t(
        "Kein Browser geöffnet? Kopiere den Link und öffne ihn selbst.",
        "No browser opened? Copy the link and open it yourself.",
    )
    val loginLinkCopied get() = t(
        "Anmeldelink kopiert. Öffne ihn im Browser - danach geht es hier weiter.",
        "Sign-in link copied. Open it in the browser - this continues afterwards.",
    )
    fun loginFailed(message: String) = t("Anmeldung fehlgeschlagen: $message", "Login failed: $message")
    fun loginRejected(error: String) = t("Anmeldung wurde abgelehnt: $error", "Login was declined: $error")
    val loginInvalidResponse get() = t(
        "Ungültige Antwort vom Login (Code oder State fehlt/stimmt nicht überein).",
        "Invalid response from login (missing or mismatched code/state).",
    )
    val loginTimedOut get() = t("Keine Anmeldung innerhalb von 5 Minuten.", "No sign-in within 5 minutes.")
    fun tokenExchangeFailed(status: Int, text: String) =
        t("Token-Austausch fehlgeschlagen ($status): $text", "Token exchange failed ($status): $text")
    val loopbackNoPort get() = t(
        "Konnte keinen lokalen Port für den OAuth-Redirect belegen.",
        "Could not bind a local port for the OAuth redirect.",
    )
    val loopbackSuccessTitle get() = t("Anmeldung erfolgreich", "Login successful")
    val loopbackSuccessBody get() = t("Du kannst jetzt zur App zurückkehren.", "You can return to the app now.")
    val loopbackReturnToApp get() = t("Zurück zu AI Quota", "Back to AI Quota")
    val loopbackFailureTitle get() = t("Anmeldung fehlgeschlagen", "Login failed")
    fun loginAccountAlreadyAdded(name: String) = t(
        "\"$name\" ist bereits in der Kontoliste. Seine Anmeldung wurde erneuert.",
        "\"$name\" is already in the account list. Its sign-in has been renewed.",
    )
    fun loginDifferentAccount(signedIn: String, expected: String) = t(
        "Du hast dich als \"$signedIn\" angemeldet, nicht als \"$expected\". \"$signedIn\" wurde als eigenes Konto hinzugefügt.",
        "You signed in as \"$signedIn\", not as \"$expected\". \"$signedIn\" has been added as a separate account.",
    )
    fun loginDifferentExistingAccount(signedIn: String, expected: String) = t(
        "Du hast dich als \"$signedIn\" angemeldet, nicht als \"$expected\". Die Anmeldung von \"$signedIn\" wurde erneuert; \"$expected\" braucht weiterhin eine neue Anmeldung.",
        "You signed in as \"$signedIn\", not as \"$expected\". The sign-in of \"$signedIn\" has been renewed; \"$expected\" still needs a new login.",
    )

    fun loginError(error: Throwable): String = loginFailed(
        when (error) {
            is LoginError.Rejected -> loginRejected(error.error)
            LoginError.InvalidResponse -> loginInvalidResponse
            is LoginError.TokenExchangeFailed -> tokenExchangeFailed(error.status, error.text)
            LoginError.NoPort -> loopbackNoPort
            is TimeoutCancellationException -> loginTimedOut
            else -> unexpectedError(error)
        },
    )

    /** What [AccountMonitor.addLogin] has to say about where a login went. */
    fun loginMessage(message: LoginMessage): String = when (message) {
        is LoginMessage.AlreadyAdded -> loginAccountAlreadyAdded(message.name ?: accountUnnamed)
        is LoginMessage.DifferentAccount -> loginDifferentAccount(message.signedIn ?: accountUnnamed, message.expected ?: accountUnnamed)
        is LoginMessage.DifferentExistingAccount ->
            loginDifferentExistingAccount(message.signedIn ?: accountUnnamed, message.expected ?: accountUnnamed)
    }

    // ------------------------------------------------------------------ status

    val refreshing get() = t("Wird aktualisiert…", "Refreshing…")
    val pleaseReauth get() = t("Bitte erneut anmelden", "Please log in again")
    fun statusUpdated(time: Instant) = t("Stand: ${time.local().format(HMS)}", "Updated: ${time.local().format(HMS)}")
    fun fetchFailed(error: FetchError) = t("Fehler beim Abrufen (${fetchError(error)})", "Error fetching data (${fetchError(error)})")

    fun fetchError(error: FetchError): String = when (error) {
        FetchError.NoInternet -> t("Keine Internetverbindung", "No internet connection")
        FetchError.Timeout -> t("Zeitüberschreitung", "Timed out")
        FetchError.ConnectionLost -> t("Verbindung unterbrochen", "Connection lost")
        FetchError.NoSecureConnection -> t("Keine sichere Verbindung möglich", "No secure connection possible")
        FetchError.EmptyResponse -> t("Leere Antwort", "Empty response")
        FetchError.EmptyTokenResponse -> t("Leere Antwort beim Erneuern der Anmeldung", "Empty response while renewing the sign-in")
        is FetchError.Http -> "HTTP ${error.status}"
        FetchError.UnexpectedFormat -> t("Unerwartetes Antwortformat", "Unexpected response format")
        is FetchError.Other -> t("Unerwarteter Fehler (${error.type})", "Unexpected error (${error.type})")
    }

    /** An exception no one expected, e.g. from the Keystore or the storage. */
    fun unexpectedError(error: Throwable): String = fetchError(fetchErrorOf(error))

    // ------------------------------------------------------------------ usage sections

    val sessionTitle get() = t("Sitzung (5h)", "Session (5h)")
    val weekTitle get() = t("Woche", "Week")
    val creditsTitle get() = t("Nutzungsguthaben", "Usage credits")
    val sessionNotStarted get() = t("Nicht gestartet – beginnt mit deiner nächsten Nachricht", "Not started – begins with your next message")

    /** "Resets 14:30 · in 1.5h" - with the weekday ("Resets Monday 09:00 · …") when the reset
     * isn't today. */
    fun resetLine(resetsAt: Instant, now: Instant): String {
        val local = resetsAt.local()
        val time = local.format(HM)
        val day = if (local.toLocalDate() == now.local().toLocalDate()) time else "${weekdayName(local)} $time"
        return t("Reset $day · ${countdown(resetsAt, now)}", "Resets $day · ${countdown(resetsAt, now)}")
    }

    /** A usage ring's content description: "Session 30 percent, forecast 52 percent, pace 14
     * percent" - forecast and pace only when given. [paceFraction]: 0-1 of the window. */
    fun ringDescription(label: String, percent: Int, projectedPercent: Double?, paceFraction: Double?): String {
        val parts = mutableListOf(t("$label $percent Prozent", "$label $percent percent"))
        projectedPercent?.let { p ->
            val value = p.coerceIn(0.0, 100.0).roundHalfEven()
            parts += t("Prognose $value Prozent", "forecast $value percent")
        }
        paceFraction?.let { f ->
            val value = (f.coerceIn(0.0, 1.0) * 100).roundHalfEven()
            parts += t("Pace $value Prozent", "pace $value percent")
        }
        return parts.joinToString(", ")
    }

    // ------------------------------------------------------------------ overview (redesign)

    /** "3 accounts · updated 09:31", without the time while nothing has been fetched yet; while
     * [fetching], "3 accounts · Refreshing…". */
    fun overviewSubtitle(accounts: Int, updated: Instant?, fetching: Boolean = false): String {
        val count = if (accounts == 1) t("1 Konto", "1 account") else t("$accounts Konten", "$accounts accounts")
        if (fetching) return "$count · $refreshing"
        return updated?.let { count + t(" · Stand ${it.local().format(HM)}", " · updated ${it.local().format(HM)}") } ?: count
    }

    // Card states
    val firstFetch get() = t("Erster Abruf…", "First fetch…")
    val retry get() = t("Erneut", "Retry")
    /** "Wird aktualisiert… · zuletzt 09:26" - refreshing, with the shown values' time. */
    fun refreshingSince(time: Instant) = t("Wird aktualisiert… · zuletzt ${time.local().format(HM)}", "Refreshing… · last ${time.local().format(HM)}")
    /** "Werte von 08:12 · 31% / 40%" - after a failed fetch: the last values (session / week). */
    fun staleValues(time: Instant, sessionPercent: Int, weekPercent: Int) =
        t("Werte von ${time.local().format(HM)} · $sessionPercent% / $weekPercent%", "Values from ${time.local().format(HM)} · $sessionPercent% / $weekPercent%")

    val forecastLegend get() = t("Schraffur = Prognose bis Reset", "Hatched = forecast until reset")
    val sessionTileLabel get() = t("Sitzung · 5 h", "Session · 5 h")
    val notStartedShort get() = t("Nicht gestartet", "Not started")

    /** A tile's caption: "4:18:29 · Reset 13:50", "1d 23h · Reset Fr 09:00". */
    fun tileCaption(resetsAt: Instant, now: Instant): String {
        val remaining = Duration.between(now, resetsAt)
        val clock = if (remaining.isNegative || remaining.isZero) t("in Kürze", "shortly") else formatClock(remaining)
        return t("$clock · Reset ${shortDayTime(resetsAt, now)}", "$clock · resets ${shortDayTime(resetsAt, now)}")
    }

    /** The session window's short name, "Session" (the week's is [weekTitle]). */
    val sessionName get() = t("Sitzung", "Session")

    /** "Week pace 72% · on track" - on track while usage isn't above the pace; without the
     * verdict when [onTrack] is null. */
    fun paceChip(session: Boolean, pacePercent: Int, onTrack: Boolean?): String {
        val window = if (session) sessionName else weekTitle
        val chip = t("Pace $window $pacePercent%", "$window pace $pacePercent%")
        val verdict = onTrack?.let { if (it) t("gut im Plan", "on track") else t("über Plan", "above pace") }
        return verdict?.let { "$chip · $it" } ?: chip
    }

    /** "1 full reset · until Thu 23:00" - an available limit reset as a chip. */
    fun limitResetChip(offer: LimitResetOffer, now: Instant): String {
        val text = "${offer.count} ${limitResetName(offer.kind, offer.count)}"
        return offer.firstEndsAt?.let { text + t(" · bis ${shortDayTime(it, now)}", " · until ${shortDayTime(it, now)}") } ?: text
    }

    /** "Forecast: session limit reached at 10:58" ("on Fri at 14:00" for another day). */
    fun forecastHitsLimit(session: Boolean, at: Instant, now: Instant): String {
        val local = at.local()
        val today = local.toLocalDate() == now.local().toLocalDate()
        val time = local.format(HM)
        val window = if (session) t("Sitzungslimit", "session limit") else t("Wochenlimit", "weekly limit")
        val moment = if (today) t("um $time", "at $time") else t("am ${weekdayShort(local)} um $time", "on ${weekdayShort(local)} at $time")
        return t("Prognose: $window $moment erreicht", "Forecast: $window reached $moment")
    }

    val pullToRefresh get() = t("Zum Aktualisieren ziehen", "Pull to refresh")

    // ------------------------------------------------------------------ details (redesign)

    /** "Updated 09:31 · next fetch in 4 min" - without the next fetch when it's due. */
    fun detailsStatus(fetchedAt: Instant, nextFetchAt: Instant?, now: Instant): String {
        val updated = t("Stand ${fetchedAt.local().format(HM)}", "Updated ${fetchedAt.local().format(HM)}")
        val minutes = nextFetchAt?.let { Duration.between(now, it) }?.takeIf { !it.isNegative && !it.isZero }
            ?.let { (it.toSeconds() + 59) / 60 } ?: return updated
        return updated + t(" · nächste Abfrage in $minutes Min.", " · next fetch in $minutes min")
    }

    /** Below a ring: "Reset today 13:50", "Reset Fri 09:00". */
    fun ringResetLine(resetsAt: Instant, now: Instant): String {
        val local = resetsAt.local()
        return if (local.toLocalDate() == now.local().toLocalDate()) {
            t("Reset heute ${local.format(HM)}", "Resets today ${local.format(HM)}")
        } else {
            t("Reset ${weekdayShort(local)} ${local.format(HM)}", "Resets ${weekdayShort(local)} ${local.format(HM)}")
        }
    }

    /** "Forecast: session 52% · week 64%" - either part only when known. */
    fun forecastChip(sessionPercent: Int?, weekPercent: Int?): String {
        val parts = listOfNotNull(
            sessionPercent?.let { t("Sitzung $it%", "session $it%") },
            weekPercent?.let { t("Woche $it%", "week $it%") },
        )
        return t("Prognose: ", "Forecast: ") + parts.joinToString(" · ")
    }

    val furtherLimitsTitle get() = t("Weitere Limits", "Further limits")

    /** "1 full reset available". */
    fun limitResetBannerTitle(offer: LimitResetOffer) =
        t("${offer.count} ${limitResetName(offer.kind, offer.count)} verfügbar", "${offer.count} ${limitResetName(offer.kind, offer.count)} available")

    /** "Use by Thu 23:00 · in 1d13h", or null without an end. */
    fun limitResetBannerDetail(offer: LimitResetOffer, now: Instant): String? = offer.firstEndsAt?.let { end ->
        t("Einlösbar bis ${shortDayTime(end, now)} · ${countdown(end, now)}", "Use by ${shortDayTime(end, now)} · ${countdown(end, now)}")
    }

    /** "62%" - in German, too, without a space, as in the Windows app. */
    fun percent(value: Int): String = "$value%"
    fun percent(value: Double): String = percent(value.roundHalfEven())

    /** A bar of the 7-day chart for a screen reader: "Mon 62%", "Forecast Fri 64%", and "Tue –"
     * without a value. [label]: the day. */
    fun chartBarDescription(label: String, percent: Double?, forecast: Boolean): String {
        val bar = "$label ${percent?.let(::percent) ?: "–"}"
        return if (forecast) "$legendForecast $bar" else bar
    }

    val historySubtitle get() = t("Woche kumuliert", "Week, cumulative")
    val today get() = t("Heute", "Today")
    val legendForecast get() = t("Prognose", "Forecast")

    /** The 7-day chart's forecast bar when tapped: "Forecast Fri 09:00 · 64%". */
    fun chartForecastPoint(time: Instant, percent: Double): String {
        val local = time.local()
        return t("Prognose ", "Forecast ") + "${weekdayShort(local)} ${local.format(HM)} · ${percent.roundHalfEven()}%"
    }

    val heatmapPreviewTitle get() = t("Jahres-Heatmap", "Yearly heatmap")
    val open get() = t("Öffnen", "Open")

    /** " · pace 43%", or empty without a pace. */
    fun paceSuffix(pacePercent: Int?) = pacePercent?.let { t(" · Pace $it%", " · pace $it%") } ?: ""
    /** " · Prognose 52%" - a widget caption's forecast at the reset. */
    fun forecastSuffix(projectedPercent: Int) = t(" · Prognose $projectedPercent%", " · forecast $projectedPercent%")

    fun forecastLimitIn(timeToLimit: Duration) = t(
        "Limit in ~${formatDuration(timeToLimit)} beim aktuellen Verbrauch",
        "Limit in ~${formatDuration(timeToLimit)} at current rate",
    )
    val forecastResetFirst get() = t("Reset kommt beim aktuellen Verbrauch vor dem Limit", "On track to reset first")

    fun creditsAmount(used: BigDecimal, limit: BigDecimal, currency: String) = t(
        "${formatMoney(used)} $currency von ${formatMoney(limit)} $currency",
        "${formatMoney(used)} $currency of ${formatMoney(limit)} $currency",
    )

    /** Name of an additional limit: its window plus what it's scoped to, e.g. "Week · Opus". */
    fun limitLabel(limit: UsageLimitInfo): String {
        val window = when (limit.group.lowercase()) {
            "session" -> sessionTitle
            "weekly" -> weekTitle
            else -> UsageLimitParser.titleCase(limit.group)
        }
        return limit.name?.let { "$window · $it" } ?: window
    }

    fun limitAllowanceLine(sharePercent: Double) = t(
        "Darf bis zu ${sharePercent.roundHalfEven()}% des Wochenlimits nutzen",
        "Can use up to ${sharePercent.roundHalfEven()}% of the weekly limit",
    )

    /** "↺ 1 weekly reset available · use by Sun 23:59 (in 3d4h)". */
    fun limitResetLine(offer: LimitResetOffer, now: Instant): String {
        val name = limitResetName(offer.kind, offer.count)
        var text = t("↺ ${offer.count} $name verfügbar", "↺ ${offer.count} $name available")
        offer.firstEndsAt?.let { end ->
            text += t(
                " · einlösbar bis ${shortDayTime(end, now)} (${countdown(end, now)})",
                " · use by ${shortDayTime(end, now)} (${countdown(end, now)})",
            )
        }
        return text
    }

    private fun limitResetName(kind: LimitResetKind, count: Int): String = when (kind) {
        LimitResetKind.Session -> if (count == 1) t("5-Stunden-Reset", "5-hour reset") else t("5-Stunden-Resets", "5-hour resets")
        LimitResetKind.Weekly -> if (count == 1) t("Wochen-Reset", "weekly reset") else t("Wochen-Resets", "weekly resets")
        LimitResetKind.Model -> if (count == 1) t("Fable-Reset", "Fable reset") else t("Fable-Resets", "Fable resets")
        LimitResetKind.Full -> if (count == 1) t("Komplett-Reset", "full reset") else t("Komplett-Resets", "full resets")
    }

    // ------------------------------------------------------------------ screens and settings

    val back get() = t("Zurück", "Back")
    val moveUp get() = t("Nach oben", "Move up")
    val moveDown get() = t("Nach unten", "Move down")
    val openHeatmap get() = t("Jahresübersicht anzeigen", "Show yearly heatmap")
    val openUsagePage get() = t("Nutzungsseite öffnen", "Open usage page")

    val settingsTitle get() = t("Einstellungen", "Settings")
    val settingsLanguage get() = t("Sprache", "Language")
    val settingsTheme get() = t("Design", "Theme")
    val followSystem get() = t("Wie das System", "System default")
    val languageGerman get() = "Deutsch"
    val languageEnglish get() = "English"
    val themeSystem get() = "System"
    val themeLight get() = t("Hell", "Light")
    val themeDark get() = t("Dunkel", "Dark")
    val settingsDisplay get() = t("Anzeige", "Display")
    val accessibilityModeTitle get() = t("Barrierefreiheitsmodus", "Accessibility mode")
    val accessibilityModeHint get() = t("Kontrastreiche Graustufen", "High-contrast greyscale")
    val showPaceMarkers get() = t("Pace-Markierungen anzeigen", "Show pace markers")
    val paceMarkerHint get() = t("Gleichmäßiges Tempo auf den Balken", "Even pace on the bars")
    val settingsUsageUpdates get() = t("Abruf der Nutzung", "Usage updates")
    val pollInterval get() = t("Bei geöffneter App", "While the app is open")
    val backgroundUpdates get() = t("Im Hintergrund", "In the background")
    val backgroundOff get() = t("Aus", "Off")

    /** The note below the update intervals; [interval]: the background updates', null when off. */
    fun backgroundNote(interval: Duration?): String {
        val delay = t(
            "Android kann Hintergrund-Aktualisierungen verzögern, um Akku zu sparen.",
            "Android may delay background updates to save battery.",
        )
        val longest = BurnRateForecaster.MAX_SESSION_INTERVAL
        if (interval == null || interval <= longest) return delay
        return delay + " " + t(
            "Bei Intervallen über ${longest.toMinutes()} Minuten gibt es bei geschlossener App keine Sitzungsprognose.",
            "At intervals over ${longest.toMinutes()} minutes there's no session forecast while the app is closed.",
        )
    }

    val settingsNotifications get() = t("Benachrichtigungen", "Notifications")
    val notificationsEnabled get() = t("Bei 90%, kurz vor dem Sitzungslimit und bei Limit-Resets", "At 90%, shortly before the session limit, and for limit resets")
    val notificationsBlocked get() = t(
        "Benachrichtigungen sind für AI Quota in den Systemeinstellungen ausgeschaltet.",
        "Notifications are turned off for AI Quota in the system settings.",
    )
    val notificationChannels get() = t("Arten von Benachrichtigungen…", "Notification types…")
    fun versionLabel(version: String) = t("AI Quota Version $version", "AI Quota version $version")

    // App updates (#24)

    val appUpdates get() = t("App-Updates", "App updates")
    val checkForUpdates get() = t("Nach Updates suchen", "Check for updates")
    val dailyUpdateCheck get() = t("Einmal täglich nach Updates suchen", "Check for updates once a day")
    val dailyUpdateCheckNote get() = t(
        "Fragt GitHub auch bei geschlossener App nach einer neueren Version und benachrichtigt dich.",
        "Asks GitHub for a newer version, also while the app is closed, and notifies you.",
    )
    val checkingForUpdates get() = t("Suche nach Updates…", "Checking for updates…")
    val upToDate get() = t("Du hast die neueste Version.", "You have the newest version.")
    fun updateCheckFailed(error: FetchError): String = when (error) {
        FetchError.Http(403), FetchError.Http(429) -> t(
            "GitHub lehnt Anfragen gerade ab. Versuch es später noch einmal.",
            "GitHub is refusing requests right now. Try again later.",
        )
        else -> t("Suche fehlgeschlagen (${fetchError(error)})", "Check failed (${fetchError(error)})")
    }
    fun updateAvailable(version: AppVersion, bytes: Long) = t(
        "Version $version ist verfügbar (${megabytes(bytes)})",
        "Version $version is available (${megabytes(bytes)})",
    )
    val viewRelease get() = t("Release auf GitHub ansehen", "View release on GitHub")
    val update get() = t("Aktualisieren", "Update")
    val notNow get() = t("Nicht jetzt", "Not now")
    val install get() = t("Installieren", "Install")
    fun downloading(done: Long, total: Long) = t(
        "Wird geladen… ${megabytes(done)} von ${megabytes(total)}",
        "Downloading… ${megabytes(done)} of ${megabytes(total)}",
    )
    fun updateReady(version: AppVersion) = t(
        "Version $version ist geladen und geprüft.",
        "Version $version is downloaded and verified.",
    )
    fun updateFailed(reason: UpdateFailure): String = when (reason) {
        is UpdateFailure.Network -> t("Download fehlgeschlagen (${fetchError(reason.error)})", "Download failed (${fetchError(reason.error)})")
        UpdateFailure.InvalidRedirect -> t("Download fehlgeschlagen (ungültige Weiterleitung)", "Download failed (invalid redirect)")
        UpdateFailure.TooManyRedirects -> t("Download fehlgeschlagen (zu viele Weiterleitungen)", "Download failed (too many redirects)")
        UpdateFailure.NotSaved -> t(
            "Der Download konnte nicht gespeichert werden. Ist noch genug Speicherplatz frei?",
            "The download couldn't be saved. Is there enough free storage?",
        )
        UpdateFailure.ChecksumUnreadable -> t(
            "Die Prüfsummen-Datei des Release ist nicht lesbar. Das Update wurde verworfen.",
            "The release's checksum file can't be read. The update was discarded.",
        )
        UpdateFailure.ChecksumMismatch -> t(
            "Der Download passt nicht zu seiner Prüfsumme und wurde gelöscht.",
            "The download doesn't match its checksum and was deleted.",
        )
        UpdateFailure.UnreadableApk -> t(
            "Der Download ist keine lesbare App und wurde gelöscht.",
            "The download isn't a readable app and was deleted.",
        )
        UpdateFailure.OtherApp -> t(
            "Der Download ist nicht AI Quota und wurde gelöscht.",
            "The download isn't AI Quota and was deleted.",
        )
        UpdateFailure.OtherCertificate -> t(
            "Der Download ist nicht mit dem Zertifikat von AI Quota signiert und wurde gelöscht.",
            "The download isn't signed with AI Quota's certificate and was deleted.",
        )
        UpdateFailure.NotNewer -> t(
            "Der Download ist nicht neuer als die installierte Version und wurde gelöscht.",
            "The download isn't newer than the installed version and was deleted.",
        )
    }
    val updateDownloadGone get() = t(
        "Das geladene Update ist nicht mehr da. Tippe auf „Aktualisieren“, um es erneut zu laden.",
        "The downloaded update is gone. Tap \"Update\" to download it again.",
    )
    val installerUnavailable get() = t(
        "Das Installationsprogramm von Android ließ sich nicht öffnen.",
        "Android's package installer couldn't be opened.",
    )
    val updateChannelName get() = t("App-Updates", "App updates")
    fun updateNotificationTitle(version: AppVersion) = t("AI Quota $version ist verfügbar", "AI Quota $version is available")
    val updateNotificationText get() = t("Tippe, um es in den Einstellungen zu installieren.", "Tap to install it from Settings.")
    fun updateReadyTitle(version: AppVersion) = t("AI Quota $version ist bereit", "AI Quota $version is ready")
    val updateReadyText get() = t("Tippe, um es zu installieren.", "Tap to install it.")

    /** "9.2 MB", "9,2 MB". */
    fun megabytes(bytes: Long): String {
        val symbols = DecimalFormatSymbols(Locale.ROOT).apply { decimalSeparator = if (language == AppLanguage.German) ',' else '.' }
        return DecimalFormat("0.0", symbols).apply { roundingMode = RoundingMode.HALF_UP }.format(bytes / 1_000_000.0) + " MB"
    }

    /** "Every 5 min", "Every 1 h". */
    fun everyInterval(interval: Duration): String {
        val minutes = interval.toMinutes()
        val amount = if (minutes % 60 == 0L) "${minutes / 60} h" else "$minutes min"
        return t("Alle $amount", "Every $amount")
    }

    // ------------------------------------------------------------------ 7-day chart

    val historyTitle get() = t("Letzte 7 Tage", "Last 7 days")
    val legendUsage get() = t("Nutzung", "Usage")
    val legendPace get() = t("Gleichmäßiges Tempo", "Even pace")

    /** Shown instead of the chart until there's enough history - with an estimate of how long
     * that takes while the app keeps fetching ([remaining] zero or less: the next fetch does). */
    fun collectingData(minPoints: Int, minSpan: Duration, remaining: Duration): String =
        "$collectingTitle ${collectingDataHint(minPoints, minSpan, remaining)}"

    val collectingTitle get() = t("Sammle Daten…", "Collecting data…")

    /** [collectingData] without its title - below the progress bar of the empty chart. */
    fun collectingDataHint(minPoints: Int, minSpan: Duration, remaining: Duration): String {
        val eta = if (remaining > Duration.ZERO) {
            t("Noch ca. ${formatDuration(remaining)}.", "About ${formatDuration(remaining)} to go.")
        } else {
            t("Mit dem nächsten Update.", "With the next refresh.")
        }
        return t(
            "Das Diagramm erscheint ab $minPoints Datenpunkten mit insgesamt mindestens ${formatDuration(minSpan)} Abstand. $eta",
            "The chart appears once there are at least $minPoints data points spanning at least ${formatDuration(minSpan)} in total. $eta",
        )
    }

    /** "2 von 3" - data points collected of those needed. */
    fun collectingProgress(points: Int, needed: Int) = t("$points von $needed", "$points of $needed")
    /** "40 Min. von 1 h" - once there are enough points, the time they span of that needed. */
    fun collectingSpan(span: Duration, needed: Duration) =
        t("${formatDuration(span)} von ${formatDuration(needed)}", "${formatDuration(span)} of ${formatDuration(needed)}")
    val forecastPending get() = t("Prognose folgt, sobald genug Daten da sind", "Forecast follows once there's enough data")

    /** "Mon 14:30 · 62%". */
    fun chartPoint(time: Instant, percent: Double): String {
        val local = time.local()
        return "${weekdayShort(local)} ${local.format(HM)} · ${percent.roundHalfEven()}%"
    }

    // ------------------------------------------------------------------ yearly heatmap

    val heatmapTitle get() = t("Jahresübersicht", "Yearly heatmap")
    val heatmapExplanation get() = t(
        "Jedes Feld: Anteil des Wochenkontingents, der an diesem Tag verbraucht wurde",
        "Each square: share of the weekly quota used that day",
    )
    val heatmapLess get() = t("Weniger", "Less")
    val heatmapMore get() = t("Mehr", "More")
    val heatmapNoData get() = t("Keine Daten", "No data")
    val heatmapNoUsageYet get() = t("Im letzten Jahr wurde noch keine Nutzung aufgezeichnet", "No usage recorded in the last year yet")
    val heatmapStartsToday get() = t("Ab heute füllt sich die Übersicht mit jedem Abruf.", "From today on, every fetch fills it in.")
    /** The empty heatmap's text: nothing yet, and that it fills from today. */
    val heatmapNoUsageYetText get() = "$heatmapNoUsageYet. $heatmapStartsToday"
    val heatmapTapHint get() = t("Tippe auf einen Tag, um seine Werte zu sehen.", "Tap a day to see its values.")

    /** Short month name, 1 = January. */
    fun monthShort(month: Int): String = (if (language == AppLanguage.German) MONTHS_SHORT_DE else MONTHS_SHORT_EN)[month - 1]

    fun weekdayShort(day: DayOfWeek): String =
        (if (language == AppLanguage.German) WEEKDAYS_SHORT_DE else WEEKDAYS_SHORT_EN)[day.value % 7]

    /** "Tue, 4 Nov 2026" / "Di, 4. Nov 2026". */
    fun heatmapDate(date: LocalDate): String = t(
        "${weekdayShort(date.dayOfWeek)}, ${date.dayOfMonth}. ${monthShort(date.monthValue)} ${date.year}",
        "${weekdayShort(date.dayOfWeek)}, ${date.dayOfMonth} ${monthShort(date.monthValue)} ${date.year}",
    )

    /** One day's values; [weekPoints] null means there were no samples that day. */
    fun heatmapDayText(date: LocalDate, weekPoints: Double?, sessionPeak: Double, activeHours: Int): String {
        if (weekPoints == null) return "${heatmapDate(date)} · " + t("keine Daten (App lief nicht)", "no data (app not running)")
        val percent = weekPoints.roundHalfEven()
        val peak = sessionPeak.roundHalfEven()
        return t(
            "${heatmapDate(date)} · $percent% des Wochenkontingents · Sitzungsspitze $peak% · $activeHours h aktiv",
            "${heatmapDate(date)} · $percent% of the weekly quota · session peak $peak% · $activeHours h active",
        )
    }

    /** "3–9 Mar" / "28 Apr – 4 May" (German: "3.–9. Mär", "28. Apr – 4. Mai"). */
    fun heatmapWeekRange(monday: LocalDate): String {
        val sunday = monday.plusDays(6)
        if (monday.month == sunday.month) {
            return t("${monday.dayOfMonth}.–${sunday.dayOfMonth}. ${monthShort(sunday.monthValue)}", "${monday.dayOfMonth}–${sunday.dayOfMonth} ${monthShort(sunday.monthValue)}")
        }
        return t(
            "${monday.dayOfMonth}. ${monthShort(monday.monthValue)} – ${sunday.dayOfMonth}. ${monthShort(sunday.monthValue)}",
            "${monday.dayOfMonth} ${monthShort(monday.monthValue)} – ${sunday.dayOfMonth} ${monthShort(sunday.monthValue)}",
        )
    }

    // Month grid (redesign)

    /** "Work · last 12 months". */
    fun heatmapSubtitle(accountName: String) = t("$accountName · letzte 12 Monate", "$accountName · last 12 months")
    val heatmapActiveDays get() = t("Aktive Tage", "Active days")
    fun heatmapOfDays(total: Int) = t("von $total", "of $total")
    val heatmapBusiestWeek get() = t("Stärkste Woche", "Busiest week")
    val heatmapAvgDay get() = t("Ø aktiver Tag", "Avg. active day")
    val heatmapOfWeek get() = t("der Woche", "of the week")
    val heatmapSessionPeak get() = t("Sitzungsspitze", "Session peak")
    val heatmapActiveHours get() = t("aktiv", "active")
    val heatmapWeeksStartMonday get() = t("Wochen beginnen montags", "Weeks start on Monday")
    val heatmapNoDataDay get() = t("Keine Daten – die App lief an diesem Tag nicht.", "No data – the app wasn't running that day.")

    /** The selected day's heading, with " · today" for today. */
    fun heatmapSelectedDate(date: LocalDate, isToday: Boolean) = heatmapDate(date) + if (isToday) t(" · heute", " · today") else ""

    /** The selected day's active hours: "3 h" (below them: [heatmapActiveHours]). */
    fun heatmapHours(hours: Int) = "$hours h"

    /** "2026", or "2025 – 2026" when the months span two years. */
    fun heatmapYears(from: Int, to: Int) = if (from == to) "$to" else "$from – $to"

    fun monthName(month: Int): String = (if (language == AppLanguage.German) MONTHS_DE else MONTHS_EN)[month - 1]

    /** "128 active days in the last year · busiest week: 98% (3–9 Mar)". */
    fun heatmapSummary(activeDays: Int, busiestWeekPoints: Double, busiestWeekStart: LocalDate): String {
        val days = t(
            if (activeDays == 1) "1 aktiver Tag im letzten Jahr" else "$activeDays aktive Tage im letzten Jahr",
            if (activeDays == 1) "1 active day in the last year" else "$activeDays active days in the last year",
        )
        val percent = busiestWeekPoints.roundHalfEven()
        val range = heatmapWeekRange(busiestWeekStart)
        return t("$days · stärkste Woche: $percent% ($range)", "$days · busiest week: $percent% ($range)")
    }

    // ------------------------------------------------------------------ notifications

    /** "Session usage (5h) at 92% · resets 14:30". */
    fun notificationSessionWarning(percent: Int, resetsAt: Instant?, now: Instant) =
        t("Sitzungsnutzung (5h) bei $percent%", "Session usage (5h) at $percent%") + notificationResetSuffix(resetsAt, now)

    /** "Weekly usage at 90% · resets Mon 09:00". */
    fun notificationWeeklyWarning(percent: Int, resetsAt: Instant?, now: Instant) =
        t("Wochennutzung bei $percent%", "Weekly usage at $percent%") + notificationResetSuffix(resetsAt, now)

    /** "Week · Opus at 91% · resets Mon 09:00". */
    fun notificationLimitWarning(limit: UsageLimitInfo, now: Instant) =
        t("${limitLabel(limit)} bei ${limit.roundedPercent}%", "${limitLabel(limit)} at ${limit.roundedPercent}%") +
            notificationResetSuffix(limit.resetsAt, now)

    fun notificationSessionForecast(timeToLimit: Duration) = t(
        "Sitzungslimit (5h) in ~${formatDuration(timeToLimit)} beim aktuellen Verbrauch",
        "Session limit (5h) in ~${formatDuration(timeToLimit)} at current rate",
    )

    /** "Limit reset available: 1 weekly reset · use by Sun 23:59. Use it in Claude Code with /limit-reset." */
    fun notificationLimitResetAvailable(offers: List<LimitResetOffer>, now: Instant): String {
        val parts = offers.joinToString(", ") { "${it.count} ${limitResetName(it.kind, it.count)}" }
        val end = offers.mapNotNull { it.firstEndsAt }.minOrNull()
        val deadline = end?.let { t(" · einlösbar bis ${shortDayTime(it, now)}", " · use by ${shortDayTime(it, now)}") } ?: ""
        return t(
            "Limit-Reset verfügbar: $parts$deadline. Einlösen in Claude Code mit /limit-reset.",
            "Limit reset available: $parts$deadline. Use it in Claude Code with /limit-reset.",
        )
    }

    /** "Unused weekly reset ends Sun 23:59 (1 left). Use it in Claude Code with /limit-reset." */
    fun notificationLimitResetExpiring(grant: LimitResetGrant, now: Instant): String {
        val name = limitResetName(grant.kind, 1)
        val time = grant.endsAt?.let { shortDayTime(it, now) } ?: ""
        return t(
            "Ungenutzter $name verfällt $time (noch ${grant.resetsLeft}). Einlösen in Claude Code mit /limit-reset.",
            "Unused $name ends $time (${grant.resetsLeft} left). Use it in Claude Code with /limit-reset.",
        )
    }

    /** " · resets 14:30" for today, " · resets Mon 09:00" otherwise. */
    private fun notificationResetSuffix(resetsAt: Instant?, now: Instant): String {
        val reset = resetsAt ?: return ""
        val time = shortDayTime(reset, now)
        return t(" · Reset $time", " · resets $time")
    }

    /** The notification channels, one per [UsageAlertKind]. */
    fun alertChannelName(kind: UsageAlertKind): String = when (kind) {
        UsageAlertKind.Session -> t("Sitzung (5h) bei 90%", "Session (5h) at 90%")
        UsageAlertKind.Weekly -> t("Woche bei 90%", "Week at 90%")
        UsageAlertKind.SessionForecast -> t("Sitzungslimit bald erreicht", "Session limit soon")
        UsageAlertKind.AdditionalLimit -> t("Weitere Limits bei 90%", "Additional limits at 90%")
        UsageAlertKind.LimitResetAvailable -> t("Limit-Reset verfügbar", "Limit reset available")
        UsageAlertKind.LimitResetExpiring -> t("Limit-Reset verfällt bald", "Limit reset ends soon")
    }

    // ------------------------------------------------------------------ widgets (#20)

    val widgetAccountRemoved get() = t("Konto entfernt", "Account removed")
    val widgetChooseAccount get() = t("Tippen, um ein Konto zu wählen", "Tap to choose an account")
    val widgetOffline get() = t("Offline", "Offline")
    val widgetNoData get() = t("Noch keine Werte", "No values yet")
    val widgetNoAccounts get() = t("Noch kein Konto – in der App hinzufügen", "No account yet – add one in the app")

    /** "Updated 14:05", with the weekday when it isn't today ("Updated Mon 14:05"). */
    fun widgetUpdated(time: Instant, now: Instant) = t("Stand ${shortDayTime(time, now)}", "Updated ${shortDayTime(time, now)}")

    /** The All accounts widget's footnote for a greyed-out row: "Team: Werte von Mo 18:02 ·
     * Anmeldung nötig". */
    fun widgetStaleNote(name: String, time: Instant, now: Instant, loginRequired: Boolean): String {
        val values = t("$name: Werte von ${shortDayTime(time, now)}", "$name: values from ${shortDayTime(time, now)}")
        return if (loginRequired) values + t(" · Anmeldung nötig", " · login required") else values
    }

    /** The Icon widget's session countdown while more than an hour is left: "4h" (whole hours;
     * the last hour ticks as "18:05"). */
    fun widgetHoursLeft(hours: Long) = "${hours}h"

    /** [resetLine] with the countdown as an Android Chronometer format: "Resets 14:30 · in %s". */
    fun resetLineCountdown(resetsAt: Instant, now: Instant): String {
        val local = resetsAt.local()
        val time = local.format(HM)
        val day = if (local.toLocalDate() == now.local().toLocalDate()) time else "${weekdayName(local)} $time"
        return t("Reset $day · in %s", "Resets $day · in %s")
    }

    fun widgetName(kind: WidgetKind): String = when (kind) {
        WidgetKind.Icon -> t("Symbol", "Icon")
        WidgetKind.Bars -> t("Balken", "Bars")
        WidgetKind.Details -> t("Details", "Details")
        WidgetKind.AllAccounts -> t("Alle Konten", "All accounts")
    }

    fun widgetSetupTitle(kind: WidgetKind) = t("Widget „${widgetName(kind)}“ einrichten", "Set up the “${widgetName(kind)}” widget")
    val widgetSetupAccount get() = t("Konto", "Account")
    val widgetSetupBars get() = t("Anzeigen", "Show")
    val widgetSetupAllBars get() = t("Alle gemeldeten Balken", "All reported bars")
    val widgetSetupIconNote get() = t(
        "Das Symbol zeigt Sitzung (außen) und Woche (innen) als Ringe, mit dem Countdown der Sitzung in der Mitte.",
        "The icon shows session (outer) and week (inner) as rings, with the session's countdown in the centre.",
    )
    val widgetSetupDone get() = t("Fertig", "Done")
    val widgetOpenApp get() = t("App öffnen", "Open app")

    // ------------------------------------------------------------------ formatting

    private fun Instant.local(): ZonedDateTime = atZone(zone)

    /** "in 1.5h", or "shortly" once the time has come. */
    private fun countdown(at: Instant, now: Instant): String {
        val remaining = Duration.between(now, at)
        return if (remaining.isNegative || remaining.isZero) t("in Kürze", "shortly") else "in ${formatDuration(remaining)}"
    }

    /** "Sun 23:59" for another day, "23:59" for today. */
    private fun shortDayTime(at: Instant, now: Instant): String {
        val local = at.local()
        return if (local.toLocalDate() == now.local().toLocalDate()) local.format(HM) else "${weekdayShort(local)} ${local.format(HM)}"
    }

    private fun weekdayName(local: ZonedDateTime): String =
        (if (language == AppLanguage.German) WEEKDAYS_DE else WEEKDAYS_EN)[local.dayOfWeek.value % 7]

    fun weekdayShort(local: ZonedDateTime): String =
        (if (language == AppLanguage.German) WEEKDAYS_SHORT_DE else WEEKDAYS_SHORT_EN)[local.dayOfWeek.value % 7]

    /** Comma decimal separator in German, dot in English; two decimals, grouped. Midpoints
     * round away from zero, as .NET's format strings do. */
    private fun formatMoney(amount: BigDecimal): String {
        val symbols = DecimalFormatSymbols(Locale.ROOT).apply {
            decimalSeparator = if (language == AppLanguage.German) ',' else '.'
            groupingSeparator = if (language == AppLanguage.German) '.' else ','
        }
        return DecimalFormat("#,##0.00", symbols).apply { roundingMode = RoundingMode.HALF_UP }.format(amount)
    }

    companion object {
        private val HM = DateTimeFormatter.ofPattern("HH:mm")
        private val HMS = DateTimeFormatter.ofPattern("HH:mm:ss")

        // Sunday first, indexed by DayOfWeek.value % 7.
        private val WEEKDAYS_DE = listOf("Sonntag", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag")
        private val WEEKDAYS_EN = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        private val WEEKDAYS_SHORT_DE = listOf("So", "Mo", "Di", "Mi", "Do", "Fr", "Sa")
        private val WEEKDAYS_SHORT_EN = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        private val MONTHS_DE = listOf(
            "Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember",
        )
        private val MONTHS_EN = listOf(
            "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
        )
        private val MONTHS_SHORT_DE = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")
        private val MONTHS_SHORT_EN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

        /** A countdown: "4:18:29" below a day, "1d 23h" from a day on. */
        fun formatClock(remaining: Duration): String {
            val seconds = maxOf(remaining.seconds, 0)
            val days = seconds / 86_400
            if (days >= 1) return "${days}d ${(seconds % 86_400) / 3600}h"
            return "%d:%02d:%02d".format(Locale.ROOT, seconds / 3600, (seconds % 3600) / 60, seconds % 60)
        }

        /** Shortest-possible duration, e.g. "1.5h", "45min" or "4d15h" - as on Windows. */
        fun formatDuration(remaining: Duration): String {
            val totalMinutes = remaining.toMillis() / 60_000.0
            if (remaining.toDays() >= 1) {
                val days = remaining.toDays()
                // Not toHoursPart()/toMinutesPart(): Android has them only from API 31.
                val hours = remaining.toHours() % 24
                return if (hours > 0) "${days}d${hours}h" else "${days}d"
            }
            if (totalMinutes >= 60) {
                val hours = DecimalFormat("0.#", DecimalFormatSymbols(Locale.ROOT)).apply { roundingMode = RoundingMode.HALF_UP }
                return "${hours.format(totalMinutes / 60)}h"
            }
            return "${maxOf(remaining.toMinutes() % 60, 1)}min"
        }
    }
}
