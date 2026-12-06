package com.avinash.mast;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import java.io.*;
import java.util.regex.Pattern;

/**
 * Root side of Mast. Started with `su -c app_process ... MastHelper` and never runs inside the app.
 * Talks to MediaTek's atcid daemon (its own modem channel, so rild is never disturbed).
 *
 * Session mode (default), one command per stdin line, one reply line on stdout:
 *   AT <command>              -> OK <reply lines joined by " | ">   or ERR <reason>
 *   ARM <seconds> <cmd;cmd>   -> dead-man: if not disarmed in time (or the app dies), run these commands
 *   DISARM                    -> cancel it
 *   RADIO                     -> airplane mode on, 3 s, off (makes the modem re-pick a cell)
 *   QUIT
 * One-shot mode: `MastHelper restore` (unlock + baseline bands + radio cycle), used by the boot script and the tile.
 */
public class MastHelper {
    static final String DIR = "/data/adb/mast";
    // Only these ever reach the modem: band mask, cell lock, and read-only queries. No RF, NV or CFUN commands.
    static final Pattern ALLOWED = Pattern.compile(
        "AT\\+(EPBSE(\\?|=\\?|=[0-9]+(,[0-9]+){3,12})|EMMCHLCK(\\?|=\\?|=0|=1,7,0,[0-9]{1,5},[0-9]{1,3})|ERAT(\\?|=\\?)|ECASW\\?|CESQ|COPS\\?)");

    static LocalSocket sock; static BufferedReader in; static OutputStream out;
    static volatile long armedUntil = 0; static volatile String[] armedCmds = null;

    public static void main(String[] a) {
        try {
            if (a.length > 0 && a[0].equals("restore")) { System.out.println(restore()); System.exit(0); }
            if (a.length > 0 && a[0].equals("once")) { for (int i = 1; i < a.length; i++) { if (a[i].equals("RADIO")) { radioCycle(); System.out.println("OK radio"); } else System.out.println(at(a[i])); } System.exit(0); }
            session();
        } catch (Throwable t) { System.out.println("ERR " + t); }
        System.exit(0);
    }

