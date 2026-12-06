# Tommy – notification triage + Pulse widget (one app)

The app (label "Tommy", package `com.pulse.card`) combines:
- **Tommy triage** (`tommy/`): one shared notification listener classifies every notification
  (app lists → your regex → learned relabels → heuristics → optional Gemini Nano), mutes anything
  below your threshold into the Inbox, extracts Actions (OTP, deliveries, bills, meetings), quiet
  hours, digest, snooze, CSV export. Tabs: Home, Inbox, Actions, Settings.
- **Pulse widget** ("Tommy Pulse", Widget tab): the slideshow card described below. Items Tommy
  muted stay off the card in "Important only" mode.

Icon: adaptive vector (`drawable/ic_launcher_{bg,fg,mono}.xml`) with a themed monochrome layer.

## Pulse widget

A single Material You widget that cycles every few seconds through what matters right now:
latest message from each chat (with the sender's photo), missed calls, important alerts, what's
playing (album art), your next event and alarm, and a greeting that tells you how many
conversations are waiting. It is never empty.

- Content comes from a NotificationListenerService (`feed/Feed.kt`). Silent/low-importance,
  progress, system and promo notifications are skipped. Dismissed messages stay as "Earlier" for 3h.
- Slides are built once (`feed/Slides.kt`) and drawn by both the widget and the in-app preview.
- The widget is a `ViewFlipper` inside RemoteViews: the launcher animates it, so there is no
  5-second wake-up and it only flips while visible. The app redraws only when content changes,
  plus a 15-minute refresh for times.
- Tapping a slide opens that notification (the chat, the song, the email); falls back to the app.
- Each slide is painted in its app's icon colour (`feed/AppColors.kt`, androidx.palette). Looks:
  app colours (tinted fill + glow + outline) or OLED (pure black, outline in the app colour).
- Show: important only, or everything from every app; per-app on/off for all installed apps.
- AI engine: Off / On-device (MediaPipe LLM, e.g. Gemma 3 1B .task imported by the user, CPU) /
  Cloud (Gemini API, key from Google AI Studio; default gemini-3.5-flash-lite). Summaries are generated only while the screen is off
  (`feed/Summarizer.kt`: SCREEN_OFF → WorkManager batch, battery-not-low, optional charging-only;
  SCREEN_ON cancels). Results are cached on disk; the model is loaded per batch and closed after.
- Tapping a slide goes through `ui/OpenActivity`, which removes it from the card and then fires the
  notification's own PendingIntent (falls back to the app).
- Gemini API: `generateContent` with the key in the `x-goog-api-key` header, JSON response mode.
  Key is entered in the app and stored on the device only. OTP/PIN-looking text is never sent;
  each message is sent once and cached; falls back to the original text.
## Border timer
The card's outline doubles as the timer: a line in the app's colour runs once around the border per
slide, and the next slide arrives as it closes the loop. It's an animated vector in a ProgressBar, so
the launcher animates it with no app wake-ups. RemoteViews can't size or swap that drawable at
runtime, so `tools/gen_rings.py` generates one per card aspect (1.7–3.2) and loop time (3–12 s);
the widget picks the closest to its real size. Android 11 and older show a solid outline instead.

## Watch (Wear OS)

Two extra modules in this project:

- **`wear/`** (package `com.pulse.card`, same id and signing key as the phone app, which is what lets them talk over the Wearable Data Layer).
  The phone sends the widget's slides, Tommy's open actions and today's numbers (`wear/WatchSync.kt`). The watch app shows them as pages
  (slides, Tommy actions with OTP codes, a "Today" ring), has a tile, buzzes for new urgent items, and sends ✓ Seen / ✓ Done back
  (`wear/WatchListener.kt`).
- **`face/`** (package `com.pulse.card.face`): the watch face, in Watch Face Format v4 (resource only, no code). This watch (One UI 8 Watch) only lists
  Samsung faces and Watch Face Format faces, so a Jetpack `WatchFaceService` face does not work here. `face/tools/gen_face.py` generates
  `res/raw/watchface.xml`; run it after editing.

How the face works: three card slots are fed by `CardProvider0..2` in `wear/`. Each is a RANGED_VALUE complication whose *title* is the app name and
*text* a generic label ("New message"), so the face never shows names or message text. The accent colour (0xRRGGBB) is the value and a small code
(urgent, urgent mode, number of cards) is packed into the minimum; the face turns those into the app colour, the border timer, the breathing urgent
fill and the 8 s rotation using clock expressions. Tapping opens `DetailActivity` with the full content (not over the lock screen).

Urgent items (Gemini rating) pin to the face and breathe, wake the screen and buzz (`wear/Alerts.kt`), repeat every 5 min up to 3 times, and can be
snoozed for 30 min from the detail view.

Debug builds of `wear/` accept `adb shell am broadcast -n com.pulse.card/com.pulse.card.wear.DebugReceiver -a com.pulse.card.wear.DEBUG_URGENT`
(also `DEBUG_NORMAL`, `DEBUG_RESET`) to fake slides.

Build: `./gradlew :app:assembleDebug :wear:assembleDebug :face:assembleDebug` (JDK 17, Android SDK 35).
Install the watch app first, then the face, then pick **Tommy** under "Add watch face" on the watch.

## Agent (Claude Code in a sandbox)

The **Agent** tab runs Claude Code inside a small Linux that lives in Tommy's private storage, and wakes it on a schedule to manage notifications.

- **Sandbox** (`agent/Sandbox.kt`): Alpine Linux started with `proot`, no root. Android only lets an app execute files from its native library directory, so `proot` and its loader ship as `libproot.so` / `libproot_loader.so`; programs inside the sandbox are mapped by that loader. Setup unpacks the bundled Alpine rootfs, then installs Node.js and Claude Code from the network (about 600 MB on disk).
- **Bridge** (`agent/McpServer.kt`, `agent/AgentTools.kt`): a Model Context Protocol server on `127.0.0.1`, random port, with a token that lives for one run. Tools: `get_notifications`, `get_history`, `get_watch_alerts`, `dismiss`, `snooze`, `notify_user` (phone), `watch_notify` / `watch_clear` (watch), `get_settings`, `set_app_mode`, `set_rule`, `remove_rule`, `set_quiet_hours`, `get_actions`, `complete_action`, and `reply` (only when the toggle is on). Verification codes are replaced before any text leaves the app.
- **Learned rules** (`agent/AgentPolicy.kt`): the agent only wakes now and then, so it teaches Tommy rules (one app, optional text pattern, level `urgent` / `normal` / `quiet` / `mute`) that Tommy applies the moment a notification arrives: in triage, on the card, on the watch and on the lock-screen alert. Rules are listed in the Agent tab and can be removed there.
- **Protected apps**: Outlook and Teams by default, editable in the tab. No learned rule applies to them and the agent cannot dismiss, snooze or mute them.
- **Your instructions**: `memory/instructions.md`, edited in the tab; the agent reads it first and may not change it. Its own notes go to `memory/about-me.md` and `memory/patterns.md`.
- **Runs** (`agent/Agent.kt`): WorkManager wakes it every 15 min to 8 h. A run is skipped when nothing new arrived. Claude Code runs headless in `--restricted` mode (no shell, no web fetch, file tools confined to its folder) and may only call Tommy's tools.
- **Sign-in**: paste a token from `claude setup-token` (or an Anthropic API key) in the Agent tab. It is stored in the app's private preferences.
- **Workspace** (`files/agent/workspace`, `/root/tommy` inside):
  - `memory/` what the agent has learned about you; never cleaned up
  - `history/YYYY-MM-DD/notifications.jsonl` every notification Tommy saw that day
  - `history/YYYY-MM-DD/runs/HHmm.md` one file per run: summary and every change it made
  - `reports/` longer notes
  - A weekly job deletes history days older than the retention set in the tab (2 to 12 weeks).

Bundled third-party binaries, unmodified, from the Termux package repository: `proot` 5.1.107 (GPL-2.0), `libtalloc` 2.5.0 (LGPL-3.0), `libandroid-shmem` 0.7 (BSD-3-Clause); and the Alpine Linux 3.24.4 aarch64 mini root filesystem.

Debug builds: `adb shell am broadcast -n com.pulse.card/.DebugReceiver -a com.pulse.card.DEBUG_BOX_INSTALL` (also `DEBUG_BOX_EXEC -e cmd "…"`, `DEBUG_AGENT_MCP`, `DEBUG_AGENT_RUN`, `DEBUG_AGENT_ALERT`).

### The watch only hears from the agent

Nothing reaches the watch unless the agent sends it. `watch_notify` composes a card: title and text (shown after a tap), a short public label for the watch face, an icon (any emoji, or `app:<package>`), a colour, a vibration pattern (`none`, `tap`, `double`, `triple`, `long`, `heartbeat`, `alarm`) and whether it wakes the screen. The phone renders the emoji and sends the card over the Data Layer; the watch plays the pattern once and shows a full-page popup only for `wake` cards.

The agent runs on a schedule, so two things keep the wrist timely: an `urgent` rule carries its own card look and fires the instant a matching notification arrives, and anything else Tommy or Gemini flags as urgent wakes the agent early (at most once every 4 minutes) to decide.

Watch screens can be rendered without a watch: `gradle :wear:recordPaparazziDebug`.

### Buttons on watch cards, and the Actions list

- A watch card can carry up to two buttons (`source_key` + `buttons` in `watch_notify`, or `watch_buttons` on an urgent rule). Each is one of the source notification's own actions; tapping it on the watch sends `/pulse/act`, and the phone presses that action (`Listener.pressAction`), filling a reply box with the agent's canned text when the action needs one.
- The Actions tab is curated by the agent (`add_action`, `complete_action`). Only verification codes are still pulled out locally, because the agent never sees codes.
