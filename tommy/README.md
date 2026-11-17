# Tommy v2 – on-device notification triage

Kotlin + Jetpack Compose (Material 3, light/dark). A `NotificationListenerService` sorts every
notification into Urgent / Important / Low / Silent and removes anything below your threshold
from the shade, keeping it in Tommy's inbox. Nothing leaves the phone.

Tiers, cheapest first (so battery use stays near zero):
1. Always-alert / always-mute app lists
2. Your regex patterns
3. What you taught Tommy (relabel an alert → same app + sender gets that priority next time)
4. Keyword + Android ranking heuristics (channel importance, conversation flag)
5. Gemini Nano on-device (ML Kit GenAI Prompt API), only for unsure cases, and only if you enable it
6. Quiet hours (only Urgent rings through in the window you set)

Features: today/7-day insights, per-app thresholds, Actions tab (OTP copy, deliveries, bills,
meetings, missed calls extracted by regex), periodic digest of muted alerts (Nano-summarised when
available), snooze a muted alert to resurface later, CSV export, onboarding.

Build: `cd tommy && ./gradlew assembleDebug` (Android SDK 35, JDK 17+).

> **Merged:** Tommy now lives inside the combined app in `../pulse/` (tabs Home/Inbox/Actions/Settings + the Pulse widget). This folder is the old standalone version.
