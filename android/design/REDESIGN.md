# Android redesign – implementation handoff

This folder hands a visual redesign of the Android app (`android/`) over for implementation.
It was designed on a Claude design canvas; [`artboards/`](artboards/) holds the source of
every screen as reference (see [Artboards](#artboards)). **This document is the spec**: where
an artboard and this text disagree, this text wins.

Scope: look and layout only. Data, fetching, notifications, widgets' update logic and the
Windows app stay as they are. All UI copy is German in the artboards; most of it already exists
in `core/.../Strings.kt` (DE + EN) – new strings are listed in [New strings](#7-new-strings).

---

## 1. What changes, in short

| Area | Today | Redesign |
|---|---|---|
| Theme | Windows flyout greys (`#F3F3F3` / `#202020`), cards 8dp radius, 1dp border | Tonal Material 3 look: deep ink background, raised surfaces, 24dp cards, tiles inside cards |
| Overview card | Name + status, then one bar per section with detail lines | Avatar + name + status, then **two metric tiles** (Session, Week) side by side with big percentage, segmented bar, countdown; chips for pace / limit resets; forecast warning row |
| Details | Card with all bars, 7-day chart card, "open heatmap" button | **Two rings** (Session, Week) as hero, forecast chip, "further limits" card, limit-reset banner, 7-day chart **with a forecast bar**, heatmap preview card |
| Heatmap | 53 week columns, scrolls horizontally | **12 small month calendars** (3 columns), stat tiles on top, selected-day card below; no horizontal scroll |
| Settings | Material list (incl. app updates, #24) | Same content; grouped cards with section labels, segmented button for theme, M3 switches, app-update status as a tile |
| Bars | Painter as today | Same painter, changed projection (see 4.2) |
| Forecast | Hatched projection from 0 to the projected level, in the projected level's colour | Hatched segment **from the current value to the projected value, in the projected value's colour** – on bars **and rings** |
| Segments | Bars have `sections` ticks (session 5, week 7) | Same rule, now also on **rings** (5 / 7 arc segments) |
| Icon widget | Tray icon enlarged (bars + countdown ring) | Two concentric segmented rings (outer session, inner week) with the session countdown in the middle |
| States | Login banner, "Refreshing…", empty text + button | Designed empty, login, loading, first-fetch, error, collecting-data and empty-heatmap states, for app and widgets |

---

## 2. Design tokens

### 2.1 Colours

Dark is the primary theme; light follows the system as today (`AiQuotaTheme(dark, greyscale)`).

| Token | Dark | Light | Use |
|---|---|---|---|
| `background` | `#0E1014` | `#F4F5F8` | Screen background |
| `surface` | `#171A20` | `#FFFFFF` | Cards |
| `surfaceBorder` | `#232833` | `#E3E6EC` | 1dp card border |
| `surfaceTile` | `#1F232B` | `#EEF0F4` | Tiles/chips inside cards, icon-button background |
| `skeleton` | `#262A31` | `#E6E9EE` | Loading placeholders |
| `text` | `#F2F3F5` | `#15181D` | Primary text, pace marker |
| `textSecondary` | `#A3A9B5` | `#5A616E` | Labels, status lines |
| `textTertiary` | `#C9CED8` | `#3B414C` | Captions under values (countdown · reset) |
| `textMuted` | `#8A909C` | `#6B717D` | Hints, footers, "even pace" line |
| `track` | `#2E3440` | `#DDE1E8` | Empty part of a bar |
| `ringTrack` | `#2A2F39` | `#E3E6EC` | Empty part of a ring |
| `outline` | `#3A404C` | `#C5CAD3` | Dashed borders, switch off-track, no-data squares |
| `accent` | `#A9BCFF` | `#3050C8` | Links, primary buttons, section labels, switches on |
| `onAccent` | `#10151F` | `#FFFFFF` | Text/icons on `accent` |

Tinted containers (background / text):

| Use | Dark | Light |
|---|---|---|
| Info / login banner, limit-reset banner | `#1C2236` / `#DCE3FF`, secondary `#AEB9DA` | `#E8EDFF` / `#1B2A66`, secondary `#46557F` |
| Limit-reset chip | `#232B44` / `accent` | `#E3E9FF` / `accent` |
| Warning (forecast hits limit, fetch error) | `#2B2418` / `#F6DDB0`, icon `#F5B544` | `#FDF1DC` / `#6B4300`, icon `#B86E00`, action `#8A5200` |
| Positive forecast chip | `#1B2E24` / `#BDEFD0` | `#DDF3E6` / `#0F5A2E` |
| Account avatars (per account, cycling) | `#26304D`/`#A9BCFF`, `#3D2F1A`/`#F5B544`, `#262A31`/`#A3A9B5` | `#DDE4FF`/`#3050C8`, `#FCEBCF`/`#B86E00`, `#E6E9EE`/`#5A616E` |

**Usage levels.** Keep the three levels and thresholds of `UsagePalette` (≤ 50 % low,
≤ 80 % medium, above high). The artboards only show low and medium; use these values:

| Level | Dark | Light |
|---|---|---|
| low | `#5BD08A` | `#1E9B53` |
| medium | `#F5B544` | `#B86E00` |
| high | `#FF7A6B` *(not in the artboards – pick to match)* | `#D23F3F` *(same)* |

> The "Privat" sample on the artboards shows 86 % in amber. With the app's thresholds that is
> **high** (red). Follow the thresholds, not the sample.

Android has its own colours: the tokens in `ui/Theme.kt`. `core`'s `UsagePalette`/`CardPalette`
keep the Windows app's; the app uses their greyscale palettes, the widgets also the card colours.

**Accessibility mode** (greyscale): bars, rings and heatmap use `core`'s greyscale palettes with
the high-level notch. Everything else that is tinted becomes neutral, as in the Windows app's
full-screen overview:

| Token | In accessibility mode |
|---|---|
| Info, limit-reset, warning and positive containers | `surfaceTile` / `text`, secondary `textSecondary`; icons and actions `text` |
| Account avatars | `skeleton` / `textSecondary`, for every account |
| `accent` / `onAccent` | `text` / `background` |
| Error text | the greyscale palette's high level |

The widgets' limit-reset chip, icons and "Open app" button take `widget_text` instead of
`widget_accent`; only the spinner shown before a widget is first drawn keeps the accent.

Heatmap levels 0–4 (replace the strength-based green in `Heatmap.levelColor` for the
standard palette; greyscale stays):

| Level | Dark | Light |
|---|---|---|
| 0 | `#22262E` | `#E6E9EE` |
| 1 | `#1F4A33` | `#BFE8CF` |
| 2 | `#2E7A50` | `#7FCF9F` |
| 3 | `#45A86F` | `#3FAE6E` |
| 4 | `#7BE0A3` | `#1E7F47` |
| no data | 1dp inset outline `outline` | same |

Widgets keep the system widget colours on Android 12+ as today (`values-v31/widget.xml`). The
artboard values for the widget surface are only for the mockup: light `#F4F5F8`, dark
`#22262E`, chip `#E6E9F0` / `#2D323C`.

### 2.2 Type

- **Numbers** (percentages, countdowns, the app title): *Space Grotesk* 500–700, tabular figures.
- **Text**: *Inter* 400/500/600.
- Both are on Google Fonts (OFL). Use Compose downloadable fonts or bundle them in
  `res/font`. If that's not wanted: system sans for text, and `FontFeatureSettings("tnum")` for numbers.

| Role | Size / weight |
|---|---|
| Overview title "AIQuota" | 30sp, 600, -0.5sp tracking (numbers font) |
| Screen title (top bar) | 20sp, 600 |
| Tile value | 32sp, 600, line height 1; the `%` sign 18sp in `textSecondary` |
| Ring value | 34sp, 600 (`%` 18sp) |
| Figures on the heatmap screen | 24sp, 600 (the year's), 20sp, 600 (the selected day's), numbers font |
| "?" in the empty ring | 40sp, 600, numbers font |
| Title of the empty overview | 24sp, 600 |
| Card title | 16sp, 600 |
| Section heading in a card | 14sp, 600 (login banner 15sp) |
| Avatar letter | 17sp, 600, numbers font |
| Body | 14–15sp |
| Compact body (`bodyCompact`): warnings, further limits, update status, theme buttons, snackbar | 13sp; buttons 600 (`actionCompact` next to a warning) |
| Compact numbers (`numberCompact`): ring countdown, percentages in lists | 13sp, 500, numbers font |
| Overview subtitle (`subtitle`) | 13sp |
| Caption / status | 12sp |
| Fine print (`finePrint`): the heatmap's legend and month names, the chart's weekdays, captions of small tiles | 11sp |
| Settings group label | 12sp, 600, uppercase, 0.6sp tracking, `accent` |

The widgets use the system font in 11–15sp; in the Icon widget's centre it scales with the rings.

Percentages have no space before the sign, in German, too: "62%".

### 2.3 Shape and spacing

- Radii: card 24dp (Details hero 28dp), tile 16dp, chip/banner 10–12dp (the settings' warnings 14dp), icon buttons and pills
  fully rounded, avatar 12dp, widgets 28dp (system radius on Android 12+).
- Screen padding 16dp; gap between cards 12dp; card padding 14–16dp; tile padding 12×14dp.
- Touch targets ≥ 48dp (icon buttons 44dp in the artboards → use 48dp).

---

## 3. Screens

`[S]` = string already in `Strings.kt`, `[N]` = new (see [New strings](#7-new-strings)).

### 3.1 Overview – `ui/OverviewScreen.kt`, `ui/AccountCard.kt`

- **Top area** (not a `TopAppBar` title): `appTitle` "AIQuota" (changed, see 7) big, below it `"{n} Konten · Stand {time}"` [N],
  and a one-line legend: hatched swatch + "Schraffur = Prognose bis Reset" [N]. Right: two 48dp
  round tonal icon buttons, *add account* and *settings*.
- **Account card** (`surface`, border, 24dp):
  - Header row: avatar (first letter of the account name, tinted per account), name (16sp 600),
    status line (`statusText()` [S]), overflow menu (unchanged actions). Tapping the card opens
    Details as today.
  - **Two tiles** in a 2-column grid, Session and Week. Each: label ("Sitzung · 5 h" / "Woche"),
    big percentage in the level colour (medium/high) or `text` (low), the bar (4.1),
    caption `"{countdown} · Reset {time}"` in `textTertiary`.
  - Below: chips – pace (`"Pace Woche 72% · gut im Plan"` [N] wording) and the limit-reset
    offer (tonal accent chip, opens the usage page as today).
  - When the forecast reaches the limit before reset: warning row with a trend-up icon,
    `"Prognose: Sitzungslimit um {time} erreicht"` [N] (derive from the existing forecast;
    `forecastResetFirst` [S] covers the opposite case).
  - Further sections (additional limits, credits) aren't on the overview card any more – they
    live in Details (3.2). *If that's too much of a change, append them as compact one-line bars.*
- **Login required**: compact card with a dashed `outline` border, avatar, name,
  `loginRequired` [S] and a filled "Anmelden" button [S].
- Pull to refresh stays; a footer hint "Zum Aktualisieren ziehen" [N] is optional.

### 3.2 Details – `ui/DetailsScreen.kt`

- Top bar: back, account name, status `"Stand {time} · nächste Abfrage in {n} Min."` [N], refresh
  icon button.
- **Hero card**: two rings (4.3) side by side, 140dp, value + countdown inside, label and
  reset time below. Under them chips: pace session, pace week, and a positive forecast chip
  with the hatch swatch, `"Prognose: Sitzung {p}% · Woche {p}%"` [N].
- **"Weitere Limits"** card [N]: one bar per additional limit and the credits, label + percentage
  above (no detail lines, or one caption line).
- **Limit-reset banner** (info container): icon, `"{n} Komplett-Reset verfügbar"`,
  `"Einlösbar bis {day} {time} · in {d}"`, chevron; opens the usage page.
- **"Letzte 7 Tage"** [S] card: keep `WeekChart`'s data, restyle: rounded bars (8dp top radius),
  past days dimmed (`#3E8F60` dark / `#8FD3AA` light), today in its level's colour, dashed diagonal
  for even pace, **plus one extra bar after today: the week forecast**, hatched above today's
  value up to the projected value. Day labels below ("Heute" for today), legend: Nutzung /
  Prognose / Gleichmäßiges Tempo.
- **Heatmap preview** card: "Jahres-Heatmap" + "Öffnen ›", a mini grid of the last 26 weeks
  (9dp squares, 3dp gap, rows = weekdays), level legend. Tap → Heatmap screen.

### 3.3 Heatmap – `ui/HeatmapScreen.kt` (+ `core/Heatmap.kt`)

- Top bar: back, `heatmapTitle` [S], account name below.
- **Three stat tiles**: "Aktive Tage" {n} "von {m}", "Stärkste Woche" {p}% + range, "Ø aktiver
  Tag" {p}% "der Woche" [N]. Active days and busiest week already exist in
  `Heatmap.summary`; the average is new (mean `weekPoints` of days ≥ level 1).
- **Month grid card**: 12 month blocks in 3 columns; each block = month name + a 7-column grid of
  12dp squares (2dp gap), weeks start on Monday, leading blank cells. Current month's name in
  `text`, others `textSecondary`. Future days: faint 1dp outline (`surfaceBorder`), not tappable.
  `HeatmapModel.cells` already has the dates – group them by month instead of week columns.
- **Selected-day card** (`liveRegion = Polite`): date (`heatmapDate` [S], "· heute" for today) and
  three tiles: "{p}%" der Woche, "{p}%" Sitzungsspitze, "{h} h" aktiv – the values of
  `heatmapDayText` [S], split up. No data → "Keine Daten – die App lief an diesem Tag nicht."
  (`heatmapDayText` wording). Below: `heatmapTapHint` [S].
- Legend (no data · Weniger ■■■■■ Mehr [S]) and `heatmapExplanation` [S].
- Selected square: 2dp ring in `text`. Squares are smaller than 48dp – keep a tap handler on the
  grid (as today) that finds the nearest day, so the hit area isn't limited to the square.

### 3.4 Settings – `ui/SettingsScreen.kt`

Same sections, settings and behaviour as today (incl. the app updates of #24); only the look
changes. Groups with uppercase accent labels (the existing headings), each a `surface` card
(22dp). The screen scrolls; it no longer fits one screen height.

- **Anzeige** (`settingsDisplay` [S]):
  - Design (`settingsTheme` [S]) as a 3-way segmented button System / Hell / Dunkel [S] instead of
    the picker dialog. Language stays a row with its current value (`followSystem` [S]) + chevron
    that opens the picker.
  - Switch `accessibilityMode` [S]: shown as label "Barrierefreiheitsmodus" + hint "Kontrastreiche
    Graustufen" – split the existing string into two [N], or keep it as one label.
  - Switch `showPaceMarkers` [S] "Pace-Markierungen anzeigen", optional hint [N].
- **Abruf der Nutzung** (`settingsUsageUpdates` [S]): rows `pollInterval` [S] and
  `backgroundUpdates` [S] with `everyInterval` [S] ("Alle 5 min") as a tonal pill; they open the
  pickers as today. `backgroundNote` [S] below the card.
- **Benachrichtigungen** (`settingsNotifications` [S]): **one** switch `settingsNotifications`
  with hint `notificationsEnabled` [S] (as today), then the row `notificationChannels` [S]
  ("Arten von Benachrichtigungen…") with an external-link icon, opening the system's channel
  settings. `notificationsBlocked` [S] as today when needed.
- **App-Updates** (`appUpdates` [S]) – only when `viewModel.updatesOffered`, last section, scrolled to
  when opened from an update notification (`focusUpdates`):
  - Switch `dailyUpdateCheck` [S] with hint `dailyUpdateCheckNote` [S]; below it
    `notificationsBlocked` [S] in the error colour if notifications are off.
  - Row "Nach Updates suchen" (`checkForUpdates` [S]) with a refresh icon, disabled while checking
    or downloading.
  - Status, one at a time (artboard `UpdateStates`):
    - *Checking*: `checkingForUpdates` [S] + indeterminate 4dp progress bar in `accent`.
    - *Available*: tile (`surfaceTile`, 16dp) with a download icon in a tinted 40dp square,
      `updateAvailable` [S] (14sp 600), link `viewRelease` [S]; buttons `update` [S] (filled) and
      `notNow` [S] (text; hidden once dismissed, as today).
    - *Downloading*: same tile, `downloading` [S] + determinate progress bar + outlined `dialogCancel` [S].
    - *Ready*: same tile, `updateReady` [S] with a check icon, buttons `install` [S] + `notNow` [S].
    - Notes (`UpdateNote`): `upToDate` [S] with a check icon in `textTertiary`; all failures
      (`updateCheckFailed`, `updateFailed`, `installerUnavailable`, `updateDownloadGone` [S]) in a
      warning container (2.1) with a warning icon.
- Footer: `versionLabel` [S].

Update notifications (channel `updateChannelName` [S]) use the system style; only the small icon
and accent colour follow the app. Titles/texts as today (`updateNotificationTitle`/`Text`,
`updateReadyTitle`/`Text` [S]).

---

## 4. Components

### 4.1 Segmented usage bar – `render/UsageBarPainter.kt`

Keep the painter; it is shared by app and widgets. Changes:
- Height: 6dp in overview tiles and compact widgets, 8dp in the Details widget. (Today 8dp
  everywhere – add a height parameter or a second constant.)
- **Segments**: as today, `section.sections` gaps in the background colour – session 5, week 7.
  Gap width **2dp** (today 1dp), full opacity of the background (today alpha 190).
- **Pace marker**: unchanged (2dp, sticks out 3–4dp, in `text`).

### 4.2 Forecast projection (bars)

Replace the current projection (0 → projected, colour of the projected level, 70 alpha fill):
- Drawn **from the current value to the projected value** only (not under the fill).
- **Colour of the projected value's level**, not of the current one: at 20% with a forecast of 85%,
  the fill is green and the stripes are red.
- Pattern: diagonal stripes at -45°, 2dp stripe / 3dp gap, no fill between stripes (the track
  shows through). Right end rounded like the track.
- Draw order: track → projection → fill → segment gaps → pace marker.
- Greyscale mode: the same stripes in the projected value's greyscale level colour.

### 4.3 Usage ring – new, `ui/UsageRing.kt` (Compose `Canvas`)

Used for the Details hero (140dp, stroke 12dp) and, via a bitmap painter, for the Icon widget.
- Starts at 12 o'clock, clockwise; track `ringTrack`; value arc with round caps in the level colour.
- **Projection arc** from value to projected value, butt caps, in the projected value's colour
  (4.2). The stripes **radiate from the centre**: 2dp stripe / 3dp gap, measured along the ring's
  centre line and starting at 12 o'clock, so they don't shift as the value changes.
- **Segments**: `sections` gaps of 2.5dp arc length (5 for session, 7 for week) in the card
  background, drawn over value and projection.
- **Pace tick** (week, and session when shown): a 2.5dp radial tick across the ring in `text`.
- Centre: value (34sp) with small `%`, countdown (13sp `textTertiary`) below.
- Content description: "Sitzung 30 Prozent, Prognose 52 Prozent, Pace 14 Prozent".

### 4.4 Smaller pieces

- **Metric tile** (overview): `surfaceTile`, 16dp, label / value / bar / caption, 8dp gaps.
- **Chip**: `surfaceTile` or a tinted container, 10dp radius, 12sp, 7×10dp padding, optional
  leading 14dp icon or hatch swatch (16×8dp).
- **Banner**: tinted container, 20dp, leading 22dp icon, title 14sp 600 + caption 12sp, trailing chevron.
- **Skeleton**: `skeleton`/`track` blocks with the shapes of the content, pulsing opacity 1 → 0.45 → 1 over 1.6s.
- **Spinner**: M3 `CircularProgressIndicator`, `accent`, 3dp stroke.

---

## 5. States

| State | Where | Design |
|---|---|---|
| No account | Overview | No list. Centred: empty segmented double ring (5/7) with a grey "?" (like the tray icon's), "Noch kein Konto" [N], `noAccounts` [S], three feature rows (icon + text) [N], full-width 52dp button "Mit Claude anmelden" [N], hint "Die Anmeldung öffnet deinen Browser." [N] |
| Login in progress | Overview | Info banner: spinner, `loginInProgress` [S], hint "Kein Browser geöffnet? Kopiere den Link und öffne ihn selbst." [N], buttons "Abbrechen" (text) and "Link kopieren" (filled, copy icon). Below a pulsing skeleton card for the new account. Add button disabled. After copying: snackbar with check icon and `loginLinkCopied` [S] (inverse colours). |
| Refreshing with values | Overview card | Status `"Wird aktualisiert… · zuletzt {time}"`, small spinner instead of the overflow button, tiles at 60 % opacity. Pull-to-refresh indicator at the top: round `surfaceTile` 40dp with spinner. |
| First fetch, no values | Overview card | Status "Erster Abruf…" [N]; tiles replaced by skeleton tiles. |
| Fetch failed | Overview card | Status shows the old values' time and values; warning row with `fetchFailed` [S] and an "Erneut" text button. |
| Collecting data | Details | Rings show the first values; forecast chip "Prognose folgt, sobald genug Daten da sind" [N]. Chart card: 7 dashed outline bars (pulsing), "Sammle Daten…" with "{x} von {n}" and a progress bar in `accent`, then `collectingData` [S] text. |
| No history | Details heatmap preview / Heatmap | Grid of outline squares, today's square filled level 1 with a low-colour outline; `heatmapNoUsageYet` [S] + "Ab heute füllt sich die Übersicht mit jedem Abruf." [N] |

---

## 6. Widgets – `widget/`, `res/layout/widget_*.xml`, `render/UsageRingPainter.kt`

All four keep their size, behaviour and data; restyle:
- **Details 4×2**: name, `widgetUpdated` [S], round refresh button (36dp tonal). Per bar: label +
  percentage, 8dp segmented bar with projection and pace, caption
  `"Reset 13:50 · in 4:18:29 · Pace 14% · Prognose 52%"`. Limit-reset offer as a small accent chip.
- **Icon 1×1**: replaces the enlarged tray icon. Two concentric rings, outer = session (r 28/64,
  stroke 6), inner = week (r 19/64, stroke 5, in a faded shade of its level colour), each segmented
  (5 / 7) and with its projection arc; session countdown in the centre ("4h", in the last hour "MM:SS"); account short name below.
- **Bars 2×1**: name; two rows `[bar] 30% · 4:18:29` / `[bar] 31% · 1d 23h` (6dp bars, segmented,
  projection, pace). Narrow fallback unchanged.
- **All accounts 4×2**: rows of avatar letter, name, session mini bar + %, week mini bar + %
  (segments and projection too). Stale accounts at 50 % opacity plus a footnote
  `"{name}: Werte von {time} · Anmeldung nötig"`.

Widget states:
- **Loading** (`widget_loading.xml`): header with name + "Wird geladen…" + small spinner,
  skeleton rows with segmented empty tracks.
- **No values yet** (Icon): empty segmented rings, grey "?", `widgetNoData` [S].
- **Account removed**: tonal person-remove icon, `widgetAccountRemoved` [S], `widgetChooseAccount` [S].
- **No accounts** (All accounts): two ghost rows (dashed avatar, empty tracks), `widgetNoAccounts` [S],
  pill button `widgetOpenApp` [S].
- **Stale**: as today (`DIMMED_ALPHA`), with the time.

---

## 7. New strings

Add to `Strings.kt` (DE / EN). Wording of the artboards; adjust freely.

| Key (suggestion) | DE | EN |
|---|---|---|
| `overviewSubtitle(n, time)` | {n} Konten · Stand {time} | {n} accounts · updated {time} |
| `forecastLegend` | Schraffur = Prognose bis Reset | Hatched = forecast until reset |
| `paceChip(window, p, onTrack)` | Pace Woche 72% · gut im Plan | Week pace 72% · on track |
| `forecastHitsLimit(time)` | Prognose: Sitzungslimit um {time} erreicht | Forecast: session limit reached at {time} |
| `forecastChip(s, w)` | Prognose: Sitzung {s}% · Woche {w}% | Forecast: session {s}% · week {w}% |
| `forecastPending` | Prognose folgt, sobald genug Daten da sind | Forecast follows once there's enough data |
| `nextFetchIn(min)` | nächste Abfrage in {min} Min. | next fetch in {min} min |
| `furtherLimitsTitle` | Weitere Limits | Further limits |
| `heatmapPreviewTitle` / `open` | Jahres-Heatmap / Öffnen | Yearly heatmap / Open |
| `heatmapActiveDays`, `heatmapBusiestWeek`, `heatmapAvgDay` | Aktive Tage / Stärkste Woche / Ø aktiver Tag | Active days / Busiest week / Avg. active day |
| `heatmapStartsToday` | Ab heute füllt sich die Übersicht mit jedem Abruf. | From today on, every fetch fills it in. |
| `noAccountsTitle` | Noch kein Konto | No account yet |
| `featureCountdown`, `featureNotify`, `featureWidgets` | Sitzung und Woche mit Reset-Countdown / Hinweis bei 90% und vor dem Sitzungslimit / Widgets für den Startbildschirm | Session and week with reset countdown / Alerts at 90% and before the session limit / Home screen widgets |
| `logInWithClaude` | Mit Claude anmelden | Log in with Claude |
| `loginOpensBrowser` | Die Anmeldung öffnet deinen Browser. | Logging in opens your browser. |
| `loginNoBrowserHint` | Kein Browser geöffnet? Kopiere den Link und öffne ihn selbst. | No browser opened? Copy the link and open it yourself. |
| `copyLink` | Link kopieren | Copy link |
| `firstFetch` | Erster Abruf… | First fetch… |
| `retry` | Erneut | Retry |
| `refreshingSince(time)` | Wird aktualisiert… · zuletzt {time} | Refreshing… · last {time} |
| `pullToRefresh` | Zum Aktualisieren ziehen | Pull to refresh |
| `paceMarkerHint` (optional) | Gleichmäßiges Tempo auf den Balken | Even pace on the bars |
| `accessibilityModeTitle`, `accessibilityModeHint` (split of `accessibilityMode`, optional) | Barrierefreiheitsmodus / Kontrastreiche Graustufen | Accessibility mode / High-contrast greyscale |

Changed string: `appTitle` becomes **"AIQuota"** (DE and EN; today "Claude Nutzung" / "Claude
Usage"). The launcher name `app_name` ("AI Quota") and texts that name the app ("AI Quota Version …",
notifications) stay as they are unless decided otherwise.

---

## 8. Suggested order

1. Tokens: Android palettes (+ heatmap levels), typography, shapes in `ui/Theme.kt`.
2. `UsageBarPainter`: projection from value in the projected value's colour, 2dp segment gaps, height parameter.
3. `UsageRing` (Compose) + its bitmap twin for the Icon widget.
4. Overview card (tiles, chips, warning row), login-required card.
5. Details (hero rings, further limits, reset banner, chart with forecast bar, heatmap preview).
6. Heatmap (month grid, stat tiles, selected-day card).
7. Settings.
8. States (empty, login, loading, first fetch, error, collecting data, no history).
9. Widgets and their states; update the `widget_preview_*` layouts and the README screenshots.

## 9. Answered questions

- Android has its own palette (2.1).
- Additional limits and credits are only in Details, not on the overview card.
- Credits keep their 4 segments.
- Fonts: Space Grotesk and Inter as downloadable fonts, with the system sans as a fallback.
- High (red) level: `#FF7A6B` / `#D23F3F`.

---

## Artboards

[`artboards/`](artboards/) contains the canvas source, one file per screen (`*-Light` = light
variant). They are *Design Component* HTML files: they use a canvas runtime (`support.js`, not
included) and **won't render on their own** in a browser – read them as markup for exact
values (colours, sizes, spacing, copy). The sample numbers in them are invented.

| File | Screen |
|---|---|
| `Main`, `Main-Light` | Overview |
| `Details`, `Details-Light` | Account details |
| `Heatmap`, `Heatmap-Light` | Yearly heatmap |
| `Settings`, `Settings-Light` | Settings (interactive: the app-update flow can be clicked through) |
| `UpdateStates`, `UpdateStates-Light` | App updates: every status, failures, blocked notifications, notifications |
| `Widgets` | The four widgets, light and dark |
| `Empty`, `LoginWaiting`, `Loading`, `DetailsEmpty` (+ `-Light`) | States |
| `WidgetStates` | Widget states, light and dark |

Screenshots: export the artboards from the design canvas and put them in `screens/` if wanted.
