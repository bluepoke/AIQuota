# AIQuota Stream Dock plugin

Shows AIQuota's session/weekly/credit usage on a key of a Stream Dock-protocol
controller (Soomfon "Stream Controller", Ajazz, Mirabox, ... - these are the
same hardware/software family under different brands) and refreshes AIQuota
when that key is pressed.

## Display styles

There's one action, "AIQuota". Select a key with it and pick what that key
shows from the **Display** dropdown in the host app's settings panel, so you
can put several keys side by side:

| Style | Shows |
|---|---|
| **Combined** (default) | Like the Android app's Icon widget: the session (outside, 5 segments) and the week (inside, 7 segments, in a lighter shade) as two rings, each with its forecast as striped arc and its pace tick (following "Show pace markers"). In the centre a third ring for the usage credits (4 segments) when the plan reports them, otherwise nothing. Before a session starts the outer ring is only outlined. Logged out: empty rings with a "?". |
| **5h session** | The session usage as one large bar, with its forecast as stripes above the fill and 5 countdown blocks underneath - one per hour left (following AIQuota's "Show session countdown ring" setting). Before a session starts, the bar is an outline and the blocks are dimmed. |
| **Week** | The weekly usage as one large bar, with its forecast as stripes above the fill and the weekly pace marker as two notches at the bar's left and right edges (following AIQuota's "Show pace markers" setting). |
| **Credit** | The usage credit balance as one large bar, or "–" when your plan reports none. |

All styles share the combined key's colours: a neutral grey track and the forecast stripes in the colour of the level the projected value would reach.

Every style uses the same colours as the tray icon (green ≤ 50%, yellow
50–80%, red > 80%) and refreshes AIQuota when pressed. Keys placed before
styles existed keep showing the combined view.

## Accounts

With several accounts in AIQuota, each key can show a different one - e.g. a
combined key for your private account next to one for your work account.
Pick it from the key's **Account** dropdown:

- **Active account** (default): follows the account selected in AIQuota's
  tray, as before. Keys placed before this setting existed keep doing that.
- A saved account, by the name the tray menu shows: the key keeps showing
  that account, whichever one is active. AIQuota polls it as long as a key
  shows it, even if it isn't monitored in the background - but only for the
  deck: it doesn't appear in the flyout or the mini dashboard, gets no tray
  icon and no notifications.
- A short press refreshes the key's own account, and flashing uses its values.
- An account that needs a new login shows the "?" until you log in again; an
  account removed from AIQuota shows a struck-through person (and
  "(removed)" in the dropdown) instead of falling back to another account.
- **Show account name as title** (off by default) puts the account's name
  (its short name if you gave it one) on the key, so two otherwise identical
  keys can be told apart.

AIQuota's global settings - accessibility mode, pace markers, session countdown -
apply to every key, and so does its language: the titles of the single-value keys are
in English or German, as chosen in AIQuota.

## Flashing at a threshold

A key flashes while the value it shows is at or above a percentage you set:

| Style | Flashes based on |
|---|---|
| **Combined** | the higher of session and week |
| **5h session** | the session usage |
| **Week** | the weekly usage |
| **Credit** | the credit usage (never, if your plan reports no credits) |

