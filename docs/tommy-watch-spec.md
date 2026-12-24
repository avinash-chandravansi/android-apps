# Tommy for Wear OS: watch face + Wear app (handover spec)

Status: **not started**. This document is a self-contained brief for building it.
Owner: the user of repo `avinash-chandravansi/android-apps`. Written 2026-12-24.

---

## 1. Goal

Bring Tommy to the wrist:
- A **Wear OS app** that shows Tommy's important items (the same "Pulse" slideshow as the
  phone widget) and exposes them as **complications** any watch face can use.
- A **Tommy watch face** (OLED-first, round) with an app-coloured ring around the bezel,
  the time, and Tommy's top item + counts.
- The **phone app** (exists) syncs a compact feed to the watch.

All intelligence (triage, AI summaries) stays on the phone. The watch only displays.

---

## 2. What exists today (phone)

- Repo `avinash-chandravansi/android-apps`, branch **`ccr-c65cf915-7abe36`**, folder **`pulse/`**.
- App label **Tommy**, `applicationId` **`com.pulse.card`**, versionName 2.0.
- Stack: Kotlin 2.2.0, AGP 8.7.3, Gradle 8.14.3 wrapper, compileSdk 35, minSdk 26, Jetpack Compose
  (BOM 2024.12.01, Material 3, dynamic colour), Room 2.7.2 + KSP 2.2.0-2.0.2, DataStore,
  WorkManager, androidx.palette, MediaPipe `tasks-genai` 0.10.35 (on-device LLM),
  ML Kit `genai-prompt` 1.0.0-beta1 (Gemini Nano). Build: `cd pulse && ./gradlew assembleDebug`
  (needs Android SDK 35; `local.properties` with `sdk.dir`). APK is arm64-v8a only (`ndk.abiFilters`).

Key files (all under `pulse/app/src/main/java/com/pulse/card/`):

| File | Role |
|---|---|
| `App.kt` | Application: `prefs` (widget settings), `db` / `settings` / `pipeline` (Tommy triage) |
| `feed/Listener.kt` | **The one NotificationListenerService.** Feeds Tommy triage *and* the widget feed |
| `feed/Feed.kt` | In-memory feed: `FeedItem(key, pkg, app, kind, title, text, time, count, avatar, intent, active, important, muted)`; `Kind` = MESSAGE, CALL, MEDIA, EMAIL, ALERT |
| `feed/Slides.kt` | Ranks feed into `Slide`s (`candidates()` / `build()`); info slides for next event, alarm, greeting |
| `feed/Ai.kt`, `feed/Summarizer.kt`, `feed/LocalLlm.kt` | AI one-line summary + action per item; runs **only while the screen is off**; cached on disk (`Ai.cached(item, settings)`) |
| `feed/AppColors.kt` | App brand colour from the app icon (Palette) → `Scheme` (fill, stroke, accent…) for normal and OLED looks |
| `widget/PulseWidget.kt` | Home-screen widget (RemoteViews ViewFlipper + border-timer ring) |
| `ui/OpenActivity.kt` | Tap handler: removes the item from the feed, then fires the notification's own PendingIntent |
| `tommy/data/*` | Room DB: `AlertEntity` (inbox), `ActionEntity` (OTP/delivery/payment/meeting/call/todo), `MemoryEntity` |
| `tommy/classify/*` | Triage pipeline (app lists → regex → learned → heuristics → Gemini Nano) and `ActionExtractor` |
| `ui/MainActivity.kt` | Tabs: Home, Inbox, Actions, Widget, Settings |
| `data/Prefs.kt` | Widget settings incl. `hideText` (privacy), `look` (COLOR / OLED), AI engine |

---

## 3. Platform facts (verified Dec 2026)

- **Watch Face Format (WFF) is required** for installing watch faces on all Wear OS devices since
  January 2026. WFF is declarative XML + resources; the bundle **must contain no code**
  (`android:hasCode="false"`).
  https://developer.android.com/training/wearables/wff
- The watch-face bundle **must be a separate app bundle** from any Wear app that has code
  (Google Play rejects a bundle containing both).
  https://developer.android.com/training/wearables/wff/setup
