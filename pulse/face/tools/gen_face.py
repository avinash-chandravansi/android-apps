#!/usr/bin/env python3
"""
Generates face/src/main/res/raw/watchface.xml (Watch Face Format v4) for the Tommy face.

Three full-screen complication slots (card0..card2) are fed by CardProvider0..2 in the :wear app. Each is a RANGED_VALUE complication:
  value = accent colour 0xRRGGBB      min = -code      title = app name      text = generic label (never names or message text)
  code  = (this card urgent) + 2 * (urgent mode) + 4 * (number of cards in rotation)
Everything else (rotation, border timer, urgent pulse, colours) is computed here from those numbers and the clock.
Run from the repo root:  python3 face/tools/gen_face.py
"""
import os
from xml.sax.saxutils import escape

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "res", "raw", "watchface.xml")
PKG = "com.pulse.card"
DWELL = 8            # seconds per card, same as the widget

RV = "[COMPLICATION.RANGED_VALUE_VALUE]"
C = "(0-[COMPLICATION.RANGED_VALUE_MIN])"
N = f"floor({C}/4)"
NN = f"({N}>0?{N}:1)"
PIN = f"(floor({C}/2)%2)"
URG = f"({C}%2)"
RGB = f"colorRgb(floor({RV}/65536),floor(({RV}%65536)/256),floor({RV}%256))"
T = "([SECONDS_IN_DAY]+[SECOND_MILLISECOND]-[SECOND])"
CYC = f"floor(({T}%({DWELL}*3))/{DWELL})"          # fixed 3-step cycle; the phone repeats cards when there are fewer than three
PULSE = "(0.5+0.5*sin(3.14159265*[SECOND_MILLISECOND]))"      # period 2 s, divides the minute so there is no jump
ICON_PINNED = "([COMPLICATION.IMAGE_STYLE]==1)"              # the icon slots get no numbers; the phone sets the image style to PHOTO in urgent mode

def show(i):
    if i == 0:
        return f"({N}>0)&&(({PIN}==1)||({CYC}==0))"
    return f"({N}>0)&&({PIN}==0)&&({CYC}=={i})"

def show_icon(i):
    return f"{ICON_PINNED}?{1 if i == 0 else 0}:({CYC}=={i})"

def a(expr): return escape(expr, {'"': "&quot;"})
def color_fill(extra=""): return f'<Fill color="#ffffffff"><Transform target="color" value="{a(RGB)}"/></Fill>'

def font(size, weight, color, inner, tint=True):
    t = f'<Transform target="color" value="{a(RGB)}"/>' if tint else ""
    return f'<Text align="START" ellipsis="TRUE"><Font family="SYNC_TO_DEVICE" size="{size}" weight="{weight}" color="{color}">{inner}{t}</Font></Text>'

def part_text(x, y, w, h, size, weight, color, inner, tint=False, alpha=255, transform=None, align="START", autosize=False, spacing=None):
    tr = f'<Transform target="alpha" value="{a(transform)}"/>' if transform else ""
    t = f'<Transform target="color" value="{a(RGB)}"/>' if tint else ""
    az = ' isAutoSize="TRUE" maxLines="1"' if autosize else ""
    ls = f' letterSpacing="{spacing}"' if spacing else ""
    return (f'<PartText x="{x}" y="{y}" width="{w}" height="{h}" alpha="{alpha}">{tr}'
            f'<Text align="{align}" ellipsis="TRUE" verticalAlign="CENTER"{az}><Font family="SYNC_TO_DEVICE" size="{size}" weight="{weight}" color="{color}"{ls}>{inner}{t}</Font></Text></PartText>')

def draw(shape, alpha=255, transform=None, tint=False):
    tr = f'<Transform target="alpha" value="{a(transform)}"/>' if transform else ""
    tt = f'<Transform target="tintColor" value="{a(RGB)}"/>' if tint else ""
    ta = ' tintColor="#ffffffff"' if tint else ""
    return f'<PartDraw x="0" y="0" width="450" height="450" alpha="{alpha}"{ta}>{tr}{tt}{shape}</PartDraw>'

def ring(end, thick, extra="", thick_expr=None):
    th = f'<Transform target="thickness" value="{a(thick_expr)}"/>' if thick_expr else ""
    return (f'<Arc centerX="225" centerY="225" width="436" height="436" startAngle="0" endAngle="{end}" direction="CLOCKWISE">{extra}'
            f'<Stroke color="#ffffffff" thickness="{thick}" cap="ROUND"><Transform target="color" value="{a(RGB)}"/>{th}</Stroke></Arc>')

