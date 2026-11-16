# Metro – Windows Phone-style launcher for Android

Kotlin + Jetpack Compose. Start screen of Metro tiles (small/medium/wide, 4-column grid, WP accent
palette, dark/light), tilt-on-press, staggered fly-in, drag/resize/unpin edit mode, alphabetical
app list with letter jump grid and search, settings.

Live tiles: a NotificationListenerService feeds each app's tile. Tiles with notifications flip
on X (WP style) between the icon face and the latest messages, cycling through up to 5, with a
count. Clock and Calendar tiles update live. Opening an app clears its tile.

Build: `cd metro && ./gradlew assembleDebug`.
