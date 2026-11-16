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
- Tapping a slide opens that notification (the chat, the song, the email).

Build: `cd pulse && ./gradlew assembleDebug`
Screenshots of the real widget layout: `./gradlew recordPaparazziDebug` (see `screenshots.png`).