- **Settings**: in the key's settings panel, **Flash when usage reaches
  threshold** (on by default) and **Flash threshold (%)** (1–100, default 90 -
  the same as AIQuota's warning notification). The threshold field is disabled
  while flashing is off. Changes apply right away. Keys placed before this
  version get the defaults.
- **How it flashes**: the key alternates every 500 ms between its normal image
  and a copy dimmed to 40% - one flash per second, below the WCAG limit of 3
  per second. It never switches to a brighter frame, and with AIQuota's
  accessibility mode on the dimmed frame stays greyscale.
- **When it stops**: as soon as the value drops below the threshold (e.g.
  after a reset), and while AIQuota isn't reachable or you're not logged in.
- **Stop it by holding the key**: hold a flashing key for at least 0.6 seconds.
  It stops flashing and shows its normal image, without refreshing. It stays
  quiet until its value has dropped below the threshold, and flashes again the
  next time the value reaches it. Holding one key doesn't affect other keys.
  This is kept in memory only: after the host app or the plugin restarts, a key
  that is still at or above its threshold flashes again.
- **Short press**: still refreshes, as before. Holding a key that isn't
  flashing does nothing.

## Settings panel language

The key's settings panel is in German if the Stream Dock software is set to German, and
in English otherwise.

## How it works

```mermaid
flowchart LR
    Host["Stream Dock host app\n(loads plugin/index.html\ndirectly in its own runtime)"] <-->|WebSocket| Plugin["plugin/index.js"]
    Plugin <-->|"HTTP, 127.0.0.1:51477"| Bridge["AIQuota.exe\n(StreamDockBridge.cs)"]
```

- AIQuota renders the key image as a 200x200 PNG and serves it, plus the raw
  percentages, from a small loopback-only HTTP endpoint
  (`GET /status?style=combined|session|week|credit&account=<key>`, style
  defaulting to `combined`, account to the active one) - see
  [`AIQuota/StreamDock/StreamDockBridge.cs`](../AIQuota/StreamDock/StreamDockBridge.cs)
  and [`DeckKeyRenderer.cs`](../AIQuota/StreamDock/DeckKeyRenderer.cs).
  A `POST /refresh` there triggers the same refresh the tray's "Refresh now"
  menu entry does (`?account=<key>`: refreshes that account instead), and
  `GET /accounts` lists the saved accounts (key, name, title, whether it's
  active - no tokens) for the settings panel.
- This is a normal Stream Dock JavaScript plugin (per the
  [official SDK](https://github.com/MiraboxSpace/StreamDock-Plugin-SDK) /
  [docs](https://sdk.key123.vip/en/)): `manifest.json`'s `CodePath` points at
  `plugin/index.html`, which the Stream Dock host loads directly inside its
  own embedded runtime - there's no separate executable or build step. The
  plugin's JS (`plugin/index.js`) polls `/status` every 4 seconds for each
  visible key, with that key's style, and pushes the image it gets back onto
  the key via `setImage`, and calls `/refresh` on a short press (decided on
  `keyUp`, measured from `keyDown`), using the bundled `axios` HTTP client
  (`plugin/utils/axios.js`, vendored from the SDK's own template).
- Flashing is done entirely in the plugin: it compares the percentages from
  `/status` with the key's threshold, makes the dimmed frame by drawing the
  PNG onto a canvas, and runs a 500 ms timer per flashing key next to the
  4-second poll.
- The settings panel is the action's property inspector
  (`propertyInspector/usage/`, set as `PropertyInspectorPath` in
  `manifest.json`). It saves the choices as the key's `style`, `account`
  (plus `accountName`, to name a removed account), `showAccountTitle`,
  `flashEnabled` and `flashThreshold` settings, which the plugin receives via
  `willAppear`/`didReceiveSettings`. Its German texts are in `texts.js`. For the account list it asks the plugin
  (`sendToPlugin`), which fetches `/accounts` and answers with
  `sendToPropertyInspector`.
- The two only talk to each other via `127.0.0.1` - no pairing, no vendor
  HID/USB protocol, no Companion/OpenDeck middleware.

In AIQuota, enable the bridge from the tray menu: **"Show on Stream Dock
controller"** (off by default, since it opens a local port).

If another program already uses the port - or AIQuota of another Windows user who is
signed in at the same time - AIQuota says so in a notification and runs without the
bridge. It tries again every 15 seconds, so the keys start working by themselves once
the port is free. While it's another user's AIQuota that has the port, that one answers
the keys: they show that user's accounts.

## Setup

1. In AIQuota's tray menu, enable **"Show on Stream Dock controller"**.
2. Copy the whole `eu.schicht8.aiquota.sdPlugin` folder as-is into the Stream
   Dock host app's plugin directory (no build step - it's plain JS/HTML):
   ```
   %AppData%\HotSpot\StreamDock\plugins\
   ```
3. Restart the Stream Dock host app (it only scans the plugins folder on
   startup). The action shows up as "AIQuota" / "Claude Usage" in its action
   list - drag it onto a key.
4. Optionally pick a **Display** style for the key in its settings panel (see
   [Display styles](#display-styles)) and an [account](#accounts); repeat
   with more keys for a separate session/week/credit view or other accounts,
   and adjust [flashing](#flashing-at-a-threshold)
   if you like. When updating from an older version, replace the whole folder
   and restart the host app.

## Known caveats

- Only verified against the publicly documented protocol (registration
  handshake, `willAppear`/`willDisappear`/`keyDown`, `setImage`), not against
  a physical Soomfon "Stream Controller Classic" - I don't have one to test
  end-to-end. If the key doesn't update, open the host app's plugin debug
  console at `http://localhost:23519/` and check this plugin's log output.
- The bridge's port (51477) is fixed and shared between
  `StreamDockBridge.cs` and `plugin/index.js` - if you change one, change
  the other.
- The settings panel (property inspector), flashing, the long press and the
  account title are also only built against the SDK template, not tested on
  a physical device.
  If the settings panel stays empty, check the host app's debug console as
  above.
- `plugin/utils/common.js`, `plugin/utils/worker.js`,
  `plugin/utils/axios.js`, `propertyInspector/utils/common.js`,
  `propertyInspector/utils/action.js` and everything in `static/css/` are
  vendored verbatim from the SDK's own
  [JavaScript plugin template](https://github.com/MiraboxSpace/StreamDock-Plugin-SDK/tree/main/SDJavaScriptSDK/com.mirabox.streamdock.xxx.sdPlugin) -
  don't hand-edit them, re-fetch from there instead if the SDK updates.