- App data reaches a watch face only through **complications**: a Wear app implements a
  `SuspendingComplicationDataSourceService` (`onComplicationRequest`, `getPreviewData`), declared with
  the `ACTION_COMPLICATION_UPDATE_REQUEST` intent filter, `SUPPORTED_TYPES` meta-data, and
  protected by `BIND_COMPLICATION_PROVIDER`. Types include SHORT_TEXT, LONG_TEXT, RANGED_VALUE,
  GOAL_PROGRESS, SMALL_IMAGE, ICON, LARGE_IMAGE, WEIGHTED_ELEMENTS.
  https://developer.android.com/training/wearables/complications/exposing-data
- WFF v4 (Wear OS 6+) adds photos and animated ambient↔interactive transitions; v5 adds blend modes
  and stroke corner `join`. Set the lowest WFF version that has the features used, with a matching
  `minSdkVersion`. https://developer.android.com/training/wearables/wff/release-notes
- Phone↔watch **Wearable Data Layer** requires the phone app and the Wear app to share the **same
  package name and signing key**.

Consequence: three deliverables, two of them new.

---

## 4. Architecture

```
Phone: Tommy (com.pulse.card)                   Watch
┌───────────────────────────────┐   DataClient    ┌───────────────────────────────┐
│ Listener → Feed/Slides/Ai     │ ──/tommy/feed──▶│ Wear app (com.pulse.card)     │
│ WearSync (new)                │                 │  • complication sources        │
│ WearListener (new) ◀──────────│◀── Message ─────│  • Pulse pager UI, tile        │
└───────────────────────────────┘ /tommy/clear…   └──────────────┬────────────────┘
                                                                  │ complications
                                                   ┌──────────────▼────────────────┐
                                                   │ Watch face (WFF, no code)      │
                                                   │ com.pulse.card.watchface       │
                                                   └───────────────────────────────┘
```

Suggested Gradle layout inside `pulse/`: keep `:app` (phone), add `:wear` (Wear app, **same
applicationId `com.pulse.card`**, signed with the same key) and `:watchface` (resource-only WFF
module, applicationId `com.pulse.card.watchface`, `hasCode=false`, built and shipped as its own bundle).

### 4.1 Sync protocol (phone → watch)

`DataClient` item at path **`/tommy/feed`**, written only when the visible content changes
(reuse the idea of `PulseWidget.signature`), never on a timer:

| Key | Type | Notes |
|---|---|---|
| `v` | Int | schema version, start at 1 |
| `updatedAt` | Long | epoch ms |
| `waiting` | Int | active MESSAGE + CALL items |
| `actions` | Int | pending `ActionEntity` rows |
| `mutedToday` | Int | Tommy alerts with `passed = false` since local midnight |
| `items` | `ArrayList<DataMap>`, max 5 | from `Slides.candidates(settings).take(5)` |

Each item DataMap: `id` (feed key), `kind`, `app`, `pkg`, `title`, `line` (AI line if cached, else
text; **"New message" when `hideText`**), `action` (AI action or default verb, nullable),
`time` (ms), `color` (Int, `AppColors.seed`), `count` (Int), and `icon` as a small PNG
`Asset` (≤ 64 px), deduplicated per package.

### 4.2 Watch → phone (MessageClient)

| Path | Payload | Phone does |
|---|---|---|
| `/tommy/clear` | item id | `Feed.remove(id)`, `PulseWidget.request`, then re-sync |
| `/tommy/done` | action id | mark `ActionEntity` done, re-sync |

