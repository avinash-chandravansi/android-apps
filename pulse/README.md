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
