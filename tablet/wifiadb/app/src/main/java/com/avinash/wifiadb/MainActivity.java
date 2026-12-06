package com.avinash.wifiadb;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView status, address, hint;
    private Button toggle;
    private CheckBox boot;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER); col.setBackgroundColor(Color.BLACK);
        col.setPadding((int) (32 * d), (int) (32 * d), (int) (32 * d), (int) (32 * d));

        TextView title = text("Wireless ADB", 30, Color.WHITE, true);
        status = text("", 18, Color.GRAY, false);
        address = text("", 34, Color.WHITE, true); address.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); address.setTextIsSelectable(true);
        hint = text("", 15, Color.GRAY, false);

        toggle = new Button(this);
        toggle.setTextSize(20); toggle.setAllCaps(false); toggle.setTextColor(Color.BLACK);
        toggle.setPadding((int) (40 * d), (int) (18 * d), (int) (40 * d), (int) (18 * d));
        toggle.setOnClickListener(v -> flip());

        boot = new CheckBox(this);
        boot.setText("Keep on after restart"); boot.setTextColor(Color.LTGRAY); boot.setTextSize(16);
        boot.setOnClickListener(v -> { if (Adb.isOn()) Adb.set(true, boot.isChecked()); refresh(); });

        col.addView(title); col.addView(space(d, 24)); col.addView(status); col.addView(space(d, 8)); col.addView(address);
        col.addView(space(d, 8)); col.addView(hint); col.addView(space(d, 32)); col.addView(toggle); col.addView(space(d, 16)); col.addView(boot);
        setContentView(col);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private void flip() {
        boolean on = !Adb.isOn();
        toggle.setEnabled(false);
        new Thread(() -> {
            boolean ok = Adb.set(on, boot.isChecked());
            runOnUiThread(() -> {
                toggle.setEnabled(true);
                if (!ok) Toast.makeText(this, "Root was refused. Allow Wireless ADB in Magisk.", Toast.LENGTH_LONG).show();
                refresh();
            });
        }).start();
    }

    private void refresh() {
        boolean on = Adb.isOn(); String ip = Adb.ip();
        status.setText(on ? "ON · listening on Wi-Fi" : "OFF · USB only");
        status.setTextColor(on ? 0xFF3DDC84 : Color.GRAY);
        address.setText(on ? (ip == null ? "No Wi-Fi" : ip + ":" + Adb.PORT) : "");
        hint.setText(on ? "On your computer:  adb connect " + (ip == null ? "<ip>" : ip) + ":" + Adb.PORT + "\nAnyone on this Wi-Fi can try to connect, so turn it off on public networks."
                        : "Turn on to debug this tablet without a cable.");
        toggle.setText(on ? "Turn off" : "Turn on");
        GradientDrawable g = new GradientDrawable(); g.setCornerRadius(100); g.setColor(on ? 0xFFDDDDDD : 0xFF3DDC84); toggle.setBackground(g);
        boot.setChecked(Adb.onAtBoot());
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    // A plain View with wrap_content fills all the space it is offered, so give each spacer a fixed height.
    private android.view.View space(float d, int dp) { android.view.View v = new android.view.View(this); v.setLayoutParams(new LinearLayout.LayoutParams(1, (int) (dp * d))); return v; }
}
