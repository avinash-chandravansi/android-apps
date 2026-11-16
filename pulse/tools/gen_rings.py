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
    for s in SECONDS:
        avd = f'''<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
        {vec % ' android:trimPathEnd="0"'}
    </aapt:attr>
    <target android:name="ring">
        <aapt:attr name="android:animation">
            <objectAnimator android:propertyName="trimPathEnd" android:valueFrom="0" android:valueTo="1" android:valueType="floatType"
                android:duration="{s * 1000}" android:interpolator="@android:interpolator/linear" android:repeatCount="infinite" android:repeatMode="restart" />
        </aapt:attr>
    </target>
</animated-vector>
'''
        open(f"{RES}/drawable/ring_run_a{tag(a)}_s{s}.xml", "w").write(avd)
        open(f"{RES}/layout/slide_a{tag(a)}_s{s}.xml", "w").write(TEMPLATE.replace("@drawable/RING", f"@drawable/ring_run_a{tag(a)}_s{s}"))
print(f"{len(ASPECTS)} aspects x {len(SECONDS)} intervals")
