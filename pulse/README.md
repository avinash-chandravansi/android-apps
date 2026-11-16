# Pulse – one living card for your home screen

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
  Cloud (NVIDIA Nemotron). Summaries are generated only while the screen is off
  (`feed/Summarizer.kt`: SCREEN_OFF → WorkManager batch, battery-not-low, optional charging-only;
  SCREEN_ON cancels). Results are cached on disk; the model is loaded per batch and closed after.
- Tapping a slide goes through `ui/OpenActivity`, which removes it from the card and then fires the
  notification's own PendingIntent (falls back to the app).
- Cloud details: NVIDIA Nemotron (`feed/Ai.kt`, build.nvidia.com OpenAI-compatible API):
  one-line summary + next action per card. Key is entered in the app and stored on the device only.
  OTP/PIN-looking text is never sent; each message is sent once and cached; falls back to raw text.

Build: `cd pulse && ./gradlew assembleDebug`
Screenshots of the real widget layout: `./gradlew recordPaparazziDebug` (see `screenshots.png`).