def curved(start, end, direction, size, weight, inner, transform=None, color="#ffffffff", tint=False, spacing="0.12", radius=372):
    tr = f'<Transform target="alpha" value="{a(transform)}"/>' if transform else ""
    t = f'<Transform target="color" value="{a(RGB)}"/>' if tint else ""
    alpha = 0 if transform else 255
    return (f'<PartText x="0" y="0" width="450" height="450" alpha="{alpha}">{tr}'
            f'<TextCircular centerX="225" centerY="225" width="{radius}" height="{radius}" startAngle="{start}" endAngle="{end}" direction="{direction}" align="CENTER" ellipsis="TRUE" isAutoSize="TRUE">'
            f'<Font family="SYNC_TO_DEVICE" size="{size}" weight="{weight}" color="{color}" letterSpacing="{spacing}">{inner}{t}</Font></TextCircular></PartText>')

# Orb: where the notification lives, to the right of the minutes.
OX, OY, OD = 290, 204, 64          # left, top, diameter
def card(i):
    urgent = f"({PIN}==1&&{URG}==1)"
    parts = []
    # Whole-screen glow in the app's colour: a soft edge aura always, a strong breathing one when urgent.
    aura = '<Ellipse x="0" y="0" width="450" height="450"><Fill color="#ffffffff"><RadialGradient centerX="225" centerY="225" radius="225" colors="#00ffffff #ffffffff" positions="0.55 1.0"/></Fill></Ellipse>'
    parts.append(draw(aura, 40, f"{urgent}?(70+150*{PULSE}):40", tint=True))
    flat = '<Ellipse x="0" y="0" width="450" height="450">' + color_fill() + '</Ellipse>'
    parts.append(draw(flat, 0, f"{urgent}?(8+30*{PULSE}):0"))
    # Border timer: faint full ring and a bright line that runs once around per card (full, thick and pulsing when urgent).
    parts.append(draw(ring(359.9, 7), 40))
    end = f'<Transform target="endAngle" value="{a(f"({PIN}==1)?359.9:clamp(359.9*(({T}%{DWELL})/{DWELL}),1,359.9)")}"/>'
    parts.append(draw(ring(1, 8, end, f"{urgent}?(9+8*{PULSE}):8"), 255))
    # The orb with the app's first letter, and a halo that pulses when urgent.
    halo = f'<Ellipse x="{OX - 9}" y="{OY - 9}" width="{OD + 18}" height="{OD + 18}"><Stroke color="#ffffffff" thickness="5"><Transform target="color" value="{a(RGB)}"/></Stroke></Ellipse>'
    parts.append(draw(halo, 90, f"{urgent}?(70+185*{PULSE}):90"))
    parts.append(draw(f'<Ellipse x="{OX}" y="{OY}" width="{OD}" height="{OD}">{color_fill()}</Ellipse>'))
    # Position dots under the orb.
    for j in range(3):
        on = f"({PIN}==0&&{N}>1&&{N}>{j})?(({i}%{NN})=={j}?255:90):0"
        parts.append(draw(f'<Ellipse x="{OX + OD // 2 - 19 + j * 14}" y="{OY + OD + 16}" width="9" height="9">{color_fill()}</Ellipse>', 0, on))
    # The notification itself, in big type under the time: app name, then a large label.
    parts.append(part_text(92, 294, 262, 28, 24, "BOLD", "#ffffffff", '<Upper><Template>%s<Parameter expression="[COMPLICATION.TITLE]"/></Template></Upper>', tint=True, spacing="0.1"))
    parts.append(part_text(92, 322, 262, 42, 36, "MEDIUM", "#ffffffff", '<Template>%s<Parameter expression="[COMPLICATION.TEXT]"/></Template>', autosize=True))
    # URGENT, curved along the bottom of the bezel, under the label (the top is taken by the clock).
    parts.append(curved(204, 156, "COUNTER_CLOCKWISE", 24, "BOLD", "URGENT", transform=f"{urgent}?255:0", spacing="0.35", radius=380))
    live = "".join(parts)
    out = [f'<Group x="0" y="0" width="450" height="450" alpha="255"><Variant mode="AMBIENT" target="alpha" value="0"/>'
           f'<Group x="0" y="0" width="450" height="450" alpha="0"><Transform target="alpha" value="{a(f"({show(i)})?255:0")}"/>{live}</Group></Group>']
    if i == 0:
        # Always-on: nothing readable; just a coloured dot (or the word URGENT) when something is waiting.
        dot = draw(f'<Ellipse x="{OX + OD // 2 - 9}" y="{OY + OD // 2 - 9}" width="18" height="18">{color_fill()}</Ellipse>', 0, f"({N}>0&&{PIN}==0)?200:0")
        word = part_text(OX - 40, OY + OD // 2 - 20, OD + 80, 40, 26, "MEDIUM", "#ffffffff", "URGENT", tint=True, alpha=0, transform=f"({PIN}==1)?220:0", align="CENTER")
        out.append(f'<Group x="0" y="0" width="450" height="450" alpha="0"><Variant mode="AMBIENT" target="alpha" value="255"/>{dot}{word}</Group>')
    return "".join(out)

def slot(i):
    return (f'<ComplicationSlot slotId="{i}" name="card{i}" displayName="Tommy card {i + 1}" x="0" y="0" width="450" height="450" supportedTypes="RANGED_VALUE EMPTY" isCustomizable="FALSE">'
            f'<BoundingBox x="0" y="0" width="450" height="450"/>'
            f'<DefaultProviderPolicy defaultSystemProvider="EMPTY" defaultSystemProviderType="EMPTY" primaryProvider="{PKG}/{PKG}.wear.CardProvider{i}" primaryProviderType="RANGED_VALUE"/>'
            f'<Complication type="RANGED_VALUE">{card(i)}</Complication><Complication type="EMPTY"/></ComplicationSlot>')

def icon_slot(i):
    """Full-colour app icon for card i: a SMALL_IMAGE complication drawn inside the orb, shown with its card."""
    img = f'<PartImage x="{OX + 4}" y="{OY + 4}" width="{OD - 8}" height="{OD - 8}"><Image resource="[COMPLICATION.SMALL_IMAGE]"/></PartImage>'
    body = (f'<Group x="0" y="0" width="450" height="450" alpha="255"><Variant mode="AMBIENT" target="alpha" value="0"/>'
            f'<Group x="0" y="0" width="450" height="450" alpha="0"><Transform target="alpha" value="{a(f"({show_icon(i)})?255:0")}"/>{img}</Group></Group>')
    return (f'<ComplicationSlot slotId="{3 + i}" name="icon{i}" displayName="Tommy icon {i + 1}" x="0" y="0" width="450" height="450" supportedTypes="SMALL_IMAGE EMPTY" isCustomizable="FALSE">'
            f'<BoundingBox x="{OX}" y="{OY}" width="{OD}" height="{OD}"/>'
            f'<DefaultProviderPolicy defaultSystemProvider="EMPTY" defaultSystemProviderType="EMPTY" primaryProvider="{PKG}/{PKG}.wear.CardIconProvider{i}" primaryProviderType="SMALL_IMAGE"/>'
            f'<Complication type="SMALL_IMAGE">{body}</Complication><Complication type="EMPTY"/></ComplicationSlot>')

# Stacked time: thin hours over bold minutes, left aligned. The date is a normal string in the right-hand column.
def clock(y, fmt, weight):
    return (f'<DigitalClock x="80" y="{y}" width="170" height="140"><TimeText x="0" y="0" width="170" height="140" format="{fmt}" hourFormat="SYNC_TO_DEVICE" align="START" verticalAlign="CENTER">'
            f'<Variant mode="AMBIENT" target="alpha" value="200"/>'
            f'<Font family="SYNC_TO_DEVICE" size="118" weight="{weight}" color="#ffffffff"/></TimeText></DigitalClock>')
HOURS = clock(72, "hh", "LIGHT")
MINUTES = clock(169, "mm", "BOLD")
DATE = ('<PartText x="252" y="100" width="140" height="32" alpha="255"><Text align="CENTER" ellipsis="TRUE" verticalAlign="CENTER"><Font family="SYNC_TO_DEVICE" size="26" weight="MEDIUM" color="#ff9aa39f" letterSpacing="0.2">'
        '<Upper><Template>%s<Parameter expression="[DAY_OF_WEEK_S]"/></Template></Upper></Font></Text><Variant mode="AMBIENT" target="alpha" value="150"/></PartText>'
        '<PartText x="246" y="130" width="152" height="42" alpha="255"><Text align="CENTER" ellipsis="TRUE" verticalAlign="CENTER"><Font family="SYNC_TO_DEVICE" size="34" weight="MEDIUM" color="#ffffffff">'
        '<Upper><Template>%s %s<Parameter expression="[DAY]"/><Parameter expression="[MONTH_S]"/></Template></Upper></Font></Text><Variant mode="AMBIENT" target="alpha" value="150"/></PartText>')
TIME = HOURS + MINUTES

xml = ('<?xml version="1.0" encoding="utf-8"?>\n<WatchFace width="450" height="450">'
       '<Metadata key="CLOCK_TYPE" value="DIGITAL"/><Metadata key="PREVIEW_TIME" value="10:08:32"/>'
       f'<Scene backgroundColor="#ff000000">{"".join(slot(i) for i in range(3))}{"".join(icon_slot(i) for i in range(3))}{DATE}{TIME}</Scene></WatchFace>\n')
os.makedirs(os.path.dirname(OUT), exist_ok=True)
open(OUT, "w").write(xml)
print(f"wrote {OUT} ({len(xml)//1024} KB)")
