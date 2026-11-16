# Signal Widgets – design your own Material You widgets

Pick any mix of signals (clock, date, battery, next alarm, next calendar event, notification
count, countdown, note, network, sound mode, storage, memory, uptime, week), order them, choose
a layout (Hero / Grid / List), a tone and a text size. Colours come from the wallpaper
(Material You dynamic colour) on Android 12+, with a baseline Material 3 palette below that.

- Widget: Jetpack Glance, native text and system corner radii, live `TextClock`.
- `render/Plan.kt` decides what fits at the widget's current size (hides labels/captions,
  drops items, shrinks the hero) so text never overlaps. The in-app preview (`ui/Preview.kt`)
  mirrors the Glance layout using the same plan and colour resources.
- Refresh: every 15 min, on alarm/time/locale changes, and on charger/ringer changes while the
  app process is alive. Notification count updates live via a listener.

Build: `cd widgets && ./gradlew assembleDebug`
Screenshots: `./gradlew recordPaparazziDebug` → `app/src/test/snapshots/images/`
