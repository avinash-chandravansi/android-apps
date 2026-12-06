package com.avinash.bandpilot;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.FileWriter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies a band profile by tapping through Motorola's own screen:
 * Testing page -> "5G/LTE Debugging Information" -> menu -> LTE options / NR options -> tick bands -> OK.
 * It acts only while a job is queued, logs what it sees (files/assist.log) and switches itself off when done.
 */
public class BandAssistant extends AccessibilityService {
    private static final Pattern BAND = Pattern.compile("(?i)^\\s*(?:band\\s*|b|n|lte\\s*b|nr\\s*n)?(\\d{1,3})\\b");
    private static final String[] OK = {"ok", "apply", "set", "save", "confirm", "done", "yes"};
    private final Handler h = new Handler(Looper.getMainLooper());
    private String step = "idle";
    /** Each dialog to visit: overflow-menu item, then sub-item, then which band set it holds. */
    private final Deque<String[]> tabs = new ArrayDeque<>();
    private boolean anyChange;
    private Set<Integer> offLte = new HashSet<>(), offNr = new HashSet<>();
    private long started;

    static void queue(Context c, Set<Integer> lte, Set<Integer> nr) {
        Store.put(c, "job", join(lte) + "|" + join(nr));
    }
    private static String join(Set<Integer> s) { StringBuilder b = new StringBuilder(); for (int x : s) { if (b.length() > 0) b.append(','); b.append(x); } return b.toString(); }
    private static Set<Integer> parse(String s) { Set<Integer> r = new HashSet<>(); for (String x : s.split(",")) try { if (!x.isEmpty()) r.add(Integer.parseInt(x)); } catch (Exception ignored) { } return r; }

