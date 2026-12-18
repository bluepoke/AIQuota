# AI Quota

A small Windows system tray app that shows how much of your Claude.ai Pro/Max plan
limits you've used — at a glance, without opening the Claude Desktop app.

![platform](https://img.shields.io/badge/platform-Windows-blue)
![.NET](https://img.shields.io/badge/.NET-9-512BD4)
![license](https://img.shields.io/badge/license-MIT-green)

~~[Get it from the Microsoft Store](https://apps.microsoft.com/detail/9NK00NML9J4F)~~

## What it does

The tray icon shows two or three stacked bars:

- **Top bar** — your current 5-hour session usage
- **Middle bar** — your current 7-day (weekly) usage
- **Bottom bar** — your usage credit balance, shown only when your plan reports one

![Tray icon in five typical states on a dark and a light taskbar, enlarged and at actual size](screenshots/tray_icon_states.png)

The icon also shows the [session countdown ring](#session-countdown-ring) around the bars,
the [weekly pace marker](#weekly-pace-marker) on the week bar, and a yellow dot when a new
version is available.

Each bar is colour-coded (green ≤ 50%, yellow 50–80%, red > 80%) so you can tell your
usage level without reading a number (or, in [accessibility mode](#accessibility), by
brightness and shape instead of colour). Hover over the icon for exact percentages plus
the time remaining until each window resets (e.g. `Session (5h): 37% (1.5h)`,
`Week: 82% (2d3h)`, `Credits: 25%`):

![Tooltip showing session, week, and credits usage](screenshots/claude_usage_tooltip.png)

Right-click for the full menu: signed-in account (with [switching between
accounts](#multiple-accounts)), exact percentages with reset day/time,
a burn-rate forecast, [additional limits](#additional-limits) such as a model's weekly
limit, available [limit resets](#limit-resets), usage credit balance (used/limit, when available), manual refresh, the
[mini dashboard](#mini-dashboard), login, the usage history ([yearly heatmap](#yearly-heatmap), export, clear), run-at-startup toggle, a session countdown ring
toggle, a pace markers toggle, an accessibility mode toggle, a Stream Dock controller toggle, a
check-for-new-version toggle, and a language switch (German/English):

![Right-click menu with account, usage with forecast, credits, and app options](screenshots/context_menu.png)

### Tray flyout

Left-click the icon for a flyout next to the taskbar, like the Windows volume and network
flyouts. It shows:

- your account, when the data was last updated, a button that opens the
  [mini dashboard](#mini-dashboard), and a refresh button. With more than one
  [account](#multiple-accounts), a **▾** next to the account's name switches between them
- at the bottom, the [accounts monitored in the background](#monitoring-accounts-in-the-background)
  with their session and week bars – click one to switch to it
- the session, week and (when your plan has them) credit usage as large bars, and the
  reset time as both clock time and countdown (`Resets 14:30 · in 1.6h`). Scale ticks
  divide the session bar into its 5 hours and the week bar into its 7 days (so 20% and
  about 14% of the quota each), and the credit bar into quarters
- a [pace marker](#weekly-pace-marker) on the week bar, and one on the session bar for an
  even spread over the 5 hours (`Resets 14:30 · in 1.6h · pace 68%`; not shown before a
  session starts)
- the [burn-rate forecast](#usage-history-and-forecast) under the session and week bars,
  and as a dimmed, hatched extension of each bar up to the usage you'd reach by the reset
  at your current rate
- a bar for each [additional limit](#additional-limits) your account has, e.g. a weekly
  limit for one model
- a chart of your weekly usage over the **last 7 days**, with a calendar button next to its
  title that opens the [yearly heatmap](#yearly-heatmap)

<p>
  <img src="screenshots/flyout_dark.png" width="372" alt="Tray flyout, dark theme: session, week and credit bars with reset times and forecast, and a 7-day chart of weekly usage against the even pace">
  <img src="screenshots/flyout_light.png" width="372" alt="The same tray flyout in the light theme">
</p>

In the chart:

- **Usage**: drawn as a line coloured like the bars, with gaps where the app wasn't
  running.
- **Even pace**: the dashed line, from 0% at the start of each weekly window to 100% at
  its reset. The 7 days usually span a weekly reset, which is marked by a dotted line;
  usage and pace both start again from 0 there.
- **Now**: the dot at the right edge is your current usage, the ring is the current pace.
- **Hover**: shows the time and value of the nearest data point.
- **Not enough history yet**: the chart says it's still collecting data.

If it's too tall for the screen (e.g. with many limits or accounts), everything below the
header scrolls with the mouse wheel or the arrow, Page Up/Down, Home and End keys.

Click the icon again, press `Esc`, or click anywhere else to close it. The flyout uses
the data from the last refresh, so it opens instantly; while open, it updates after
every refresh and keeps its countdowns current. It follows the Windows light/dark theme
and your display scaling.

A double-click opens the flyout too (the second click keeps it open). It no longer
refreshes — use the flyout's refresh button or **Refresh now** in the menu.

### Mini dashboard

For keeping an eye on your usage all the time, open the **Mini dashboard** from the
right-click menu or with the button in the flyout's header. It's a small window you can put
anywhere, e.g. next to your editor or on a second monitor, showing the bars you pick:

<p>
  <img src="screenshots/mini_dashboard_dark.png" width="330" alt="Mini dashboard, dark theme: compact layout with session, week and Opus bars, pace markers and projections on top, expanded layout with reset times, pace markers and forecasts below">
  <img src="screenshots/mini_dashboard_light.png" width="330" alt="The same mini dashboard in the light theme">
</p>

- **Compact** layout: one row per bar, with its name, percentage, pace marker and projected
  usage. **Expanded** layout: each bar as in the flyout, with reset time, pace marker,
  projected usage and forecast, under a header with the update time and a refresh button.
- **Closing**: the small **×** in its top-right corner, **Close** in its right-click menu, or
  **Mini dashboard** in the tray icon's menu.
- **Moving**: drag it anywhere. It snaps to the edges of your screens (taskbar excluded);
  hold **Shift** while dragging to place it freely.
- **Size**: drag its left or right edge to make it wider or narrower. The height follows the
  number of bars and the layout.
- Its **right-click menu** (also with Shift+F10 or the context-menu key) has:
  - **Bars**: which ones to show – session, week, credits and every
    [additional limit](#additional-limits). At least one stays selected.
  - **Layout**: compact or expanded.
  - **Always on top** (on by default), **Opacity** (100% down to 30%) and **Lock
    position**, which stops it from being moved or resized by accident.
  - **Account** (with more than one [account](#multiple-accounts)): switch accounts, and
    **Show**: the **Active account** only, or **All monitored accounts**.
  - **Full-screen overview** (see [below](#full-screen-overview)), **Refresh now**, **Open
    flyout** and **Close**.

It shows the active account; with more than one account, the expanded layout's header names
it, and each account keeps its own bar selection. With **Show → All monitored accounts**, the
active account and every account [monitored in the background](#monitoring-accounts-in-the-background)
each get a group of their own – its name, then its bars – in the order of the account list, so
switching accounts doesn't move them around. In the compact layout with only one bar selected,
each account is a single row labelled with its name.

It doesn't appear in the taskbar or in Alt+Tab, doesn't take the focus when it opens, and
follows the light/dark theme, the [accessibility mode](#accessibility) and the display
scaling of the monitor it's on. Everything – whether it's open, its position, width and
settings – is remembered (in `HKCU\Software\AIQuota\MiniDashboard`), so it comes back after a
restart. The position is remembered for each arrangement of monitors: place it once at your
desk and once with only the laptop, and it's in the right place after docking and undocking. If
a position isn't on any screen, the window moves onto the nearest one. It uses the same data as the flyout and never fetches
on its own.

### Full-screen overview

The **full-screen button** next to the mini dashboard's **×** (shown while the mouse is over
it) – or **Full-screen overview** in its right-click menu – shows all your accounts at once,
each laid out like the [Android app's](#android-app) detail screen, on the monitor the mini
dashboard is on:

<p>
  <img src="screenshots/overview_dark.png" width="760" alt="Full-screen overview, dark theme: two accounts side by side, Private and Work, each with session and week rings with countdowns, pace and forecast chips, a forecast warning, further limits and credits, an available weekly limit reset, the last 7 days as bars with a hatched forecast bar, and a preview of the yearly heatmap">
  <img src="screenshots/overview_light.png" width="760" alt="The same full-screen overview in the light theme">
</p>

- **Which accounts**: the active account and every account
  [monitored in the background](#monitoring-accounts-in-the-background), in the order of the
  account list.
- **Layout**: one account fills the whole monitor, two are side by side, three in three
  columns, four one per quadrant, more in a grid. Each account's cards are one below the
  other, zoomed to fit and stretched to fill the height. Cards of the same kind are in the same
  row and equally large for every account; where an account doesn't have a card (e.g. no
  further limits), its place stays empty.
- **Each account** shows its name and when it was updated and will be fetched next, then –
  as on Android – session and week as rings with their countdown, reset time, pace and
  forecast, a warning when the forecast reaches a limit before the reset, the
  [further limits](#additional-limits) and credits, a banner per available
  [limit reset](#limit-resets), the last 7 days with the week's forecast, and a preview of the
  [yearly heatmap](#yearly-heatmap). An account whose sign-in has expired shows "Login
  required" instead (log in again from the tray menu).
- **Right-click** (also Shift+F10 or the context-menu key) to choose which of these parts are
  shown, for all accounts – at least one stays on. The choice is remembered (in
  `HKCU\Software\AIQuota\Overview`).
- **Refresh** (top-right, or in the right-click menu) fetches all accounts shown.
- **Hover** a day of the 7-day chart to see its value.
- **Click a heatmap preview** to see that account's yearly heatmap in full screen; **Esc** or
  **←** goes back to the overview.
- **Click a limit reset banner** to open the usage page in your browser, in front of the
  overview.
- **Esc** or **×** (top-right) closes the overview, and the mini dashboard comes back as it
  was. While the overview is open, the mini dashboard is hidden.

The overview covers the whole monitor, taskbar included. It isn't kept on top of other
windows, so a browser opened from it appears in front; it has a taskbar button, so Alt+Tab
brings it back. It follows the light/dark theme, the [accessibility mode](#accessibility) and
the display scaling, updates after every refresh, and counts down every second. It uses the
same data as the flyout and never fetches on its own except with its Refresh button.

### Multiple accounts

If you have more than one Claude account – e.g. a private one and one at work – you can add
them all and switch between them in two clicks, without logging out and in again.

- **Adding**: right-click → **Logged in as …** → **Add account…**. The sign-in uses the
  account you're signed in with on claude.ai in your browser, so the app asks how to open it:
  **Open in browser** (switch accounts on claude.ai first), or **Copy link** to open it in a
  private browser window and sign in with the other account there. If you sign in with an
  account that's already in the list, its sign-in is just renewed.
- **Switching**: pick the account in the **Logged in as …** submenu, or – with more than one
  account – with the **▾** next to the account's name in the flyout, or under **Account** in
  the mini dashboard's menu. The new account's last known values show at once and are
  refreshed right away (unless they're from the last few minutes, e.g. fetched in the
  [background](#monitoring-accounts-in-the-background)).
- **Rename…** gives the active account a short name, e.g. "Work". With more than one account,
  it's shown in the tooltip, the flyout, the mini dashboard and in notifications, so you always
  know which account you're looking at.
- **Remove active account…** deletes that account's sign-in from this PC and switches to the
  next one. Its usage history is kept (**Usage history → Clear history…** deletes it).
- If an account's sign-in expires, it stays in the list marked **login required**; selecting
  it (or **Log in again as …**) signs it in again. The other accounts aren't affected.

Unless you [monitor other accounts in the background](#monitoring-accounts-in-the-background)
or show one on a [Stream Dock key](#stream-dock-controller-support), only the active account is
polled, so the app makes no more requests than with one account. The menu, heatmap and CSV
export belong to the active account. A Stream Dock key shows the active account too, unless you
pick another one for it.
The accounts are listed in `HKCU\Software\AIQuota\Accounts`; their tokens are encrypted per
account in `%APPDATA%\AIQuota\accounts\`. An existing sign-in from before is taken over as the
first account.

#### Monitoring accounts in the background

To keep an eye on another account without switching to it – e.g. whether the work account
still has room while the private one is at its limit – check it under **Logged in as … →
Monitor in background** (off by default; the active account is always fetched). Each monitored
account is then fetched every 5 minutes as well, spread out rather than all at once, and:

- the **flyout** lists it under **Other accounts** at the bottom, with its session and week
  bars – click it to switch to it,
- the **mini dashboard** can show it as a group of its own (**Show → All monitored accounts**),
  or – with only one bar selected – as one row per account,
- its usage is recorded in its own history, so its heatmap and forecasts stay complete,
- you get its **notifications** too, with its name in front (e.g. "Work: Weekly usage at
  91%"); clicking one switches to that account.

<p>
  <img src="screenshots/accounts_dark.png" width="690" alt="Several accounts, dark theme: the flyout of the active account Private with the account button and, at the bottom, the other accounts Work (session and week bars) and Side project (login required); next to it the mini dashboard showing all monitored accounts, once as a group per account with session and week, once as one row per account with only the week">
  <img src="screenshots/accounts_light.png" width="690" alt="The same flyout and mini dashboards in the light theme">
</p>

An account whose sign-in has expired stays listed with **Login required** – clicking it in the
flyout signs it in again.

**Settings → One tray icon per monitored account** (off by default) gives every monitored
account and the active one a tray icon of its own, with its bars and its name in the tooltip.
Left-clicking an icon switches to its account and opens the flyout for it. The right-click menu
is the same on every icon and always acts on the active account. An icon stays with its
account, so the icons don't swap places when you switch.

A problem with one account – expired sign-in, network error – only shows on that account. If
the API answers "too many requests" (HTTP 429), the app waits longer before asking for that
account again (as long as the API says, and doubling each time in a row, up to an hour).

The app gets this data the same way the official `claude` CLI does: by signing you in
with the same public OAuth client Claude Code uses, then calling the same
`/api/oauth/usage` endpoint. No API key, no scraping, no reading another app's stored
credentials — you log in once via your browser, and the token is encrypted on disk for
your Windows user account only.

If your usage crosses 90% for either window, you'll get a one-time
[notification](#notifications). You'll also get one when, at your current rate, the session
is on track to hit its limit within 30 minutes (see [Usage history and forecast](#usage-history-and-forecast)).

### Notifications

AI Quota uses Windows notifications with buttons:

| Notification | Example | Buttons |
|---|---|---|
| Session at 90% or more | `Session usage (5h) at 92% · resets 14:30` | **Open usage page**, **Dismiss** |
| Week at 90% or more | `Weekly usage at 90% · resets Mon 09:00` | **Open usage page**, **Dismiss** |
| [Additional limit](#additional-limits) at 90% or more | `Week · Opus at 91% · resets Mon 09:00` | **Open usage page**, **Dismiss** |
| Session limit forecast | `Session limit (5h) in ~25min at current rate` | **Open usage page**, **Dismiss** |
| [Limit reset](#limit-resets) available | `Limit reset available: 1 weekly reset · use by Sun 18:00. Use it in Claude Code with /limit-reset.` | **Open usage page**, **Dismiss** |
| Unused limit reset ends within 24 hours | `Unused weekly reset ends Sun 18:00 (1 left). Use it in Claude Code with /limit-reset.` | **Open usage page**, **Dismiss** |
| New version | `AI Quota v1.5.0 is available` | **Install…**, **Later** |
| [Stream Dock](#stream-dock-controller-support) port in use | `Stream Dock keys don't work: port 51477 can't be opened, probably because another program (or another Windows user's AI Quota) is using it. …` | **Dismiss** |

- **Open usage page** opens [claude.ai/settings/usage](https://claude.ai/settings/usage) in
  your browser. **Install…** opens the same update confirmation as the menu entry.
- Clicking a notification itself (not a button) opens the [flyout](#tray-flyout).
- Each kind replaces its previous notification in the notification center instead of
  stacking up, and usage warnings disappear from there once their window resets.
- Windows' notification settings apply: AI Quota is listed under **Settings → System →
  Notifications**, where you can turn it off, and with Do Not Disturb on, notifications
  go silently to the notification center.
- If Windows notifications can't be set up, the app falls back to classic tray balloon
  tips. Clicking one does the same as the notification itself; clicking the new-version
  one opens the update confirmation.

For the notification buttons to work, the zip version registers itself with Windows on
its first start (the MSIX/Store version brings this with the package and removes it on
uninstall). That's a few registry entries under `HKCU\Software\Classes` (`AppUserModelId\…`,
`CLSID\{…}`, `AppID\{…}`) and a copy of the app icon under
`%LOCALAPPDATA%\ToastNotificationManagerCompat\Apps\`. Before deleting the zip version, use
**Settings → Remove notification registration and exit…** to remove them. Otherwise they
stay behind; they're harmless, but Windows keeps listing AI Quota in its notification
settings. The next start registers again.

### Session countdown ring

A countdown frame traces the icon's rounded-square edge around the bars, showing how
much of your current 5-hour session is left before it resets:

- It's split into 5 gapped segments, one per hour of the session. Each solid segment is
  a full hour still left, and the segment for the hour currently ticking away shrinks
  gradually — so the number of visible segments alone tells you how many hours remain,
  no hover needed.
- The segments start at the top centre (12 o'clock) and run clockwise. As time passes,
  the ring empties back towards 12 o'clock: the segment just left of the top goes first,
  the one just right of it goes last.
- An hour that has elapsed isn't drawn at all (there's no background track), so a
  session close to resetting shows just a short stub.
- It's white on a dark taskbar and dark grey on a light one, deliberately different from
  the green/yellow/red usage bars so "time left" is never mistaken for "quota used".
- It's redrawn on every refresh (every 5 minutes, see [Usage](#usage)), so it moves in
  5-minute steps rather than continuously.

It can be turned off under **Settings → Show session countdown ring** if you'd rather
keep just the bars. That also hides the countdown on a [Stream Dock](#stream-dock-controller-support)
key showing the 5-hour session.

### Before a session starts

A 5-hour session only starts with your first message after the previous one expired.
Until then, the icon shows that the clock isn't running yet:

- The **session bar** is drawn as an outline only, in the grey of the bars' empty
  background, instead of a filled bar.
- The **countdown ring** is drawn full (all 5 hours are still available) but in that same
  grey instead of white/dark grey.
- The tooltip and the right-click menu show `(not started)` after the session
  percentage, e.g. `Session (5h): 0% (not started)`.

Once you send a message, the next refresh switches back to the normal look with the
countdown running. The dimmed session bar also shows when the countdown ring is turned
off.

### Weekly pace marker

A thin vertical tick on the week bar marks where your weekly usage would be by now if you
spread the 7-day quota evenly over the week. For example, 3 days into the week it sits at
about 43%:

- **Fill stops before the tick**: you're behind pace, with quota to spare.
- **Fill runs past the tick**: you're ahead of pace and on track to run out before the
  weekly reset.

The tick moves from left to right over the week and starts again at the left after the
reset. It's white on a dark taskbar and dark grey on a light one (like the countdown ring),
with a thin outline in the opposite tone so it stays visible over both the coloured fill and
the empty track. The tooltip and the right-click menu show the same value after the week
percentage, e.g. `Week: 62% (2d3h) · pace 43%`. If the tooltip would get too long (with a
new version available, it can reach Windows' 127-character limit), it leaves out the pace.

It can be turned off under **Settings → Show pace markers**, which also removes the pace value
from the tooltip and the menu, and the week's and the session's pace marker everywhere else:
in the [flyout](#tray-flyout), the [mini dashboard](#mini-dashboard), the
[full-screen overview](#full-screen-overview) and on the Stream Dock keys.

### Additional limits

Besides the 5-hour session and the overall week, an account can have further limits, e.g. a
separate weekly limit for one model. AI Quota shows every limit the usage endpoint reports,
without a fixed list of which ones exist, so new limits appear without an app update:

- **Flyout**: a bar of its own for each, with its name (e.g. `Week · Opus`), percentage and
  reset time. Limits of the 5-hour window go under the session bar, all others under the
  week bar. When a limit may only use part of the weekly allowance, a line says so
  (`Can use up to 50% of the weekly limit`).
- **Right-click menu**: a line for each, e.g. `Week · Opus: 41% (until Sunday 08:00, in 3d14h)`.
- **Notifications**: the 90% [warning](#notifications) applies to each of them as well.

The tray icon and the tooltip keep showing the session and the overall week only. Names
come from the API: known windows are translated (`Week`, `Session (5h)`), and what a limit
is scoped to (e.g. the model name) is shown as reported.

### Limit resets

Anthropic sometimes offers accounts **limit resets**: they refill a limit before its regular
reset. When your account has one, AI Quota shows it – the same offer Claude Code's
`/limit-reset` command lists:

- **Flyout and mini dashboard**: a line under the bar the reset refills, e.g.
  `↺ 1 weekly reset available · use by Sun 18:00 (in 3d4h)`: 5-hour resets under the
  session bar, weekly, full and Fable resets under the week bar. Clicking the line in the
  flyout opens the usage page. Other accounts in the flyout show `↺ 1` after their name.
- **Right-click menu**: the same line under the session or week entry.
- **Notifications**: one when a reset becomes available, and one when an unused reset ends
  within 24 hours – each only once per offer, also after a restart.

Nothing is shown while there's no offer. AI Quota only shows resets – use them in Claude
Code with `/limit-reset`.

<p>
  <img src="screenshots/limit_resets_dark.png" width="372" alt="Tray flyout, dark theme: under the week bar the line '1 weekly reset available · use by Sun 18:12 (in 3d4h)', and the other account Work with the marker '↺ 1' after its name">
  <img src="screenshots/limit_resets_light.png" width="372" alt="The same flyout in the light theme">
</p>

### Usage history and forecast

Every successful refresh is saved to a local usage history. The app uses it to forecast
when you'll hit a limit if you keep going at your current rate:

- In the right-click menu, an indented line under the session and week entries shows
  either `↳ Limit in ~40min at current rate` or `↳ On track to reset first`. There's no
  line when there isn't enough recent data yet, when your usage isn't rising, or before a
  session has started.
- In the [flyout](#tray-flyout), the same line sits under the session and week bars, and
  each bar gets a dimmed, hatched extension up to the usage you'd reach by the reset (up to
  100% when the limit comes first), coloured for the level it would reach.
- The tooltip adds ` · limit ~40min` to the session or week line when the limit is forecast
  to come before the reset. If the tooltip would get too long, it leaves out the pace value
  first and then the forecast.
- When the session is forecast to hit its limit within 30 minutes, you get a one-time
  notification. You only get another one after the forecast has gone back above 45 minutes
  (or away).

How the rate is worked out:

- **Session**: from the last 30 minutes, with at least 3 refreshes spanning at least 10
  minutes. A gap of more than 15 minutes (PC asleep, app closed) starts over, so only
  recent, unbroken usage counts.
- **Week**: from the last 24 hours, with at least 6 hours of data, so one heavy session
  isn't extrapolated over the whole week. Gaps don't start over here: weekly usage only
  goes up within a week, so the average across a night is still correct, and it includes
  what you used on other devices in the meantime.
- Only data from the current window counts. After a reset, the forecast starts from
  scratch.

The history stays on your PC. Nothing is sent anywhere.

- **Location**: `%LOCALAPPDATA%\AIQuota\history\`. Each signed-in account has its own file,
  named by a hash of the account ID, so accounts never mix.
- **Format**: one JSON object per line, with the time, session and week usage, their reset
  times, and the credit balance (when your plan reports one).
- **Retention**: entries older than 35 days are deleted automatically. The daily values of
  the [yearly heatmap](#yearly-heatmap) are kept in a second file per account
  (`<hash>.daily.jsonl`) for 400 days.
- Logging out keeps the history. **Usage history → Clear history…** deletes it, including
  the daily values, for all accounts.
- **Usage history → Export as CSV…** saves the signed-in account's history as a CSV file,
  and **Export daily values as CSV…** its daily values (date, share of the weekly quota
  used, session peak, active hours). Both use the list and decimal separators from your
  Windows region settings, so they open as proper columns in Excel on German and English
  systems alike.

### Yearly heatmap

**Usage history → Show yearly heatmap…** (or the calendar button next to the flyout's
"Last 7 days") opens a calendar of the past 12 months, like GitHub's contribution graph:
one square per day, in week columns from Monday to Sunday, coloured by how much of your
weekly quota you used that day. It shows busy periods, quiet weeks, weekends and holidays
at a glance.

<p>
  <img src="screenshots/heatmap_dark.png" width="760" alt="Yearly heatmap, dark theme: a year of days in week columns, coloured in five green levels, with month and weekday labels, a summary line, a legend and the values of a hovered day">
  <img src="screenshots/heatmap_light.png" width="760" alt="The same yearly heatmap in the light theme">
</p>

- **A day's value** is the share of the weekly quota used that day, in percentage points:
  the sum of all increases of the weekly usage between two refreshes, counted on the day of
  the later one. Example: week at 34% in the morning and 52% in the evening → 18% that day.
  - A weekly reset never counts as negative usage. The new week starts at 0, so what it
    shows at the next refresh counts as used since the reset.
  - When the app wasn't running for a while, the increase over that gap counts on the day
    of the next refresh. The total stays correct, but after a longer gap it can land on a
    later day than it was actually used.
  - A day is a calendar day in your time zone, also across daylight saving time changes.
- **Levels**: no usage (grey), then four shades of green for up to 5%, 10%, 20% and above
  20% of the weekly quota. The levels are fixed, so different periods stay comparable (using
  the whole week evenly over 7 days is about 14% a day).
- **No data**: days on which the app didn't run are drawn as an outline only, because
  there's no way to tell whether you used Claude. Days in the future aren't drawn.
- **Hover** a day (or move with the arrow keys) to see its values, e.g. `Tue, 4 Nov 2026 ·
  18% of the weekly quota · session peak 92% · 6 h active` ("active" are the hours in
  which the app recorded data). `Esc` closes the window.
- **Summary** at the top: the number of days with usage, and the busiest calendar week
  (Monday to Sunday) with its total. That total can exceed 100% when a week contains the
  end of one weekly window and the start of the next.

The heatmap shows the signed-in account and follows the light/dark theme, the
[accessibility mode](#accessibility) and the display scaling. It's built from the usage
history, so it starts with whatever history exists: the first time after the update, the
daily values are filled in from the last 35 days, and the rest of the year shows as "no
data" until it has been recorded.

### Accessibility

**Settings → Accessibility mode (high-contrast greyscale)** replaces the green/yellow/red
colours with a black, white and grey palette for people with achromatopsia (complete colour
blindness) or anyone who finds the colours hard to tell apart. No information is shown by
colour alone:

- **Usage level by brightness**: the higher the usage, the more the fill stands out from
  the bar's background - mid grey up to 50%, light grey up to 80%, white above (on a light
  taskbar the other way round: mid grey, dark grey, black).
- **Above 80% also by shape**: a notch just before the end of the fill on the tray icon,
  in the flyout and on the combined Stream Dock key's rings, and diagonal hatching on the
  single-value Stream Dock keys.
- **Bar background**: dark (or light) grey with a thin outline, so the bar's full length
  stays visible against the taskbar without adding large bright areas.
- **Countdown ring**: a mid grey that differs from the brightest fill, so a nearly full
  bar and the ring don't merge.
- **Warning icon and update dot**: black and white with an outline, readable on both a
  light and a dark taskbar.
- **Stream Dock keys**: keep their dark background. The text inside a bar changes colour
  where it crosses the fill edge, so it stays readable on both parts.
- **Yearly heatmap**: the five levels are greys that only differ in brightness, from the
  background's grey to white (on a light background to black), with more than 9:1 contrast
  between "no usage" and the highest level.

The setting is off by default, saved across restarts, and applies immediately to the tray
icon, the flyout, the mini dashboard, the yearly heatmap and the Stream Dock keys. It's
also on automatically while a Windows contrast theme is active (the menu entry then shows
it as checked and can't be turned off). The tooltip and the menu don't change: they already show the exact percentages.

![Tray icon in accessibility mode on a dark and a light taskbar](screenshots/accessibility_tray_icon_states.png)

<p>
  <img src="screenshots/accessibility_flyout_dark.png" width="372" alt="Tray flyout in accessibility mode, dark theme">
  <img src="screenshots/accessibility_flyout_light.png" width="372" alt="Tray flyout in accessibility mode, light theme">
</p>

![Stream Dock keys in accessibility mode](screenshots/accessibility_deck_keys.png)

<img src="screenshots/accessibility_heatmap.png" width="760" alt="Yearly heatmap in accessibility mode, dark and light theme: the levels differ by brightness only">

Contrast (WCAG 2.1): every fill has at least 3.7:1 against the bar background, the bar
outline at least 3.5:1 against the taskbar or flyout background, and text on the Stream
Dock keys at least 7.4:1.

## Installation

This section is about the Windows app; the Android app has its own releases, see
[Android app → Installation](#installation-1).

**Microsoft Store** (not yet available)
~~(recommended — handles installs and updates automatically):~~

~~- [Install via Microsoft Store Website](https://apps.microsoft.com/detail/9NK00NML9J4F)~~
~~- Install via Microsoft Store App: `ms-windows-store://pdp/?productid=9NK00NML9J4F`~~

Or, install manually from a GitHub Release — each release comes in two variants, pick one:

- **`AIQuota-<version>-win-x64.zip`** (self-contained) — no installer, no .NET
  runtime to install separately. Larger download, but works out of the box.
- **`AIQuota-<version>-win-x64-framework-dependent.zip`** (framework-dependent)
  — much smaller download, but requires the
  [.NET 9 Desktop Runtime](https://dotnet.microsoft.com/download/dotnet/9.0) to already
  be installed.

For the manual zip route, **Windows Defender currently notifies about an unknown
publisher** — the Microsoft Store version above doesn't have this problem.

Then:

1. Download your chosen zip from the
   [Releases](https://github.com/bluepoke/ClaudeUsage/releases) page.
2. Unzip it anywhere (e.g. `C:\Tools\AIQuota`).
3. Run `AIQuota.exe`.

The app has no visible window; look for its icon in the system tray (you may need to
click the "show hidden icons" `^` arrow the first time).

## Usage

1. On first run, the icon shows a grey `?` — you're not logged in yet.
2. Right-click the icon → **Log in with claude.ai…**. Your browser opens; approve the
   sign-in there.
3. The icon updates with your live usage bars. Right-click any time for exact numbers,
   or hover for a quick summary. To add a further Claude account, see
   [Multiple accounts](#multiple-accounts).
4. Optionally check **Settings → Run at Windows startup** so it's always there after a reboot.
5. The session countdown ring (**Settings → Show session countdown ring**) is on by
   default; uncheck it if you'd rather see just the plain usage bars.
6. The pace markers (**Settings → Show pace markers**) are on by default too; uncheck it to hide the
   ticks on the bars and the pace value in the tooltip and menu.
7. Switch the display language under **Settings → Language** (German/English) — it defaults to
   your Windows UI language and remembers your choice.

The app polls for updated usage every 5 minutes while it's running (plus whenever you
hit the refresh button in the [flyout](#tray-flyout) or **Refresh now** in the menu), and
refreshes its access token automatically in the background.

**Settings → Automatically check for new version** (on by default) periodically checks GitHub
Releases for a newer version. When one is found, you'll get a one-time
[notification](#notifications) and a new menu entry (e.g. `New version available: v1.2.0`).
Click **Install…** in the notification or the menu entry, and confirm the prompt to
download, install, and restart with the new version —
nothing happens without that confirmation. It picks the same self-contained/framework-
dependent variant you're already running, matching Defender's usual "unknown publisher"
warning for the manual zip route.

## Stream Dock controller support

Enable **Settings → Show on Stream Dock controller** in the right-click menu and a key on any
Stream Dock-protocol device (Soomfon "Stream Controller", Ajazz, Mirabox, ... - the same
hardware/software family under different brands) can show the session, the week and - when your plan has them - the usage credits as
concentric rings (the Android app's Icon widget, including the outlined look before a
session starts), and trigger a refresh on press. With several accounts, each key can show a
different one, so you can watch them side by side. Instead of the rings, a key can show a single value - the 5-hour session (with
an hour-by-hour countdown underneath), the week, or the usage credits - as one large
bar, so you can spread them over several keys. A key can also flash once its value
reaches a threshold you set (90% by default); hold the key to stop it. If the local port the keys
are served on is in use by another program, a notification says so, and the keys start
working once it's free. The keys need a small companion plugin
installed in the controller's host app - see [`streamdock-plugin/README.md`](streamdock-plugin/README.md)
for how it works and how to install it.

## Building from source

Requires the [.NET 9 SDK](https://dotnet.microsoft.com/download) and Windows.

```
git clone https://github.com/bluepoke/ClaudeUsage.git
cd ClaudeUsage
dotnet build
```

To produce a single-file release build like the ones in GitHub Releases:

```
# self-contained (no .NET runtime required on the target machine)
dotnet publish AIQuota -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -o publish

# framework-dependent (smaller, requires the .NET 9 Desktop Runtime on the target machine)
dotnet publish AIQuota -c Release -r win-x64 --self-contained false -p:PublishSingleFile=true -o publish
```

The screenshots in [`screenshots/`](screenshots/) (except the tooltip) are generated from
the app's own rendering code with mock data, so they can be refreshed after UI changes:

```
dotnet run --project tools/Screenshots
```

See [`tools/Screenshots/Program.cs`](tools/Screenshots/Program.cs) for what it renders.

Releases are built automatically by GitHub Actions. The Windows app and the
[Android app](#android-app) are versioned and released independently, each with its own tag
scheme:

| | Windows app | Android app |
|---|---|---|
| Tag | `vX.Y.Z` | `android-vX.Y.Z` (from `android-v1.0.0`) |
| Workflow | [`release.yml`](.github/workflows/release.yml) | [`release-android.yml`](.github/workflows/release-android.yml) |
| Release | `vX.Y.Z`: Windows zips and the Stream Dock plugin | "AIQuota for Android X.Y.Z": `AIQuota-Android-X.Y.Z.apk` and its `.sha256` |

The patterns don't overlap, so an Android release builds nothing for Windows and the other
way round. **Android releases are never marked as GitHub's "Latest" release**: Windows
versions up to 2.1.0 ask `/releases/latest` for an update and would miss every Windows
update while an Android release is "Latest". `release-android.yml` creates its releases
with `--latest=false`; a release created by hand on GitHub must have "Set as the latest
release" unticked.

### Android app

An Android app ([#19](https://github.com/bluepoke/ClaudeUsage/issues/19)) lives in
[`android/`](android/): Kotlin and Jetpack Compose, Android 8.0 or later. It shows every
saved account on one screen, with the flyout's bars, reset times, pace marker, forecast and
limit resets; tapping an account opens its details with the 7-day chart and its yearly
heatmap. Accounts are added by logging in, and can be renamed, reordered and removed.

While the app is open, each account is fetched every 5 minutes; while it's closed, a
background job fetches all accounts every 15 minutes (Android may delay it to save battery).
Every fetch is recorded in the account's history on the phone, and notifies as on Windows:
at 90%, shortly before the session limit, and for limit resets - one notification channel
per kind. The [session forecast](#usage-history-and-forecast) allows for the longer intervals:
when the last 30 minutes don't hold enough values it goes back further, and a gap only starts
it over when it's longer than one and a half intervals (and 15 minutes). With background
updates every 60 or 120 minutes there's none while the app is closed. Settings: language,
theme, accessibility mode, pace markers, both update intervals and notifications.

#### Home screen widgets

![Android widgets: Details, Icon, Bars and All accounts, light](screenshots/android_widgets_light.png)
![Android widgets, dark](screenshots/android_widgets_dark.png)

Four widgets ([#20](https://github.com/bluepoke/ClaudeUsage/issues/20)) bring the tray
icon's glance to the home screen:

- **Icon** (1×1): two rings - session outside, week inside, each with its pace marker - and
  the time left in the session in the middle ("4h", counting down as "MM:SS" in the last
  hour), with the account's short name below.
- **Bars** (2×1): session and week with percentages and reset times ("37% · 1:29:59",
  "82% · 2d3h"); the session counts down by itself. Too narrow, it shows only percentages.
- **Details** (4×2): like the flyout - every bar with reset day and time, pace, forecast and
  limit resets, when the values are from, and a refresh button.
- **All accounts** (4×2): one compact row per account, as many as fit.

When placed, a widget asks for its account and which bars to show (on Android 12+ again via
long press → reconfigure), so several widgets can show different accounts. All are
resizable and adapt their content. A tap opens the app at that account.

Widgets never fetch on their own: they're redrawn after every fetch of the app or its
background job, so they add no API calls or battery use, and show the same values as the
app. Values older than two update intervals are greyed out with the time they're from; a
widget whose account was removed asks for another. Light and dark follow the system; on
Android 12+ the background takes the system's widget colours and corner radius, while the
bars keep the usage colours (or the accessibility palette).

#### Installation

1. Download `AIQuota-Android-<version>.apk` from the newest **AIQuota for Android** release
   on the [Releases](https://github.com/bluepoke/AIQuota/releases) page. (GitHub's
   "Latest" release is always the Windows app, so look for the newest "AIQuota for
   Android" in the list.)
2. Open it on the phone or tablet and allow installing apps from that source (your browser
   or file manager) when Android asks.
3. Later versions install over it, from the app itself (see [App updates](#app-updates)) or
   the same way; accounts, settings and history are kept.

A self-built debug build has its own application ID (`eu.schicht8.aiquota.debug`, shown as
"AI Quota (debug)"), so it installs next to the release app without touching it. A debug
build from before 1.0.0 used the release app's ID with a different key: uninstall that once
before installing the release APK (this deletes its logins and history).

#### App updates

Settings → **App updates** ([#24](https://github.com/bluepoke/AIQuota/issues/24)):

- **Check for updates** asks GitHub's release list for the newest **AIQuota for Android**
  release (Windows releases, drafts and pre-releases don't count) and shows its version,
  download size and a link to the release - or that you have the newest version, or why
  the check failed (no network, GitHub refusing requests for now).
- **Check for updates once a day** (off by default, since it contacts GitHub unasked) does
  the same in the background and notifies a newer version in its own notification channel,
  "App updates". **Not now**, or swiping the notification away, stops notifications for
  that version - Settings still offers it, and the next version is notified again.
- **Update** downloads the APK (with progress, and **Cancel**; it goes on when you leave
  the app). Nothing is downloaded before that. The download must match the release's
  `.sha256` file, be this app, be signed with the release certificate below and have a
  higher version code; otherwise it's deleted and Settings says why. Then Android's package
  installer opens and asks for confirmation - the first time also for the permission to
  install apps from AI Quota. **Install** opens it again later, also after a restart,
  without another download. A download that finishes in the background notifies instead.

The requests go to GitHub over HTTPS with the User-Agent `AIQuota` only, nothing about you
or the device. The section only appears in an app signed with the release certificate and
not installed by a store - not in debug builds.

To check a download, compare it with the `.sha256` file from the same release, and the
signing certificate with the one below:

```
sha256sum -c AIQuota-Android-<version>.apk.sha256
apksigner verify --print-certs AIQuota-Android-<version>.apk
```

The release signing certificate's SHA-256 digest (`apksigner` prints it as
"Signer #1 certificate SHA-256 digest"):

```
03560535d6a1784622cfce4ea3b7670277c3db531b4ecca279089cc03ae6e575
```

#### Building and releasing

The usage rules (parsing, forecast, daily values, heatmap, notifications, widget content)
are ported from the Windows app into `android/core` and covered by its tests.

Requires the Android SDK (e.g. via Android Studio) and JDK 17 or later:

```
cd android
./gradlew test             # core tests
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

Pushing a tag `android-vX.Y.Z` runs [`release-android.yml`](.github/workflows/release-android.yml)
(see [above](#building-from-source)): it runs the tests, builds the release APK with
`versionName` X.Y.Z and `versionCode` `X * 10000 + Y * 100 + Z` (so minor and patch stay
below 100), signs it and publishes it with its checksum. Every release is signed with the
same key, so it installs over the previous one. The keystore is never committed; the
workflow takes it from the repository secrets `ANDROID_KEYSTORE_BASE64` (the keystore,
base64-encoded), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and
`ANDROID_KEY_PASSWORD`, and fails if one is missing. Keep a backup of the keystore and its
passwords outside GitHub: without the key, later APKs can't update installed apps.

Locally, `./gradlew assembleRelease` builds an unsigned APK unless `ANDROID_KEYSTORE_PATH`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` are set as
environment variables or Gradle properties.

### MSIX package (Microsoft Store submission)

The same workflow also builds an unsigned `.msix` package for submission to the
Microsoft Store, from [`AIQuota/Package/AppxManifest.xml`](AIQuota/Package/AppxManifest.xml)
and the placeholder icons in [`AIQuota/Package/Assets`](AIQuota/Package/Assets/).
It's uploaded as a workflow artifact (not attached to the public GitHub Release), for
manual upload to [Partner Center](https://partner.microsoft.com/dashboard) — the Store
signs the package itself during certification, so no local code-signing certificate is
needed.

The app is registered in Partner Center as `PeterKossek.ClaudeUsageTray`, listed at
[apps.microsoft.com/detail/9NK00NML9J4F](https://apps.microsoft.com/detail/9NK00NML9J4F).
The only thing still worth doing manually: replace the placeholder icons in
`AIQuota/Package/Assets/` with real artwork (same file names/sizes).

## Privacy & security notes

- The app only requests the minimal OAuth scopes needed to read your usage
  (`user:inference user:profile`) — not the full scope set Claude Code itself uses.
- Your access/refresh token is stored encrypted (Windows DPAPI, current user only) in
  `%APPDATA%\AIQuota\`, and nowhere else.
- The app never reads Claude Desktop's or Claude Code's stored credentials — every
  login is a fresh, explicit sign-in you approve in your browser.
- The usage request carries Claude Code's User-Agent (`claude-cli/<version>`), because the
  usage endpoint only reports [limit resets](#limit-resets) to Claude Code. The current
  version is read at most every 6 hours from Claude Code's public release channel
  (`downloads.claude.ai`, else the npm registry); these requests carry no account data.

## About this project

This is a personal utility, not an official Anthropic product. It was built with the
help of [Claude Code](https://claude.com/claude-code).

## License

[MIT](LICENSE)
