# Tommy Signal — band switching for the Moto Edge 60 Pro (no root, no Shizuku)

Switches LTE / NR bands the way you would by hand in Motorola's hidden **5G/LTE Debugging Information** menu (`*#*#4636#*#*`), then speed-tests mobile data.

- `BandAssistant.java` is an accessibility service the app enables only while it works (needs a one-time `adb shell pm grant com.avinash.bandpilot android.permission.WRITE_SECURE_SETTINGS`). It opens `GoogleDialtactsActivity`, types the code, picks the Personal profile, opens More options → LTE/NR options → Enable/Disable LTE / NR SA / NR NSA band, ticks boxes and presses UPDATE (or CANCEL if nothing changed).
- A black overlay hides Motorola's screens and blocks stray taps (it has its own Cancel). If the menu gets closed it stops cleanly; a heartbeat makes the 110 s limit always fire; a leftover band dialog is cancelled first.
- Only bands ticked on the first run are ever managed; B8 always stays on.
- UI: Compose (`Screens.kt`), Signal / Bands / History, full-screen apply flow with Keep/Undo. Live 5G NSA state comes from `TelephonyDisplayInfo` (Airtel only attaches n78 while data flows).
- Speed test: cellular-bound (`requestNetwork TRANSPORT_CELLULAR`) against Cloudflare, so it works on Wi-Fi.

Build like `mast/README.md`.
