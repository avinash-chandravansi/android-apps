#!/bin/sh
# Undo the Lava T81N clean-up (Dec 2026). Usage: tablet/restore.sh [adb serial or ip:5555]
A=$HOME/platform-tools/adb
S=${1:?usage: restore.sh <adb serial or ip:5555>}
for p in com.google.android.googlequicksearchbox com.google.android.apps.wellbeing com.android.protips com.android.fmradio com.android.soundrecorder com.android.musicfx com.google.android.tag com.sales.tracker com.verizon.remoteSimlock com.wapi.wapicertmanager com.android.traceur com.android.bookmarkprovider com.jlink.mmi com.jlink.phone com.android.managedprovisioning; do
  $A -s "$S" shell pm enable --user 0 $p
done
# The Lava tracker was also removed for the user; this brings it back:  $A -s "$S" shell cmd package install-existing com.sales.tracker
$A -s "$S" shell settings put global window_animation_scale 1
$A -s "$S" shell settings put global transition_animation_scale 1
$A -s "$S" shell settings put global animator_duration_scale 1
# Root-side fixes (delete to undo):
#   /data/adb/modules/rampfix                 brightness-loop fix (patched services.jar; stock copy in tablet/fix/stock-framework/)
#        quick undo:  $A -s "$S" shell su -c 'touch /data/adb/modules/rampfix/remove'  then reboot
#   /data/adb/service.d/tabletfix.sh + /data/adb/tabletfix/hosts   tracker block, swappiness 100, read-ahead 512
# Background restrictions on Google video/photo/chat apps:  cmd appops set <pkg> RUN_ANY_IN_BACKGROUND allow
# Original boot and vbmeta images: tablet/stock/ (flash these back with fastboot BEFORE ever relocking the bootloader).
