package com.avinash.wifiadb;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: wireless adb on or off, with the address as the subtitle. */
public class AdbTile extends TileService {
    @Override public void onStartListening() { update(); }
    @Override public void onClick() {
        boolean on = !Adb.isOn();
        new Thread(() -> { Adb.set(on, Adb.onAtBoot()); update(); }).start();
    }
    private void update() {
        Tile t = getQsTile(); if (t == null) return;
        boolean on = Adb.isOn(); String ip = Adb.ip();
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Wireless ADB");
        if (android.os.Build.VERSION.SDK_INT >= 29) t.setSubtitle(on ? (ip == null ? "No Wi-Fi" : ip) : "Off");
        t.updateTile();
    }
}
