package com.avinash.wifiadb;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/** Turns adb over Wi-Fi on and off with root (Android 10 has no built-in wireless debugging). */
final class Adb {
    static final int PORT = 5555;

    /** Runs a command as root; returns its output, or null if root was refused. */
    static String su(String cmd) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String l; while ((l = r.readLine()) != null) out.append(l).append('\n');
            }
            return p.waitFor() == 0 ? out.toString().trim() : null;
        } catch (Exception e) { return null; }
    }

    static String prop(String name) {
        try {
            Process p = new ProcessBuilder("getprop", name).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) { String l = r.readLine(); return l == null ? "" : l.trim(); }
        } catch (Exception e) { return ""; }
    }

    static boolean isOn() { return String.valueOf(PORT).equals(prop("service.adb.tcp.port")); }
    static boolean onAtBoot() { return String.valueOf(PORT).equals(prop("persist.adb.tcp.port")); }

    /** On: adbd also listens on port 5555. Off: USB only. adbd restarts, so a USB session drops for a second. */
    static boolean set(boolean on, boolean keepAfterRestart) {
        String port = on ? String.valueOf(PORT) : "-1";
        String persist = on && keepAfterRestart ? String.valueOf(PORT) : "\"\"";
        return su("setprop service.adb.tcp.port " + port + "; setprop persist.adb.tcp.port " + persist + "; stop adbd; start adbd") != null;
    }

    /** This tablet's Wi-Fi address, or null when not on Wi-Fi. */
    static String ip() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || !n.getName().startsWith("wlan")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address) return a.getHostAddress();
            }
        } catch (Exception ignored) { }
        return null;
    }
}
