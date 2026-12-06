package com.avinash.bandpilot;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

/** Test history and band choices, kept on the phone. */
public final class Store {
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("bandpilot", Context.MODE_PRIVATE); }

    static void addResult(Context c, Cell cell, SpeedTest.Result r, String profile) {
        try {
            JSONArray a = new JSONArray(sp(c).getString("history", "[]"));
            JSONObject o = new JSONObject().put("t", System.currentTimeMillis()).put("band", cell.bandName()).put("key", cell.bandKey()).put("rat", cell.rat + (cell.nrState.isEmpty() ? "" : " " + cell.nrState))
                .put("rsrp", cell.rsrp).put("snr", cell.snr).put("down", r.downMbps).put("up", r.upMbps).put("ping", r.pingMs).put("jit", r.jitterMs).put("profile", profile == null ? "" : profile);
            JSONArray b = new JSONArray(); b.put(o); for (int i = 0; i < Math.min(a.length(), 49); i++) b.put(a.get(i));
            sp(c).edit().putString("history", b.toString()).apply();
        } catch (Exception ignored) { }
    }

    static List<JSONObject> history(Context c) {
        List<JSONObject> l = new ArrayList<>();
        try { JSONArray a = new JSONArray(sp(c).getString("history", "[]")); for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i)); } catch (Exception ignored) { }
        return l;
    }

    static void clearHistory(Context c) { sp(c).edit().putString("history", "[]").apply(); }

    /** Per band: tests, average and best download, average upload and ping, average signal. Best first. */
    public static final class BandStat { String key, name; int n; double down, best, up, ping; int rsrp; long last; }
    static List<BandStat> stats(Context c) {
        Map<String, BandStat> m = new LinkedHashMap<>();
        for (JSONObject o : history(c)) {
            if (o.optDouble("down", -1) < 0) continue;
            String k = o.optString("key", o.optString("band"));
            BandStat s = m.get(k); if (s == null) { s = new BandStat(); s.key = k; s.name = o.optString("band"); m.put(k, s); }
            s.n++; s.down += o.optDouble("down"); s.best = Math.max(s.best, o.optDouble("down")); s.up += Math.max(0, o.optDouble("up")); s.ping += Math.max(0, o.optDouble("ping"));
            int r = o.optInt("rsrp", Integer.MAX_VALUE); if (r != Integer.MAX_VALUE) s.rsrp += r; s.last = Math.max(s.last, o.optLong("t"));
        }
        List<BandStat> l = new ArrayList<>(m.values());
        for (BandStat s : l) { s.down /= s.n; s.up /= s.n; s.ping /= s.n; s.rsrp /= s.n; }
        l.sort((a, b) -> Double.compare(b.down, a.down));
        return l;
    }

    static String when(long t) { return new SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new Date(t)); }

    /** Bands the user wants OFF, per tab ("LTE" or "NR"). */
    static Set<Integer> disabled(Context c, String tab) {
        Set<Integer> s = new TreeSet<>(); for (String x : sp(c).getStringSet("off_" + tab, Collections.emptySet())) try { s.add(Integer.parseInt(x)); } catch (Exception ignored) { }
        return s;
    }
    static void setDisabled(Context c, String tab, Set<Integer> bands) {
        Set<String> s = new HashSet<>(); for (int b : bands) s.add(String.valueOf(b)); sp(c).edit().putStringSet("off_" + tab, s).apply();
    }

    /** Bands Motorola's screen actually lists (learned on the first run), per tab. */
    static List<Integer> known(Context c, String tab, int[] fallback) {
        String v = sp(c).getString("known_" + tab, "");
        List<Integer> l = new ArrayList<>(); for (String x : v.split(",")) try { if (!x.isEmpty()) l.add(Integer.parseInt(x)); } catch (Exception ignored) { }
        if (l.isEmpty()) for (int b : fallback) l.add(b);
        return l;
    }
    static void setKnown(Context c, String tab, Collection<Integer> bands) {
        StringBuilder b = new StringBuilder(); for (int x : new TreeSet<>(bands)) { if (b.length() > 0) b.append(','); b.append(x); }
        sp(c).edit().putString("known_" + tab, b.toString()).apply();
    }

    /** What was last applied to the phone (so the app can show "3 changes" and undo). */
    static Set<Integer> applied(Context c, String tab) { Set<Integer> s = new TreeSet<>(); for (String x : sp(c).getStringSet("applied_" + tab, Collections.emptySet())) try { s.add(Integer.parseInt(x)); } catch (Exception ignored) { } return s; }
    static void setApplied(Context c, String tab, Set<Integer> bands) { Set<String> s = new HashSet<>(); for (int b : bands) s.add(String.valueOf(b)); sp(c).edit().putStringSet("applied_" + tab, s).apply(); }

    /** Saved profiles: name -> "lteOff|nrOff" (comma lists). */
    static Map<String, String> profiles(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        try { JSONObject o = new JSONObject(sp(c).getString("profiles", "{}")); Iterator<String> it = o.keys(); while (it.hasNext()) { String k = it.next(); m.put(k, o.getString(k)); } } catch (Exception ignored) { }
        return m;
    }
    static void saveProfile(Context c, String name, String value) { try { JSONObject o = new JSONObject(sp(c).getString("profiles", "{}")); if (value == null) o.remove(name); else o.put(name, value); sp(c).edit().putString("profiles", o.toString()).apply(); } catch (Exception ignored) { } }

    /** Mobile data used by tests this calendar month, in bytes. */
    static long dataThisMonth(Context c) { String m = new SimpleDateFormat("yyyyMM", Locale.US).format(new Date()); return m.equals(sp(c).getString("data_month", "")) ? sp(c).getLong("data_bytes", 0) : 0; }
    static void addData(Context c, long bytes) { long now = dataThisMonth(c) + bytes; sp(c).edit().putString("data_month", new SimpleDateFormat("yyyyMM", Locale.US).format(new Date())).putLong("data_bytes", now).apply(); }

    static String get(Context c, String k) { return sp(c).getString(k, ""); }
    static void put(Context c, String k, String v) { sp(c).edit().putString(k, v).apply(); }
}
