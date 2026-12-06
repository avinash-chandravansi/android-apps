package com.avinash.mast;

import android.content.Context;
import android.net.*;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Speed test over MOBILE DATA only (even with Wi-Fi on), against Cloudflare's public speed test. */
public final class SpeedTest {
    interface Progress { void update(String phase, double mbps); }
    public static final class Result { double pingMs = -1, jitterMs = -1, downMbps = -1, upMbps = -1; long bytes; String error; }
    static volatile boolean stop;

    /** Ask Android for the cellular network (keeps Wi-Fi as default for everything else). */
    static Network cellular(Context c, long timeoutMs) throws Exception {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        final Network[] got = {null}; CountDownLatch done = new CountDownLatch(1);
        ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { got[0] = n; done.countDown(); }
        };
        cm.requestNetwork(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb);
        done.await(timeoutMs, TimeUnit.MILLISECONDS);
        if (got[0] == null) { try { cm.unregisterNetworkCallback(cb); } catch (Exception ignored) { } throw new Exception("No mobile data connection"); }
        holdCallback = cb;   // keep the cellular network up while testing
        return got[0];
    }
    private static ConnectivityManager.NetworkCallback holdCallback;
    static void release(Context c) { if (holdCallback != null) try { c.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(holdCallback); } catch (Exception ignored) { } holdCallback = null; }

    static Result run(Context c, Progress p) { return run(c, p, 8000, 6000, 12); }

    /** Sweeps use a short run: fewer pings, shorter transfers. */
    static Result run(Context c, Progress p, int downMs, int upMs, int pings) {
        Result r = new Result();
        try {
            Network n = cellular(c, 15000);
            p.update("Ping", 0);
            List<Double> t = new ArrayList<>();
            for (int i = 0; i < pings; i++) {
                long s = System.nanoTime();
                try (Socket so = n.getSocketFactory().createSocket()) { so.connect(new InetSocketAddress("speed.cloudflare.com", 443), 3000); t.add((System.nanoTime() - s) / 1e6); } catch (Exception ignored) { }
            }
            if (!t.isEmpty()) {
                List<Double> sorted = new ArrayList<>(t); Collections.sort(sorted); r.pingMs = sorted.get(sorted.size() / 2);
                double j = 0; for (int i = 1; i < t.size(); i++) j += Math.abs(t.get(i) - t.get(i - 1)); r.jitterMs = t.size() > 1 ? j / (t.size() - 1) : 0;
            }
            stop = false; used = 0;
            r.downMbps = transfer(n, true, downMs, p);
            if (!stop && upMs > 0) r.upMbps = transfer(n, false, upMs, p);
            r.bytes = used;
            if (stop) r.error = "Stopped";
        } catch (Exception e) { r.error = e.getMessage(); }
        finally { release(c); }
        return r;
    }

    private static volatile long used;
    /** 4 parallel streams; the first 1.5 s are ignored (TCP ramp-up). */
    private static double transfer(Network n, boolean down, long ms, Progress p) throws InterruptedException {
        AtomicLong bytes = new AtomicLong(); long start = System.currentTimeMillis(), end = start + ms;
        List<Thread> th = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Thread x = new Thread(() -> {
                byte[] buf = new byte[64 * 1024];
                while (System.currentTimeMillis() < end && !stop) {
                    HttpURLConnection h = null;
                    try {
                        h = (HttpURLConnection) n.openConnection(new URL(down ? "https://speed.cloudflare.com/__down?bytes=50000000" : "https://speed.cloudflare.com/__up"));
                        h.setConnectTimeout(5000); h.setReadTimeout(5000);
                        if (down) { try (InputStream in = h.getInputStream()) { int k; while ((k = in.read(buf)) > 0 && System.currentTimeMillis() < end) bytes.addAndGet(k); } }
                        else { h.setDoOutput(true); h.setFixedLengthStreamingMode(20_000_000); h.setRequestMethod("POST");
                               try (OutputStream out = h.getOutputStream()) { int sent = 0; while (sent < 20_000_000 && System.currentTimeMillis() < end) { out.write(buf); sent += buf.length; bytes.addAndGet(buf.length); } } catch (Exception ignored) { }
                               try { h.getResponseCode(); } catch (Exception ignored) { } }
                    } catch (Exception e) { try { Thread.sleep(300); } catch (InterruptedException ie) { return; } }
                    finally { if (h != null) h.disconnect(); }
                }
            }); x.start(); th.add(x);
        }
        long warm = start + 1500, warmBytes = 0;
        while (System.currentTimeMillis() < end && !stop) {
            Thread.sleep(200); long now = System.currentTimeMillis();
            if (now >= warm && warmBytes == 0) { warmBytes = Math.max(1, bytes.get()); }
            if (now > warm) p.update(down ? "Download" : "Upload", (bytes.get() - warmBytes) * 8 / 1e6 / ((now - warm) / 1000.0));
        }
        for (Thread x : th) x.join(1500);
        used += bytes.get();
        double secs = (end - warm) / 1000.0;
        return Math.max(0, (bytes.get() - warmBytes) * 8 / 1e6 / secs);
    }
}
