# Mast — root cellular lab (Lava T81N tablet)

Root-only LTE tool for a MediaTek MT6761 tablet (Android 10, Magisk). Live serving cell, pin a band, lock to a cell, and **Find fastest** (sweeps bands, speed-tests each, keeps the winner only if ≥15% faster than auto). Core design by Fable.

## How it talks to the modem
- `MastHelper.java` runs as root via `su -c app_process` (never in the app process). It starts MediaTek's `atcid-daemon-u` and talks AT over the `adb_atci_socket` LocalSocket, so rild's channels are never touched. `stop atcid-daemon-u` when done.
- Whitelist only: `AT+EPBSE` (LTE band mask), `AT+EMMCHLCK` (cell lock `=1,7,0,<earfcn>,<pci>` / `=0`), and read-only queries. No RF/NV/CFUN commands.
- Band mask: `AT+EPBSE=<gsm>,<umts>,<lte1-32>,<lte33-64>,...` decimal; band n = bit n-1 (n-33 for the 2nd word). Tablet baseline: `154,155,134809823,480,0,0,0,0,0,0` = B1 2 3 4 5 7 8 12 17 20 28 38 39 40 41.
- Radio restart: `ITelephony.setRadioPower(false/true)` from the root helper (cellular only, Wi-Fi untouched). Airplane mode is only a fallback.
- This modem takes ~60–70 s to register after a change (looks for the home circle first), so waits are 100 s.

## Safety
- `ChangeGuard`: pending marker → helper dead-man (`ARM`) → write → read back → register → HTTP 204 over mobile data → confirm, else revert to the **last confirmed** setting.
- Baseline is write-once (`/data/adb/mast/baseline` + prefs). Boot script `/data/adb/service.d/mast.sh` always releases a cell lock and restores an unconfirmed band change.
- Restore everything: top-bar icon, Quick Settings tile (`RestoreTile`), or `su -c "start atcid-daemon-u; CLASSPATH=$(pm path com.avinash.mast|cut -d: -f2) app_process / com.avinash.mast.MastHelper restore"`.

## Build / install
```
JAVA_HOME=~/devtools/jdk ANDROID_HOME=~/devtools/android-sdk ~/devtools/gradle-8.14.3/bin/gradle --offline assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Grant root once (Magisk prompt, or `magisk --sqlite "INSERT OR REPLACE INTO policies (uid,policy,until,logging,notification) VALUES(<uid>,2,0,1,0)"`).

## Known
- Android 10's `requestCellInfoUpdate` crashes the app when the radio is off; on API 29 `allCellInfo` is used instead.
- The modem gives Android only the serving cell (no neighbours).
- MediaTek reports SINR in tenths of a dB.
