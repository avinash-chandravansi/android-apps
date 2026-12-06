# Lava T81N tablet tools

- `wifiadb/` — Wireless ADB app (QS tile; toggles adb over TCP 5555 with root).
- `tabletfix.sh` — Magisk `service.d` script: bind-mounts `hosts` (blocks the Lava sales tracker), swappiness 100, dm read-ahead 512.
- `restore.sh` — how to undo the debloat and root-side fixes.
- Brightness-loop fix: Magisk module `rampfix` with a patched `services.jar` (DisplayPowerController RampAnimator mFirstTime never cleared; dex patch at 0x3c6964). Firmware backups and the stock `services.jar` are kept locally, not in git.
- Band / cell tool for this tablet: see `../mast`.
