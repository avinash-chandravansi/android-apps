#!/system/bin/sh
# Lava T81N, run by Magisk after every boot.
# Blocks Lava's tracker server (IMEI + GPS over plain HTTP), even if the tracker app is ever restored.
# (The brightness loop is fixed by the "rampfix" Magisk module, so statsd no longer needs stopping.)
mount -o bind /data/adb/tabletfix/hosts /system/etc/hosts 2>/dev/null
log -t tabletfix "tracker host blocked"
# Low-RAM tuning: lean on compressed memory (zram, lz4, ~1 GB) before killing apps, and read ahead a bit more from storage.
echo 100 > /proc/sys/vm/swappiness
for f in /sys/block/dm-*/queue/read_ahead_kb; do echo 512 > "$f"; done
