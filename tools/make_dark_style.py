#!/usr/bin/env python3
"""Erzeugt aus dem OpenFreeMap-Stil "positron" einen dunklen Stil (Helligkeit der Farben wird umgekehrt).
Aufruf: make_dark_style.py style_positron.json app/src/main/assets/map_style_dark.json"""
import colorsys, json, re, sys

def parse(c):
    c = c.strip()
    m = re.match(r'^#([0-9a-fA-F]{3,8})$', c)
    if m:
        h = m.group(1)
        if len(h) in (3, 4): h = ''.join(x * 2 for x in h)
        r, g, b = (int(h[i:i + 2], 16) / 255 for i in (0, 2, 4))
        a = int(h[6:8], 16) / 255 if len(h) == 8 else 1.0
        return r, g, b, a
    m = re.match(r'^rgba?\(([^)]*)\)$', c)
    if m:
        p = [x.strip() for x in m.group(1).split(',')]
        return int(float(p[0])) / 255, int(float(p[1])) / 255, int(float(p[2])) / 255, float(p[3]) if len(p) > 3 else 1.0
    m = re.match(r'^hsla?\(([^)]*)\)$', c)
    if m:
        p = [x.strip().rstrip('%') for x in m.group(1).split(',')]
        r, g, b = colorsys.hls_to_rgb(float(p[0]) / 360, float(p[2]) / 100, float(p[1]) / 100)
        return r, g, b, float(p[3]) if len(p) > 3 else 1.0
    return None

def convert(c, prop):
    p = parse(c)
    if p is None: return c
    r, g, b, a = p
    h, l, s = colorsys.rgb_to_hls(r, g, b)
    if prop == 'text-halo-color': nl = 0.08
    elif prop == 'text-color': nl = max(0.74, 1 - l)
    else: nl = 0.07 + (1 - l) * 0.62
    r2, g2, b2 = colorsys.hls_to_rgb(h, nl, s)
    return 'rgba(%d,%d,%d,%.2f)' % (round(r2 * 255), round(g2 * 255), round(b2 * 255), a)

def walk(o, prop=None):
    if isinstance(o, dict):
        return {k: walk(v, k) for k, v in o.items()}
    if isinstance(o, list):
        return [walk(v, prop) for v in o]
    if isinstance(o, str) and parse(o) is not None and prop and prop.endswith('color'):
        return convert(o, prop)
    return o

style = json.load(open(sys.argv[1]))
style['layers'] = [l for l in style['layers'] if l.get('type') != 'raster']  # Reliefbild passt nicht zu dunklem Stil
style['sources'] = {k: v for k, v in style['sources'].items() if v.get('type') != 'raster'}
for l in style['layers']:
    for sect in ('paint', 'layout'):
        if sect in l: l[sect] = walk(l[sect])
style['name'] = 'Schrittzaehler Dark'
json.dump(style, open(sys.argv[2], 'w'), separators=(',', ':'))
print('Layer:', len(style['layers']))
