#!/usr/bin/env python3
"""
Generates the "border timer" resources for the Pulse widget:
  drawable/ring_track_a{A}.xml      static outline (faint track) per card aspect
  drawable/ring_run_a{A}_s{S}.xml   animated outline that traces the border in S seconds
  layout/slide_a{A}_s{S}.xml        slide layout using that ring (RemoteViews can't swap a ProgressBar drawable)
Run from the repo root of the app:  python3 tools/gen_rings.py
"""
import os

RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
ASPECTS = [1.7, 2.2, 2.7, 3.2]          # card width / height
SECONDS = [3, 5, 8, 10, 12]
H = 100.0                               # viewport height; ~1.5dp per unit on a typical 150dp-tall card
RADIUS = 16.0                           # ≈ 24dp
STROKE = 1.8                            # ≈ 2.5dp

def path(w):
    i = STROKE / 2; r = RADIUS - i
    L, T, R, B = i, i, w - i, H - i
    cx = w / 2
    f = lambda v: f"{v:.2f}"
    # Start at top centre, run clockwise, back to top centre.
    return (f"M{f(cx)},{f(T)} L{f(R-r)},{f(T)} A{f(r)},{f(r)} 0 0 1 {f(R)},{f(T+r)} "
            f"L{f(R)},{f(B-r)} A{f(r)},{f(r)} 0 0 1 {f(R-r)},{f(B)} "
            f"L{f(L+r)},{f(B)} A{f(r)},{f(r)} 0 0 1 {f(L)},{f(B-r)} "
            f"L{f(L)},{f(T+r)} A{f(r)},{f(r)} 0 0 1 {f(L+r)},{f(T)} Z")

def tag(a): return str(a).replace(".", "")

TEMPLATE = open(os.path.join(os.path.dirname(__file__), "slide_template.xml")).read()

for a in ASPECTS:
    w = H * a; d = path(w)
    vec = (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{w:.0f}dp" android:height="{H:.0f}dp" '
           f'android:viewportWidth="{w:.2f}" android:viewportHeight="{H:.0f}">\n'
           f'    <path android:name="ring" android:pathData="{d}" android:strokeColor="#FFFFFFFF" android:strokeWidth="{STROKE}" '
           f'android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"%s />\n</vector>')
    open(f"{RES}/drawable/ring_track_a{tag(a)}.xml", "w").write(vec % "" + "\n")
    # Urgent pulse: filled rounded rectangle whose alpha breathes forever (tinted with the app colour at runtime).
    fw = w; r = RADIUS; f = lambda v: f"{v:.2f}"
    fill = (f"M{f(r)},0 L{f(fw-r)},0 A{f(r)},{f(r)} 0 0 1 {f(fw)},{f(r)} L{f(fw)},{f(H-r)} A{f(r)},{f(r)} 0 0 1 {f(fw-r)},{f(H)} "
            f"L{f(r)},{f(H)} A{f(r)},{f(r)} 0 0 1 0,{f(H-r)} L0,{f(r)} A{f(r)},{f(r)} 0 0 1 {f(r)},0 Z")
    open(f"{RES}/drawable/pulse_a{tag(a)}.xml", "w").write(f'''<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
        <vector android:width="{w:.0f}dp" android:height="{H:.0f}dp" android:viewportWidth="{w:.2f}" android:viewportHeight="{H:.0f}">
            <path android:name="glow" android:pathData="{fill}" android:fillColor="#FFFFFFFF" android:fillAlpha="0.06" />
        </vector>
    </aapt:attr>
    <target android:name="glow">
        <aapt:attr name="android:animation">
            <objectAnimator android:propertyName="fillAlpha" android:valueFrom="0.06" android:valueTo="0.34" android:valueType="floatType"
                android:duration="900" android:repeatCount="-1" android:repeatMode="reverse" android:interpolator="@android:interpolator/fast_out_slow_in" />
        </aapt:attr>
    </target>
</animated-vector>
''')
    for s in SECONDS:
        avd = f'''<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
        {vec % ' android:trimPathEnd="0"'}
    </aapt:attr>
    <target android:name="ring">
        <aapt:attr name="android:animation">
            <objectAnimator android:propertyName="trimPathEnd" android:valueFrom="0" android:valueTo="1" android:valueType="floatType"
                android:duration="{s * 1000}" android:interpolator="@android:interpolator/linear" />
        </aapt:attr>
    </target>
</animated-vector>
'''
        open(f"{RES}/drawable/ring_run_a{tag(a)}_s{s}.xml", "w").write(avd)
        open(f"{RES}/layout/slide_a{tag(a)}_s{s}.xml", "w").write(TEMPLATE.replace("@drawable/RING", f"@drawable/ring_run_a{tag(a)}_s{s}").replace("@drawable/PULSE", f"@drawable/pulse_a{tag(a)}"))
print(f"{len(ASPECTS)} aspects x {len(SECONDS)} intervals")
