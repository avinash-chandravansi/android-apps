package com.avinash.bandpilot;

import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;

/**
 * Switches BandPilot's band assistant on only while it applies bands, then off again, so it is not left running
 * (some banking apps refuse to open while a non-system accessibility service is enabled).
 * Needs WRITE_SECURE_SETTINGS, granted once from a computer:  adb shell pm grant com.avinash.bandpilot android.permission.WRITE_SECURE_SETTINGS
 */
public final class Assist {
    static String me(Context c) { return new ComponentName(c, BandAssistant.class).flattenToString(); }

    static boolean canToggle(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    static boolean isOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(me(c));
    }

    static void set(Context c, boolean on) {
        if (!canToggle(c)) return;
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        StringBuilder out = new StringBuilder();
        if (s != null) for (String x : s.split(":")) if (!x.isEmpty() && !x.equals(me(c))) { if (out.length() > 0) out.append(':'); out.append(x); }
        if (on) { if (out.length() > 0) out.append(':'); out.append(me(c)); }
        Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, out.toString());
        Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, out.length() > 0 ? 1 : 0);
    }
}