    @Override protected void onServiceConnected() {
        String job = Store.get(this, "job");
        if (job.isEmpty()) { finish(null); return; }
        String[] p = (job + "|").split("\\|", -1); offLte = parse(p[0]); offNr = parse(p[1]);
        tabs.clear();
        tabs.add(new String[]{"LTE options:", "Enable/Disable LTE band", "LTE"});
        tabs.add(new String[]{"NR options:", "Enable/Disable NR SA band", "NR"});
        tabs.add(new String[]{"NR options:", "Enable/Disable NR NSA band", "NSA"});   // NSA has its own, shorter band list
        anyChange = false;
        step = "dialer"; started = System.currentTimeMillis();
        log("job lte-off=" + offLte + " nr-off=" + offNr);
        showCover();
        h.postDelayed(this::drive, 800);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { if (!"idle".equals(step)) { h.removeCallbacks(drive); h.postDelayed(drive, 450); } }
    @Override public void onInterrupt() { }
    private final Runnable drive = this::drive;

    private void drive() {
        if ("idle".equals(step)) return;
        if (System.currentTimeMillis() - started > 110000) { finish("timed out at step " + step); return; }
        h.removeCallbacks(drive); h.postDelayed(drive, 1200);   // heartbeat: a static screen sends no events
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null && root.getPackageName().toString().equals(getPackageName())) {
            root = null; try { for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) { if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue; AccessibilityNodeInfo r = w.getRoot(); if (r != null && !getPackageName().contentEquals(r.getPackageName())) { root = r; break; } } } catch (Exception ignored) { }
        }
        // Motorola's menus are pop-up windows that are not always the "active" one: look in the topmost window that has content.
        if ("menu".equals(step) || "submenu".equals(step)) {
            try { for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) { AccessibilityNodeInfo r = w.getRoot(); if (r != null && !r.findAccessibilityNodeInfosByText(tabs.isEmpty() ? "" : ("menu".equals(step) ? tabs.peekFirst()[0] : tabs.peekFirst()[1])).isEmpty()) { root = r; break; } } } catch (Exception ignored) { }
        }
        if (root == null) { h.postDelayed(drive, 500); return; }
        dump(root);
        coverText();
        String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
        if (pkg.contains("launcher") && !step.equals("dialer")) { finish(anyChange ? "interrupted-partial" : "interrupted"); return; }
        // Phones with a Work profile ask which profile opens Motorola's screen: always the personal one.
        if (!root.findAccessibilityNodeInfosByText("Choose profile").isEmpty()) { if (clickDesc(root, "Personal") || clickExact(root, "Personal")) step = "debug"; return; }
        // Wherever the code lands (Testing page, or straight back on the debug screen), carry on from there.
        if (pkg.equals("com.motorola.hiddenmenuapp") && (step.equals("dialer") || step.equals("testing"))) step = "debug";
        switch (step) {
            case "dialer": {
                if (!pkg.equals("com.google.android.dialer")) break;
                boolean ok = true;
                for (char ch : "*#*#4636#*#*".toCharArray()) { ok &= pressKey(root, ch); }
                log("typed code: " + ok);
                step = "testing";
                break;
            }
            case "testing":
                if (click(root, "5G/LTE Debugging")) { step = "debug"; break; }
                AccessibilityNodeInfo list = scrollable(root); if (list != null && pkg.equals("com.android.settings")) list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                break;
            case "debug":
                if (tabs.isEmpty()) { done(); return; }
                if (!root.findAccessibilityNodeInfosByText("UPDATE").isEmpty() && clickExact(root, "CANCEL")) { log("closed a leftover band dialog"); break; }
                if (clickDesc(root, "More options")) step = "menu";
                break;
            case "menu":
                if (click(root, tabs.peekFirst()[0])) step = "submenu";
                break;
            case "submenu":
                if (click(root, tabs.peekFirst()[1])) step = "dialog";
                break;
            case "dialog": {
                String[] t = tabs.peekFirst();
                if (root.findAccessibilityNodeInfosByText("UPDATE").isEmpty()) break;          // dialog not drawn yet
                Set<Integer> off = "LTE".equals(t[2]) ? offLte : offNr;
                Set<Integer> managed = new HashSet<>(Store.known(this, t[2], new int[0]));
                List<Integer> on = new ArrayList<>(), all = new ArrayList<>();
                scan(root, on, all);
                if (all.isEmpty()) break;
                // First run: the bands ticked now are this phone's normal set. Only those are ever switched on or off.
                if (managed.isEmpty() || Store.get(this, "baseline_" + t[2]).isEmpty()) { managed.addAll(on); managed.addAll(off); Store.setKnown(this, t[2], managed); Store.put(this, "baseline_" + t[2], on.toString()); }
                int changed = apply(root, managed, off);
                log(t[1] + ": ticked " + on + ", managing " + managed + ", off " + off + ", changed " + changed);
                if (changed > 0) { anyChange = true; clickExact(root, "UPDATE"); } else clickExact(root, "CANCEL");
                tabs.pollFirst();
                step = "debug";
                break;
            }
        }
    }

    /** Reads the band grid: which numbers are listed and which are ticked. */
    private void scan(AccessibilityNodeInfo n, List<Integer> on, List<Integer> all) {
        if (n == null) return;
        if (n.isCheckable() && n.getText() != null && n.getText().toString().trim().matches("\\d{1,3}")) {
            int b = Integer.parseInt(n.getText().toString().trim()); all.add(b); if (n.isChecked()) on.add(b);
        }
        for (int i = 0; i < n.getChildCount(); i++) scan(n.getChild(i), on, all);
    }
    /** Ticks managed bands that should be on, unticks the ones in `off`; leaves every other band as it is. */
    private int apply(AccessibilityNodeInfo n, Set<Integer> managed, Set<Integer> off) {
        if (n == null) return 0;
        int c = 0;
        if (n.isCheckable() && n.getText() != null && n.getText().toString().trim().matches("\\d{1,3}")) {
            int b = Integer.parseInt(n.getText().toString().trim());
            if (managed.contains(b)) { boolean want = !off.contains(b); if (n.isChecked() != want && tap(n)) c++; }
        }
        for (int i = 0; i < n.getChildCount(); i++) c += apply(n.getChild(i), managed, off);
        return c;
    }

    private void done() { finish(null); }

    // ---- a black cover with progress, drawn over Motorola's screens while the assistant works ----
    // It does not take touches or focus, so the assistant's node actions still reach the screens underneath.
    private android.widget.LinearLayout cover; private android.widget.TextView coverStep;
    private void showCover() {
        try {
            float d = getResources().getDisplayMetrics().density;
            cover = new android.widget.LinearLayout(this); cover.setOrientation(android.widget.LinearLayout.VERTICAL); cover.setGravity(android.view.Gravity.CENTER);
            cover.setBackgroundColor(0xFF000000);
            android.widget.ProgressBar pb = new android.widget.ProgressBar(this); pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFF6BE3A6));
            android.widget.TextView t = new android.widget.TextView(this); t.setText("Switching bands"); t.setTextColor(0xFFF2F5F3); t.setTextSize(24); t.setPadding(0, (int) (24 * d), 0, (int) (6 * d));
            coverStep = new android.widget.TextView(this); coverStep.setTextColor(0xFF9AA5A0); coverStep.setTextSize(15);
            android.widget.TextView hint = new android.widget.TextView(this); hint.setText("Taps are blocked while this runs"); hint.setTextColor(0xFF5C6661); hint.setTextSize(13); hint.setPadding(0, (int) (28 * d), 0, 0);
            android.graphics.Typeface f = null; try { f = getResources().getFont(R.font.outfit); } catch (Exception ignored) { }
            for (android.widget.TextView v : new android.widget.TextView[]{t, coverStep, hint}) { v.setGravity(android.view.Gravity.CENTER); v.setTextAlignment(android.view.View.TEXT_ALIGNMENT_CENTER); if (f != null) v.setTypeface(f); }
            if (f != null) t.setTypeface(android.graphics.Typeface.create(f, 600, false));
            cover.setPadding((int) (32 * d), 0, (int) (32 * d), 0);
            cover.addView(pb, new android.widget.LinearLayout.LayoutParams((int) (56 * d), (int) (56 * d)));
            for (android.view.View v : new android.view.View[]{t, coverStep, hint}) cover.addView(v, new android.widget.LinearLayout.LayoutParams(-1, -2));
            // The cover now eats stray taps, so they can't land on Motorola's menu underneath. Cancel is the only way out.
            cover.setClickable(true);
            android.widget.TextView cancel = new android.widget.TextView(this); cancel.setText("Cancel"); cancel.setTextColor(0xFF9AA5A0); cancel.setTextSize(15); cancel.setGravity(android.view.Gravity.CENTER);
            if (f != null) cancel.setTypeface(f);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setCornerRadius(28 * d); bg.setStroke((int) (1 * d), 0xFF232A26); cancel.setBackground(bg);
            cancel.setPadding((int) (32 * d), (int) (14 * d), (int) (32 * d), (int) (14 * d));
            cancel.setOnClickListener(v -> finish(anyChange ? "cancelled-partial" : "cancelled"));
            android.widget.LinearLayout.LayoutParams clp = new android.widget.LinearLayout.LayoutParams(-2, -2); clp.topMargin = (int) (40 * d);
            cover.addView(cancel, clp);
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(-1, -1,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.OPAQUE);
            getSystemService(android.view.WindowManager.class).addView(cover, lp);
            coverText();
        } catch (Exception e) { log("cover failed: " + e); cover = null; }
    }
    private void coverText() {
        if (coverStep == null) return;
        String[] t = tabs.peekFirst();
        int done = 3 - tabs.size();
        coverStep.setText(t == null ? "Returning…" : ("dialer".equals(step) || "testing".equals(step) ? "Opening Motorola's band menu" : "Step " + (done + 2) + " of 5 · " + (t[2].equals("LTE") ? "4G bands" : t[2].equals("NR") ? "5G SA bands" : "5G NSA bands")));
    }
    private void hideCover() { try { if (cover != null) getSystemService(android.view.WindowManager.class).removeView(cover); } catch (Exception ignored) { } cover = null; coverStep = null; }

    /** Presses one dialpad key: digits by their number label, * and # by their description. */
    private boolean pressKey(AccessibilityNodeInfo root, char ch) {
        String want = String.valueOf(ch);
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId("com.google.android.dialer:id/dialpad_key_number"))
            if (n.getText() != null && want.contentEquals(n.getText()) && tap(n)) return true;
        if (ch == '*' || ch == '#') return clickDesc(root, want) || clickDescContains(root, ch == '*' ? "star" : "pound");
        return false;
    }
    private boolean clickDescContains(AccessibilityNodeInfo n, String part) {
        if (n == null) return false;
        CharSequence dsc = n.getContentDescription();
        if (dsc != null && dsc.toString().toLowerCase().contains(part) && tap(n)) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (clickDescContains(n.getChild(i), part)) return true;
        return false;
    }

    private void finish(String error) {
        log(error == null ? "done, changed=" + anyChange : "ERROR " + error);
        Store.put(this, "job", "");
        Store.put(this, "applied", error == null ? (anyChange ? "ok" : "ok-nochange") : error);
        step = "idle";
        hideCover();
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        h.postDelayed(() -> Assist.set(this, false), 400);
    }

    // ---- node helpers ----
    private boolean click(AccessibilityNodeInfo root, String containsText) {
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(containsText)) if (tap(n)) { log("tap '" + n.getText() + "'"); return true; }
        return false;
    }
    private boolean clickExact(AccessibilityNodeInfo root, String word) {
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(word)) { CharSequence t = n.getText(); if (t != null && t.toString().trim().equalsIgnoreCase(word) && tap(n)) { log("tap '" + t + "'"); return true; } }
        return false;
    }
    private boolean clickDesc(AccessibilityNodeInfo n, String desc) {
        if (n == null) return false;
        CharSequence d = n.getContentDescription();
        if (d != null && d.toString().equalsIgnoreCase(desc) && tap(n)) { log("tap [" + d + "]"); return true; }
        for (int i = 0; i < n.getChildCount(); i++) if (clickDesc(n.getChild(i), desc)) return true;
        return false;
    }
    private static boolean tap(AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo x = n; x != null; x = x.getParent()) if (x.isClickable() && x.isEnabled()) return x.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }
    private static AccessibilityNodeInfo scrollable(AccessibilityNodeInfo n) {
        if (n == null) return null; if (n.isScrollable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo s = scrollable(n.getChild(i)); if (s != null) return s; }
        return null;
    }
    private boolean hasBandChecks(AccessibilityNodeInfo n) { List<Integer> s = new ArrayList<>(); walkChecks(n, null, s, new int[1], false); return !s.isEmpty(); }
    /** Sets each band's box: checked = enabled. Returns how many were changed; fills `seen` with the bands listed. */
    private int setChecks(AccessibilityNodeInfo n, Set<Integer> off, List<Integer> seen) { int[] c = new int[1]; walkChecks(n, off, seen, c, true); return c[0]; }
    private void walkChecks(AccessibilityNodeInfo n, Set<Integer> off, List<Integer> seen, int[] changed, boolean apply) {
        if (n == null) return;
        if (n.isCheckable()) {
            String label = labelOf(n); Matcher m = label == null ? null : BAND.matcher(label);
            if (m != null && m.find()) {
                int band = Integer.parseInt(m.group(1)); seen.add(band);
                boolean wantOn = off == null || !off.contains(band);
                if (apply && n.isChecked() != wantOn) { if (tap(n)) changed[0]++; }
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) walkChecks(n.getChild(i), off, seen, changed, apply);
    }
    /** The text shown with a checkbox: its own text, or a sibling's in the same row. */
    private static String labelOf(AccessibilityNodeInfo n) {
        if (n.getText() != null && n.getText().length() > 0) return n.getText().toString();
        AccessibilityNodeInfo p = n.getParent(); if (p == null) return null;
        for (int i = 0; i < p.getChildCount(); i++) { AccessibilityNodeInfo s = p.getChild(i); if (s != null && s.getText() != null && s.getText().length() > 0) return s.getText().toString(); }
        return null;
    }

    // ---- diagnostics: what each screen looked like, for tuning to Motorola's layout ----
    private String lastDump = "";
    private void dump(AccessibilityNodeInfo root) {
        StringBuilder b = new StringBuilder(); tree(root, 0, b); String s = b.toString();
        if (!s.equals(lastDump)) { lastDump = s; log("[" + step + "] " + root.getPackageName() + "\n" + s); }
    }
    private static void tree(AccessibilityNodeInfo n, int depth, StringBuilder b) {
        if (n == null || depth > 25) return;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if ((t != null && t.length() > 0) || (d != null && d.length() > 0) || n.isCheckable())
            b.append("  ".repeat(Math.min(depth, 12))).append(n.getClassName() == null ? "" : n.getClassName().toString().replaceAll(".*\\.", ""))
             .append(t != null ? " '" + t + "'" : "").append(d != null ? " [" + d + "]" : "").append(n.isCheckable() ? (n.isChecked() ? " ☑" : " ☐") : "").append(n.isClickable() ? " *" : "").append('\n');
        for (int i = 0; i < n.getChildCount(); i++) tree(n.getChild(i), depth + 1, b);
    }
    private void log(String s) {
        android.util.Log.i("BandPilot", s);
        try (FileWriter w = new FileWriter(getFilesDir() + "/assist.log", true)) { w.write(new java.util.Date() + " " + s + "\n"); } catch (Exception ignored) { }
    }
}
