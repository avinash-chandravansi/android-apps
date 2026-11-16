# Tommy – on-device notification triage

Kotlin + Jetpack Compose. A `NotificationListenerService` classifies every notification as
Urgent / Important / Low / Silent and removes anything below your threshold from the shade
(kept in history).

Classification tiers (cheapest first, so battery use stays near zero):
1. Always-alert / always-mute app lists
2. User regex rules
3. Keyword/package heuristics
4. Gemini Nano on-device (ML Kit GenAI Prompt API), only for cases the heuristics are unsure about

Build: `cd tommy && ./gradlew assembleDebug` (needs Android SDK 35, JDK 17+).
Gemini Nano needs a supported device (AICore); otherwise it falls back to heuristics.