    static void session() throws Exception {
        if (new File(DIR + "/airplane").exists()) airplaneOff();      // left on by a previous crash
        Thread dog = new Thread(() -> {
            while (true) {
                try { Thread.sleep(500); } catch (InterruptedException e) { return; }
                if (armedCmds != null && System.currentTimeMillis() > armedUntil) { fire("timeout"); }
            }
        });
        dog.setDaemon(true); dog.start();
        BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in));
        System.out.println("OK ready"); System.out.flush();
        String line;
        while ((line = stdin.readLine()) != null) {
            line = line.trim(); String reply;
            if (line.equals("QUIT")) break;
            else if (line.startsWith("AT ")) reply = at(line.substring(3).trim());
            else if (line.startsWith("ARM ")) {
                String[] p = line.split(" ", 3);
                armedCmds = p.length > 2 ? p[2].split(";") : new String[0];
                armedUntil = System.currentTimeMillis() + Long.parseLong(p[1]) * 1000;
                reply = "OK armed";
            }
            else if (line.equals("DISARM")) { armedCmds = null; reply = "OK disarmed"; }
            else if (line.equals("RADIO")) { radioCycle(); reply = "OK radio"; }
            else reply = "ERR unknown";
            System.out.println(reply); System.out.flush();
        }
        if (armedCmds != null) fire("app closed");      // the app died mid-change: put things back
        close();
    }

    static synchronized void fire(String why) {
        String[] c = armedCmds; armedCmds = null; if (c == null) return;
        for (String x : c) if (!x.isEmpty()) at(x);
        radioCycle();
        new File(DIR + "/pending").delete();
        log("dead-man fired (" + why + ")");
    }

    /** Right after airplane mode the modem answers "No Modem" for a few seconds: wait it out. */
    static synchronized String at(String cmd) {
        String r = at1(cmd);
        for (int i = 0; i < 10 && r.contains("No Modem"); i++) { try { Thread.sleep(1500); } catch (InterruptedException ignored) { } r = at1(cmd); }
        return r;
    }

    /** Sends one whitelisted AT command; reconnects once if the socket dropped. */
    static synchronized String at1(String cmd) {
        if (!ALLOWED.matcher(cmd).matches()) return "ERR refused " + cmd;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (sock == null) connect();
                while (in.ready()) in.readLine();          // drop anything unsolicited
                out.write((cmd + "\r").getBytes()); out.flush();
                StringBuilder sb = new StringBuilder(); long end = System.currentTimeMillis() + 6000;
                while (System.currentTimeMillis() < end) {
                    String l = in.readLine(); if (l == null) throw new IOException("closed");
                    l = l.trim(); if (l.isEmpty() || l.equals(cmd)) continue;
                    if (l.equals("OK")) return "OK " + sb;
                    if (l.contains("ERROR")) return "ERR " + l;
                    if (sb.length() > 0) sb.append(" | "); sb.append(l);
                }
                return "ERR timeout";
            } catch (IOException e) { close(); }
        }
        return "ERR modem link";
    }

    static void connect() throws IOException {
        long until = System.currentTimeMillis() + 5000;
        while (true) {
            try {
                sock = new LocalSocket();
                sock.connect(new LocalSocketAddress("adb_atci_socket", LocalSocketAddress.Namespace.RESERVED));
                sock.setSoTimeout(6000);
                in = new BufferedReader(new InputStreamReader(sock.getInputStream())); out = sock.getOutputStream();
                return;
            } catch (IOException e) {
                close(); if (System.currentTimeMillis() > until) throw e;
                try { Thread.sleep(200); } catch (InterruptedException ignored) { }
            }
        }
    }
    static void close() { try { if (sock != null) sock.close(); } catch (Exception ignored) { } sock = null; }

    /**
     * Restarts only the cellular radio (Wi-Fi untouched): ITelephony.setRadioPower through the phone service.
     * Root (uid 0) passes the MODIFY_PHONE_STATE check. Falls back to airplane mode only if that call fails.
     */
    static void radioCycle() {
        if (setRadio(false)) {
            try { Thread.sleep(2500); } catch (InterruptedException ignored) { }
            if (!setRadio(true)) { try { Thread.sleep(1000); } catch (InterruptedException ignored) { } setRadio(true); }
            log("radio cycled (cellular only)");
            return;
        }
        log("setRadioPower failed, using airplane mode");
        touch(DIR + "/airplane");
        sh("cmd connectivity airplane-mode enable"); try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
        airplaneOff();
    }
    static boolean setRadio(boolean on) {
        try {
            Object b = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "phone");
            Object tel = Class.forName("com.android.internal.telephony.ITelephony$Stub").getMethod("asInterface", android.os.IBinder.class).invoke(null, b);
            Object r = tel.getClass().getMethod("setRadioPower", boolean.class).invoke(tel, on);
            return !(r instanceof Boolean) || (Boolean) r;
        } catch (Throwable t) { log("setRadio(" + on + "): " + t); return false; }
    }
    static void airplaneOff() {
        for (int i = 0; i < 4; i++) {
            sh("cmd connectivity airplane-mode disable");
            try { Thread.sleep(700); } catch (InterruptedException ignored) { }
            if (out("settings get global airplane_mode_on").trim().equals("0")) break;
        }
        new File(DIR + "/airplane").delete();
    }
    static void touch(String f) { try { new FileWriter(f).close(); } catch (IOException ignored) { } }
    static String out(String c) { try { Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", c}); String r = new BufferedReader(new InputStreamReader(p.getInputStream())).readLine(); p.waitFor(); return r == null ? "" : r; } catch (Exception e) { return ""; } }

    /** Unlock, back to the tablet's original bands, re-register. Works without the app. */
    static String restore() {
        String r1 = at("AT+EMMCHLCK=0");
        String base = read(DIR + "/baseline");
        String r2 = base.isEmpty() ? "no baseline" : at("AT+EPBSE=" + base);
        radioCycle();
        new File(DIR + "/pending").delete(); new File(DIR + "/pinned").delete();
        log("restore: " + r1 + " / " + r2);
        return (r1.startsWith("OK") && r2.startsWith("OK")) ? "OK restored" : "ERR " + r1 + " / " + r2;
    }

    static String read(String f) { try (BufferedReader r = new BufferedReader(new FileReader(f))) { String l = r.readLine(); return l == null ? "" : l.trim(); } catch (IOException e) { return ""; } }
    static void sh(String c) { try { Runtime.getRuntime().exec(new String[]{"sh", "-c", c}).waitFor(); } catch (Exception ignored) { } }
    static void log(String s) { try (FileWriter w = new FileWriter(DIR + "/helper.log", true)) { w.write(new java.util.Date() + " " + s + "\n"); } catch (IOException ignored) { } }
}
