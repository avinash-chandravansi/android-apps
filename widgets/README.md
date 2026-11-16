# Signal Widgets – a widget you design

Pick any mix of "signals" (clock, date, battery, storage, memory, network, next alarm, next
calendar event, notification count, sound mode, countdown, note, uptime, week), order them,
choose a layout (list / grid / hero) and style (background, opacity, radius, padding, text,
accent, size). The in-app preview uses the same renderer as the home-screen widget.

The widget is drawn to a bitmap (full styling freedom); the clock is a live TextClock overlaid
in its slot. Refreshes every 15 min plus on power/alarm/date/connectivity changes.

Add from the app (pin) or from the launcher widget picker (choose a design). Each placed widget
is bound to a design; editing a design updates every widget using it.

Build: `cd widgets && ./gradlew assembleDebug`.
