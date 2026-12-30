# Family Guard

Blocks chosen social apps (and their websites in browsers) on a family member's Android phone,
on a schedule (default 3 PM – 9 PM), controlled per device from a static GitHub Pages file.
It is visible and transparent by design: it shows a clear "blocked" screen, and it never reads
messages or reports which apps were opened. Install it with the phone owner's knowledge.

## Parts

| Path | What |
|---|---|
| `app/` | The Android app (Kotlin, Compose). `./gradlew assembleDebug` (Android SDK 35, JDK 17+) |
| `pages/control.txt` | The file phones read. Top lines apply to everyone; `DEVICE: name` sections override per phone |
| `pages/admin.html` | Control panel: buttons per device, saves `control.txt` through the GitHub API; shows phone check-ins |

## How it works

- `service/GuardService` (accessibility service) sees the foreground app. A blocked app, or a blocked
  site in a browser's address bar, is replaced by `ui/LockActivity`. While an allowed listed app is
  open it re-checks every 30 s, so it closes when the blocked hours start.
- `core/Rules` + `core/Store`: the policy. Order: Emergency off (local) → pause (master password or a one-time code) → control
  page (if set and read) → the phone's own schedule.
- `core/Sync`: reads the control page every 15 min (WorkManager) and when a listed app is opened.
  Keeps the last good answer when offline.
- `core/Report` (optional): check-in. One GitHub issue per phone in a repo you choose, updated with
  device name, last seen, whether the blocking service and uninstall lock are on.
- One-time codes (`core/Totp`, RFC 6238): the phone makes a secret, the parent scans it into any
  authenticator app. A 6-digit code typed on the blocked screen pauses blocking for a set time
  (15 min – 2 h). Works offline; each code works once; 5 wrong codes means a minute's wait.
- Clock guard: in Schedule mode, if "automatic date and time" is switched off the phone is treated
  as blocked, so changing the clock doesn't open the apps.
- Master password: created on the phone, stored only there as a PBKDF2 hash, works offline. Needed
  for settings, pause, Emergency off, and to reach the settings pages that could switch the app off.
- Remove: Parent settings → "Remove from this phone" (master password) stops blocking, releases the
  uninstall lock and opens Android's uninstall prompt.
- Uninstall lock: device admin (no admin powers used). Android refuses to uninstall while it is on.

## Control file format

```
MODE: SCHEDULE          # or BLOCK (always) or ALLOW (never)
HOURS: 15:00-21:00      # 24-hour; used in SCHEDULE mode

DEVICE: riya            # overrides for the phone whose device name is "riya"
MODE: BLOCK
```

## GitHub setup

1. Create a **public** repo (e.g. `family`), add `pages/control.txt` and `pages/admin.html` at its
   root, enable Pages (Settings → Pages → Deploy from branch → `main`).
2. Phones use `https://USER.github.io/family/control.txt`.
3. Admin: open `https://USER.github.io/family/admin.html`, fill Connection. Token: fine-grained,
   only that repo, **Contents: Read and write**.
4. Optional check-ins: create a **private** repo (e.g. `family-status`). Phone token: fine-grained,
   only that repo, **Issues: Read and write**. Give the admin token **Issues: Read** on it too.

## Limits (be honest with yourself)

A normal app cannot be made impossible to remove. Safe mode or a factory reset gets around it,
and some phone brands kill background services unless battery optimisation is off. Check-ins make
this visible (a phone that stops reporting, or reports protection OFF). For a truly locked phone,
Android requires "device owner" provisioning on a freshly reset device.