**Open on phone**: the watch uses `RemoteActivityHelper.startRemoteActivity` with an intent for a
new exported deep-link activity on the phone (e.g. `tommy://open/<id>`) that runs the same logic as
`ui/OpenActivity` (remove from feed, fire the notification's PendingIntent, fall back to the app).
Do **not** try to start activities from a phone background service on message receipt: Android's
background-activity-start rules block it.

---

## 5. Wear app (`:wear`)

Compose for Wear OS, Material 3 for Wear (`androidx.wear.compose:compose-material3`).

**Complication data sources** (each its own service):

| Name | Types | Content |
|---|---|---|
| Tommy: Top signal | LONG_TEXT (+ SMALL_IMAGE icon) | `Priya · Dinner at 8:30, still on?` |
| Tommy: Waiting | SHORT_TEXT, RANGED_VALUE | count of waiting conversations |
| Tommy: Next action | SHORT_TEXT | `Track order`, `Pay ₹4,200`; an OTP shows as `Code ready`, never the digits |

- Push updates with `ComplicationDataSourceUpdateRequester` when a new `/tommy/feed` arrives; set a
  long `UPDATE_PERIOD_SECONDS` (or 0) so the system doesn't poll.
- Tap action on every complication: open the Wear app at that item.
- `getPreviewData` returns sample data for the watch-face picker.

**Pulse pager** (main activity):
- Full-screen cards, one per item; app colour fill (or OLED black) with an **app-coloured ring
  around the round screen that runs once per card** and auto-advances (default 8 s; matches the
  phone's loop time setting if synced). Swipe to move manually; auto-advance pauses after a touch.
- Card actions: **Open on phone**, **Clear**, **Done** (for actions).
- Ambient mode: no animation, outline only, true black.
- OTP cards show `Code ready` until tapped; then show the code for 30 s.

**Tile** (optional, phase 4): counts + top 3 items, tap opens the pager.

---

## 6. Watch face (`:watchface`, WFF)

- Round, OLED-first. Centre: large digital time (optionally date below).
- **Bezel ring**: arc in the accent colour around the edge (the widget's border timer, made circular).
- Complication slots:
  - top, wide: LONG_TEXT, default provider *Tommy: Top signal*;
  - bottom: SHORT_TEXT / RANGED_VALUE, default *Tommy: Waiting*;
  - left/right small: SHORT_TEXT / RANGED_VALUE / ICON, user choice (battery, next event…).
- **Ambient**: time + thin ring outline + waiting count only; no fills, no animation.
- `UserConfigurations`: accent colour (6–8 options), ring on/off, style (colour / OLED).
- Validate with Google's WFF validator and memory-footprint checks before release.

---

## 7. Privacy and battery rules (must-haves)

- AI never runs on the watch; no network on the watch; no polling loops.
- Phone syncs only on content change (debounced like `PulseWidget.request`, 400 ms).
- Message text hidden on the **watch face** by default (`Priya · 3 new`); full text only inside the
  Wear app. Phone `hideText` = hide everywhere.
- OTP / PIN text never on the watch face, never in complications.
- No API keys leave the phone.

---

## 8. Testing

- The usual cloud sandbox has **no KVM**: no phone or Wear emulator. Verify with:
  - unit tests for the DataMap (de)serialisation and the signature/debounce;
  - **Paparazzi** screenshots of the Wear Compose screens (use a round Wear device config). Known
    quirks in this repo: pass `appCompatEnabled = false` to `Paparazzi(...)` (ML Kit pulls in
    AppCompat), and layoutlib can't render adaptive icons or animated vectors (see
    `pulse/app/src/test/.../TestUtil.kt`, `IconShot.kt`);
  - the WFF validator for the watch face.
- Real-device check needs the user's watch (ADB from a computer, or install via the phone).

---

## 9. Phases and acceptance

| Phase | Deliverable | Done when |
|---|---|---|
| 1 | Phone `WearSync` + `WearListener`; `:wear` with the three complication sources | Builds; unit tests for sync pass; complications show sample data in screenshots |
| 2 | Wear pager with ring timer, Clear/Done, Open on phone | Screenshots of a message, a media and an action card; clear/done round-trip unit-tested |
| 3 | `:watchface` WFF with ambient mode and user configurations | Passes the WFF validator; separate bundle builds |
| 4 | Tile + polish | Tile screenshot; README updated |

## 10. Open questions for the user

1. Which watch (Pixel Watch / Galaxy Watch, model)? Sets the Wear OS / WFF version floor.
2. Build all three pieces, or start with the Wear app + complications (works with any watch face)?
