"""Прототип генератора изометрических спрайтов городов (PIL, без ассетов Civ3).

6 стилей x 4 эпохи x 3 размера. Запуск: python3 cities.py <каталог> [seed] -> city_<культура>.png.
Не подключён к игре: см. README.md.
"""
import os, random, math, sys, zlib
from PIL import Image, ImageDraw, ImageFont

SS = 3                 # supersampling
CW, CH = 270, 215      # cell size
U = 15                 # half tile width per grid unit
N = 8                  # ground is N x N units
OX, OY = CW / 2, 72    # screen position of grid (0,0)

def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3])

class Scene:
    def __init__(self):
        self.img = Image.new('RGBA', (CW * SS, CH * SS), (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.img, 'RGBA')
    def P(self, gx, gy, z=0):
        return ((OX + (gx - gy) * U) * SS, (OY + (gx + gy) * U / 2 - z) * SS)
    def poly(self, pts, fill, line=0.62):
        p = [self.P(*q) for q in pts]
        self.d.polygon(p, fill=shade(fill, 1) + (255,), outline=shade(fill, line) + (255,))
    def spoly(self, pts, fill, line=0.62):  # screen-space points (not supersampled)
        p = [(a * SS, b * SS) for a, b in pts]
        self.d.polygon(p, fill=shade(fill, 1) + (255,), outline=shade(fill, line) + (255,))

L, R, T = 1.0, 0.74, 1.12   # light factors: left face, right face, top

def box(sc, x, y, w, d, h, z0, col, top=None, win=None):
    z1 = z0 + h
    sc.poly([(x, y + d, z0), (x + w, y + d, z0), (x + w, y + d, z1), (x, y + d, z1)], shade(col, L))
    sc.poly([(x + w, y + d, z0), (x + w, y, z0), (x + w, y, z1), (x + w, y + d, z1)], shade(col, R))
    sc.poly([(x, y, z1), (x + w, y, z1), (x + w, y + d, z1), (x, y + d, z1)], top or shade(col, T))
    if win:
        wc, rows, cols = win
        for r in range(rows):
            for c in range(cols):
                v0, v1 = (r + .30) / rows, (r + .70) / rows
                for face, f in (('l', L), ('r', R)):
                    n = cols if face == 'l' else max(1, int(cols * d / max(w, .01) + .5))
                    if face == 'r' and c >= n: continue
                    u0, u1 = (c + .3) / n, (c + .7) / n
                    if face == 'l':
                        q = [(x + u0 * w, y + d, z0 + v0 * h), (x + u1 * w, y + d, z0 + v0 * h),
                             (x + u1 * w, y + d, z0 + v1 * h), (x + u0 * w, y + d, z0 + v1 * h)]
                    else:
                        q = [(x + w, y + d - u0 * d, z0 + v0 * h), (x + w, y + d - u1 * d, z0 + v0 * h),
                             (x + w, y + d - u1 * d, z0 + v1 * h), (x + w, y + d - u0 * d, z0 + v1 * h)]
                    sc.poly(q, shade(wc, f), 0.8)

def frustum(sc, b, t, col):
    """b,t = (x,y,w,d,z); t may have w=d=0 -> pyramid"""
    x0, y0, w0, d0, z0 = b; x1, y1, w1, d1, z1 = t
    sc.poly([(x0, y0 + d0, z0), (x0 + w0, y0 + d0, z0), (x1 + w1, y1 + d1, z1), (x1, y1 + d1, z1)], shade(col, L))
    sc.poly([(x0 + w0, y0 + d0, z0), (x0 + w0, y0, z0), (x1 + w1, y1, z1), (x1 + w1, y1 + d1, z1)], shade(col, R))
    if w1 > 0 and d1 > 0:
        sc.poly([(x1, y1, z1), (x1 + w1, y1, z1), (x1 + w1, y1 + d1, z1), (x1, y1 + d1, z1)], shade(col, T))

def pyramid(sc, x, y, w, d, z, rh, col, ov=0.0):
    frustum(sc, (x - ov, y - ov, w + 2 * ov, d + 2 * ov, z), (x + w / 2, y + d / 2, 0, 0, z + rh), col)

def hip(sc, x, y, w, d, z, rh, col, ov=0.0):
    k = min(w, d) / 2
    frustum(sc, (x - ov, y - ov, w + 2 * ov, d + 2 * ov, z),
            (x + k, y + k, max(0, w - 2 * k), max(0, d - 2 * k), z + rh), col)

def pagoda_roof(sc, x, y, w, d, z, rh, col, ov=0.3):
    # concave flared eave: wide flat skirt, then steeper top
    frustum(sc, (x - ov, y - ov, w + 2 * ov, d + 2 * ov, z + 2),
            (x + w * .12, y + d * .12, w * .76, d * .76, z + 2 + rh * .28), col)
    frustum(sc, (x + w * .12, y + d * .12, w * .76, d * .76, z + 2 + rh * .28),
            (x + w / 2, y + d / 2, 0, 0, z + rh), col)

def gable(sc, x, y, w, d, z, rh, col, wall, ridge='x', ov=0.06):
    x -= ov; y -= ov; w += 2 * ov; d += 2 * ov
    if ridge == 'x':
        sc.poly([(x + w, y, z), (x + w, y + d, z), (x + w, y + d / 2, z + rh)], shade(wall, R))
        sc.poly([(x, y + d, z), (x + w, y + d, z), (x + w, y + d / 2, z + rh), (x, y + d / 2, z + rh)], shade(col, L))
        sc.poly([(x, y + d / 2, z + rh), (x + w, y + d / 2, z + rh), (x + w, y, z), (x, y, z)], shade(col, R * 1.05), 0.7)
    else:
        sc.poly([(x, y + d, z), (x + w, y + d, z), (x + w / 2, y + d, z + rh)], shade(wall, L))
        sc.poly([(x + w, y, z), (x + w, y + d, z), (x + w / 2, y + d, z + rh), (x + w / 2, y, z + rh)], shade(col, R))

def sawtooth(sc, x, y, w, d, z, rh, col, wall, teeth=3):
    s = w / teeth
    for i in range(teeth):
        gable(sc, x + i * s, y, s, d, z, rh, col, wall, 'x', 0)

def ellipse_pts(cx, cy, z, r, a0, a1, n=24):
    pts = []
    for i in range(n + 1):
        a = a0 + (a1 - a0) * i / n
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a), z))
    return pts

def cyl(sc, cx, cy, r, z0, h, col):
    for a0, a1, f in ((-math.pi / 4, math.pi / 4, R), (math.pi / 4, math.pi * .75, L)):
        arc = ellipse_pts(cx, cy, z0, r, a0, a1, 10)
        top = [(a, b, z0 + h) for a, b, _ in arc]
        sc.poly(arc + top[::-1], shade(col, f), 0.78)
    sc.poly(ellipse_pts(cx, cy, z0 + h, r, 0, math.pi * 2, 24), shade(col, T))

def cone(sc, cx, cy, r, z0, h, col):
    apex = (cx, cy, z0 + h)
    for a0, a1, f in ((-math.pi / 4, math.pi / 4, R), (math.pi / 4, math.pi * .75, L)):
        arc = ellipse_pts(cx, cy, z0, r, a0, a1, 10)
        sc.poly(arc + [apex], shade(col, f), 0.7)

def dome(sc, cx, cy, r, z0, col, hmul=1.0):
    rxs = r * math.sqrt(2) * U
    ox, oy = sc.P(cx, cy, z0)
    ox /= SS; oy /= SS
    ry = rxs / 2
    hd = rxs * hmul
    for half, f in ((-1, R), (1, L)):
        pts = []
        for i in range(0, 19):
            a = math.pi * i / 18
            pts.append((ox + half * rxs * math.cos(a), oy - hd * math.sin(a)))
        sc.spoly(pts + [(ox, oy)], shade(col, f), 0.7)
    # lower lip
    lip = [(ox + rxs * math.cos(a), oy + ry * math.sin(a)) for a in [math.pi * i / 12 for i in range(13)]]
    sc.spoly(lip, shade(col, 0.85), 0.6)
    # highlight
    sc.d.ellipse([(ox - rxs * .35) * SS, (oy - hd * .75) * SS, (ox - rxs * .1) * SS, (oy - hd * .55) * SS], fill=(255, 255, 255, 70))

def colonnade(sc, x, y, w, z, h, n, col):
    for i in range(n):
        box(sc, x + i * (w - .09) / (n - 1), y, .09, .09, h, z, col)

def spire(sc, cx, cy, z, h, col, w=0.06):
    pyramid(sc, cx - w, cy - w, 2 * w, 2 * w, z, h, col)

def smoke(sc, cx, cy, z, rng, n=4):
    x, y = sc.P(cx, cy, z)
    x /= SS; y /= SS
    for i in range(n):
        r = 5 + i * 2.2
        a = 150 - i * 25
        sc.d.ellipse([(x + i * 4 - r) * SS, (y - i * 9 - r) * SS, (x + i * 4 + r) * SS, (y - i * 9 + r) * SS],
                     fill=(95, 95, 100, a))

# ---------------------------------------------------------------- palettes
PAL = {
 'euro': dict(wall=(234, 222, 196), wall2=(214, 196, 160), roof=(178, 78, 54), roof2=(120, 70, 55), stone=(160, 158, 150), thatch=(196, 168, 90),
              mud=(176, 140, 100), brick=(150, 74, 56), slate=(84, 90, 104), wood=(110, 78, 50), ground=(104, 148, 78), paving=(168, 156, 132), accent=(190, 40, 40)),
 'asia': dict(wall=(240, 236, 224), wall2=(226, 214, 190), roof=(70, 96, 98), roof2=(52, 70, 74), stone=(170, 170, 165), thatch=(190, 164, 96),
              mud=(190, 160, 120), brick=(120, 118, 118), slate=(60, 66, 76), wood=(150, 40, 36), ground=(108, 156, 84), paving=(188, 180, 160), accent=(196, 150, 40)),
 'mide': dict(wall=(226, 200, 152), wall2=(210, 178, 128), roof=(60, 150, 160), roof2=(220, 180, 70), stone=(214, 196, 160), thatch=(196, 170, 110),
              mud=(204, 168, 120), brick=(210, 184, 140), slate=(200, 190, 170), wood=(120, 80, 50), ground=(206, 186, 130), paving=(222, 204, 160), accent=(36, 120, 150)),
 'meso': dict(wall=(200, 194, 172), wall2=(176, 170, 150), roof=(170, 90, 60), roof2=(190, 160, 70), stone=(184, 180, 160), thatch=(190, 160, 80),
              mud=(190, 150, 100), brick=(200, 120, 90), slate=(150, 90, 70), wood=(100, 70, 40), ground=(84, 138, 70), paving=(172, 166, 140), accent=(40, 150, 120)),
}
PAL['afri'] = dict(wall=(200, 144, 98), wall2=(176, 122, 82), roof=(150, 100, 70), roof2=(120, 132, 144), stone=(188, 136, 96), thatch=(208, 178, 100),
              mud=(192, 136, 92), brick=(180, 112, 78), slate=(128, 138, 150), wood=(98, 68, 44), ground=(178, 170, 92), paving=(208, 178, 130), accent=(238, 228, 204))
PAL['medi'] = dict(wall=(238, 234, 224), wall2=(214, 200, 176), roof=(196, 98, 62), roof2=(170, 80, 52), stone=(206, 200, 188), thatch=(196, 170, 100),
              mud=(205, 178, 130), brick=(190, 110, 80), slate=(160, 150, 140), wood=(120, 84, 52), ground=(150, 160, 90), paving=(200, 190, 170), accent=(40, 110, 170))
PASTELS = [(236, 190, 160), (240, 214, 150), (190, 214, 196), (226, 170, 170), (220, 224, 200)]

# ---------------------------------------------------------------- buildings
def house(sc, cul, era, x, y, w, d, h, r):
    if era == 3: return modern_house(sc, cul, x, y, w, d, h, r)
    if cul == 'afri': return afri_house(sc, era, x, y, w, d, h, r)
    P = PAL[cul]
    cx, cy = x + w / 2, y + d / 2
    if era == 0:
        if cul == 'euro':
            rad = min(w, d) * .5
            cyl(sc, cx, cy, rad, 0, h * .8, P['mud']); cone(sc, cx, cy, rad * 1.2, h * .8, h * .95, P['thatch'])
        elif cul == 'asia':
            box(sc, x, y, w, d, h * .75, 0, P['wood']); pyramid(sc, x, y, w, d, h * .75, h * .8, P['thatch'], .12)
        elif cul == 'mide':
            box(sc, x, y, w, d, h * .8, 0, P['mud'], win=((60, 40, 30), 1, 1))
            if r.random() < .4: box(sc, x + w * .1, y + d * .1, w * .35, d * .35, h * .4, h * .8, P['mud'])
        elif cul == 'medi':
            box(sc, x, y, w, d, h * .8, 0, P['mud'], win=((60, 40, 30), 1, 1)); hip(sc, x, y, w, d, h * .8, h * .25, P['roof2'], .06)
        else:
            box(sc, x, y, w, d, h * .6, 0, P['mud']); gable(sc, x, y, w, d, h * .6, h * .55, P['thatch'], P['mud'], r.choice('xy'), .1)
    elif era == 1:
        if cul == 'euro':
            box(sc, x, y, w, d, h, 0, P['wall'], win=((70, 60, 70), 1, 2))
            gable(sc, x, y, w, d, h, h * .65, P['roof'], P['wall'], r.choice('xy'))
        elif cul == 'asia':
            box(sc, x, y, w, d, h * .8, 0, P['wall'], win=(P['wood'], 1, 2))
            pagoda_roof(sc, x, y, w, d, h * .8, h * .7, P['roof'], .22)
        elif cul == 'mide':
            box(sc, x, y, w, d, h, 0, P['wall'], win=((50, 80, 90), 1, 2))
            if r.random() < .35: dome(sc, cx, cy, min(w, d) * .3, h, P['roof'])
        elif cul == 'medi':
            box(sc, x, y, w, d, h, 0, P['wall'], win=(P['accent'], 1, 2))
            gable(sc, x, y, w, d, h, h * .38, P['roof'], P['wall'], r.choice('xy'), .07)
        else:
            box(sc, x, y, w, d, h * .8, 0, P['wall'], win=((60, 50, 40), 1, 2))
            hip(sc, x, y, w, d, h * .8, h * .5, P['roof'], .08)
    else:
        if cul == 'euro':
            col = P['brick'] if r.random() < .7 else P['wall2']
            box(sc, x, y, w, d, h, 0, col, win=((236, 220, 150), max(1, int(h // 11)), 2))
            gable(sc, x, y, w, d, h, h * .32, P['slate'], col, r.choice('xy'))
            box(sc, x + w * .65, y + d * .2, .14, .14, 8, h + h * .1, shade(col, .8))
        elif cul == 'asia':
            col = P['brick']
            box(sc, x, y, w, d, h, 0, col, win=((240, 220, 150), max(1, int(h // 11)), 2))
            pagoda_roof(sc, x, y, w, d, h, h * .38, P['roof2'], .12)
        elif cul == 'mide':
            box(sc, x, y, w, d, h, 0, P['wall'], win=(P['accent'], max(1, int(h // 11)), 2))
            box(sc, x - .03, y - .03, w + .06, d + .06, 2.5, h, P['wall2'])
        elif cul == 'medi':
            col = r.choice(PASTELS)
            box(sc, x, y, w, d, h, 0, col, win=(P['accent'], max(1, int(h // 11)), 2))
            gable(sc, x, y, w, d, h, h * .3, P['roof'], col, r.choice('xy'), .07)
        else:
            col = r.choice(PASTELS)
            box(sc, x, y, w, d, h, 0, col, win=(P['stone'], max(1, int(h // 11)), 2))
            hip(sc, x, y, w, d, h, h * .3, P['roof'], .08)

def landmark(sc, cul, era, size, x=3.1, y=3.1, s=1.8):
    if era == 3: return modern_landmark(sc, cul, size, x, y, s)
    if cul == 'afri': return afri_landmark(sc, era, size, x, y, s)
    P = PAL[cul]
    cx, cy = x + s / 2, y + s / 2
    k = {0: .9, 1: 1.0, 2: 1.15}[size]
    if cul == 'euro':
        if era == 0:   # great hall with standing stones
            box(sc, x, y + .2, s, s * .7, 12, 0, P['wood']); gable(sc, x, y + .2, s, s * .7, 12, 14, P['thatch'], P['wood'], 'x', .12)
        elif era == 1:  # cathedral
            box(sc, x, y + .3, s * 1.1, s * .55, 22 * k, 0, P['stone'], win=((60, 80, 130), 1, 4))
            gable(sc, x, y + .3, s * 1.1, s * .55, 22 * k, 14, P['slate'], P['stone'], 'x')
            box(sc, x + s * 1.1 - .55, y + .15, .6, .85, 42 * k, 0, P['stone'], win=((50, 50, 60), 1, 1))
            pyramid(sc, x + s * 1.1 - .55, y + .15, .6, .85, 42 * k, 26 * k, P['slate'], .05)
        else:           # factory + chimney + clock tower
            box(sc, x, y + .2, s * 1.2, s * .8, 22, 0, P['brick'], win=((240, 220, 140), 2, 5))
            sawtooth(sc, x, y + .2, s * 1.2, s * .8, 22, 9, P['slate'], P['brick'], 4)
            cyl(sc, x + s * 1.15, y + .35, .16, 0, 58 * k, shade(P['brick'], .95)); smoke(sc, x + s * 1.15, y + .35, 60 * k, None)
            box(sc, x + .1, y + s * .95, .5, .5, 40, 0, P['stone'], win=((255, 240, 180), 1, 1)); pyramid(sc, x + .1, y + s * .95, .5, .5, 40, 18, P['slate'], .04)
    elif cul == 'asia':
        if era == 0:   # raised pavilion
            box(sc, x + .1, y + .1, s - .2, s - .2, 6, 0, P['stone'])
            for ix in (.25, 1.35):
                for iy in (.25, 1.35):
                    box(sc, x + ix, y + iy, .12, .12, 20, 6, P['wood'])
            pyramid(sc, x + .1, y + .1, s - .2, s - .2, 26, 20, P['thatch'], .25)
        elif era == 1:  # pagoda
            z = 0; w = s * .9
            for t in range(5):
                bw = w * (1 - t * .13)
                bx, by = cx - bw / 2, cy - bw / 2
                box(sc, bx, by, bw, bw, 11 * k, z, P['wall'], win=(P['wood'], 1, 2))
                pagoda_roof(sc, bx, by, bw, bw, z + 11 * k, 9 * k, P['roof'], .26)
                z += 13 * k
            spire(sc, cx, cy, z + 2, 16, P['accent'], .05)
        else:          # tiered hall + chimneys
            box(sc, x, y + .2, s * 1.1, s * .9, 20, 0, P['brick'], win=((240, 220, 150), 2, 4))
            pagoda_roof(sc, x, y + .2, s * 1.1, s * .9, 20, 14, P['roof2'], .2)
            box(sc, cx - .35, cy - .2, .7, .7, 16, 34, P['wall'], win=(P['wood'], 1, 2)); pagoda_roof(sc, cx - .35, cy - .2, .7, .7, 50, 12, P['roof'], .22)
            cyl(sc, x + 1.9, y + .3, .14, 0, 55, P['brick']); smoke(sc, x + 1.9, y + .3, 57, None)
    elif cul == 'mide':
        if era == 0:   # ziggurat
            z = 0
            for t in range(3):
                bw = s * (1.0 - t * .25)
                box(sc, cx - bw / 2, cy - bw / 2, bw, bw, 11, z, P['mud'] if t % 2 == 0 else P['wall2'])
                z += 11
            box(sc, cx - .25, cy - .25, .5, .5, 10, z, P['wall']); dome(sc, cx, cy, .2, z + 10, P['accent'])
        elif era == 1:  # mosque
            box(sc, x + .1, y + .1, s - .2, s - .2, 20 * k, 0, P['wall'], win=((40, 100, 120), 1, 3))
            dome(sc, cx, cy, s * .38, 20 * k, P['roof'], 1.0)
            for mx, my in ((x - .1, y - .1), (x + s - .1, y + s - .1)):
                cyl(sc, mx + .1, my + .1, .13, 0, 52 * k, P['wall']); cone(sc, mx + .1, my + .1, .17, 52 * k, 14, P['accent'])
        else:           # grand mosque (gold) + clock tower
            box(sc, x, y, s, s, 22, 0, P['wall'], win=((40, 100, 120), 2, 3))
            dome(sc, cx, cy, s * .4, 22, P['roof2'], 1.0)
            for mx, my in ((x - .1, y - .1), (x + s, y + s), (x + s, y - .1)):
                cyl(sc, mx + .1, my + .1, .12, 0, 62, P['wall']); cone(sc, mx + .1, my + .1, .16, 62, 16, P['roof2'])
    elif cul == 'medi':
        if era == 0:   # temple: steps, columns, pediment
            box(sc, x, y + .1, s * 1.1, s * .8, 3, 0, P['wall2'])
            colonnade(sc, x + .12, y + .15, s * 1.1 - .24, 3, 18, 6, P['stone'])
            box(sc, x + .25, y + .3, s * 1.1 - .5, s * .4, 18, 3, P['wall'])
            colonnade(sc, x + .12, y + .1 + s * .8 - .14, s * 1.1 - .24, 3, 18, 6, P['stone'])
            box(sc, x + .05, y + .1, s * 1.1 - .1, s * .8, 3, 21, P['wall2'])
            gable(sc, x + .05, y + .1, s * 1.1 - .1, s * .8, 24, 9, P['roof'], P['wall'], 'y', .04)
        elif era == 1:  # amphitheatre
            rr = s * .6; hh = 20 * k
            cyl(sc, cx, cy, rr, 0, hh, P['stone'])
            for tier in range(2):
                z0 = 3 + tier * 8.5
                for i in range(12):
                    a = -math.pi / 4 + (i + .5) * math.pi / 12
                    a1, a2 = a - math.pi / 12 * .3, a + math.pi / 12 * .3
                    sc.poly([(cx + rr * math.cos(a1), cy + rr * math.sin(a1), z0), (cx + rr * math.cos(a2), cy + rr * math.sin(a2), z0),
                             (cx + rr * math.cos(a2), cy + rr * math.sin(a2), z0 + 6), (cx + rr * math.cos(a1), cy + rr * math.sin(a1), z0 + 6)], (86, 70, 58), 0.8)
            sc.poly(ellipse_pts(cx, cy, hh, rr * .72, 0, math.pi * 2, 24), (222, 200, 150))
        else:           # neoclassical hall with colonnade, dome and a chimney
            box(sc, x, y + .2, s * 1.2, s * .8, 22, 0, P['stone'], win=((60, 80, 110), 2, 5))
            colonnade(sc, x + .1, y + .2 + s * .8, s * 1.2 - .2, 0, 22, 5, P['wall'])
            gable(sc, x, y + .2, s * 1.2, s * .8, 22, 9, P['roof'], P['wall'], 'y')
            dome(sc, x + s * .6, y + .2 + s * .35, .3, 31, (110, 170, 150), .9)
            cyl(sc, x + s * 1.35, y + .3, .14, 0, 52, P['brick']); smoke(sc, x + s * 1.35, y + .3, 54, None)
    else:  # meso
        if era == 0:
            z = 0
            for t in range(4):
                bw = s * (1.05 - t * .22)
                box(sc, cx - bw / 2, cy - bw / 2, bw, bw, 10, z, P['stone'] if t % 2 == 0 else P['wall2'])
                sc.poly([(cx - .12, cy + bw / 2, z), (cx + .12, cy + bw / 2, z), (cx + .12, cy + bw / 2, z + 10), (cx - .12, cy + bw / 2, z + 10)], shade(P['wall'], 1.1))
                z += 10
            box(sc, cx - .22, cy - .22, .44, .44, 9, z, P['stone']); pyramid(sc, cx - .22, cy - .22, .44, .44, z + 9, 8, P['thatch'], .06)
        elif era == 1:
            z = 0
            for t in range(5):
                bw = s * (1.2 - t * .2)
                box(sc, cx - bw / 2, cy - bw / 2, bw, bw, 9, z, P['stone'] if t % 2 == 0 else P['wall2'])
                sc.poly([(cx - .14, cy + bw / 2, z), (cx + .14, cy + bw / 2, z), (cx + .14, cy + bw / 2, z + 9), (cx - .14, cy + bw / 2, z + 9)], shade(P['wall'], 1.12))
                z += 9
            box(sc, cx - .3, cy - .3, .6, .6, 12, z, P['wall']); pyramid(sc, cx - .3, cy - .3, .6, .6, z + 12, 12, P['accent'], .1)
        else:           # colonial cathedral
            box(sc, x, y + .3, s * 1.1, s * .8, 24, 0, (240, 232, 214), win=(P['stone'], 1, 4))
            gable(sc, x, y + .3, s * 1.1, s * .8, 24, 10, P['roof'], (240, 232, 214), 'x')
            for tx in (x, x + s * 1.1 - .45):
                box(sc, tx, y + .45, .45, .5, 44, 0, (240, 232, 214), win=(P['stone'], 1, 1)); pyramid(sc, tx, y + .45, .45, .5, 44, 16, P['roof'], .04)


def afri_house(sc, era, x, y, w, d, h, r):
    P = PAL['afri']
    cx, cy = x + w / 2, y + d / 2
    rad = min(w, d) * .5
    if era == 0 or (era == 1 and r.random() < .3):
        cyl(sc, cx, cy, rad * .92, 0, h * .75, P['mud']); cone(sc, cx, cy, rad * 1.22, h * .75, h * .9, P['thatch'])
    elif era == 1:
        box(sc, x, y, w, d, h, 0, P['wall'], win=((60, 40, 30), 1, 2))
        for bx, by in ((x, y), (x + w - .1, y), (x, y + d - .1), (x + w - .1, y + d - .1)):
            pyramid(sc, bx, by, .1, .1, h, 5, P['wall2'])
    else:
        col = r.choice([(228, 204, 156), (216, 152, 104), (238, 232, 216), (200, 170, 120)])
        box(sc, x, y, w, d, h, 0, col, win=((70, 60, 60), max(1, int(h // 11)), 2))
        gable(sc, x, y, w, d, h, h * .25, P['roof2'], col, r.choice('xy'), .08)

def afri_landmark(sc, era, size, x, y, s):
    P = PAL['afri']
    cx, cy = x + s / 2, y + s / 2
    k = {0: .9, 1: 1.0, 2: 1.15}[size]
    if era == 0:   # great hall + conical tower
        cyl(sc, cx - .15, cy + .15, s * .42, 0, 12, P['mud']); cone(sc, cx - .15, cy + .15, s * .55, 12, 22, P['thatch'])
        cyl(sc, x + s * .95, y + .35, .3, 0, 38 * k, P['stone']); cone(sc, x + s * .95, y + .35, .34, 38 * k, 10, P['stone'])
    else:          # mud-brick mosque with spiked towers
        col = P['wall'] if era == 1 else P['accent']
        box(sc, x, y + .2, s * 1.15, s * .85, 22 * k, 0, col, win=((60, 40, 30), 1, 4))
        for i in range(4):
            tx = x + .05 + i * (s * 1.15 - .4) / 3
            box(sc, tx, y + s * .85 + .05, .32, .22, 32 * k, 0, col); pyramid(sc, tx, y + s * .85 + .05, .32, .22, 32 * k, 12, shade(col, .92), .0)
            for j in range(3):
                box(sc, tx - .05, y + s * .85 + .12, .05, .05, 2, 7 + j * 7, P['wood'])
        box(sc, x + s * .3, y + .35, .55, .55, 44 * k, 22 * k, col); pyramid(sc, x + s * .3, y + .35, .55, .55, 66 * k, 14, shade(col, .92))
        if era == 2:
            box(sc, x + s * 1.2, y + .05, .4, .4, 46, 0, P['brick'], win=((240, 220, 150), 2, 1)); pyramid(sc, x + s * 1.2, y + .05, .4, .4, 46, 14, P['roof2'], .05)

GLASS = [(118, 160, 192), (136, 170, 184), (98, 140, 172), (150, 176, 196)]

def modern_house(sc, cul, x, y, w, d, h, r):
    P = PAL[cul]
    if r.random() < .4:     # low/mid-rise with local roof
        col = r.choice(PASTELS + [(236, 236, 236)])
        hh = h * .55
        box(sc, x, y, w, d, hh, 0, col, win=((90, 130, 170), max(1, int(hh // 10)), 2))
        if cul == 'euro': gable(sc, x, y, w, d, hh, hh * .4, P['roof'], col, r.choice('xy'))
        elif cul == 'asia': pagoda_roof(sc, x, y, w, d, hh, hh * .45, P['roof'], .14)
        elif cul == 'meso': hip(sc, x, y, w, d, hh, hh * .3, P['roof'], .06)
        elif cul == 'afri': gable(sc, x, y, w, d, hh, hh * .3, P['roof2'], col, r.choice('xy'), .08)
        elif cul == 'medi': hip(sc, x, y, w, d, hh, hh * .28, P['roof'], .08)
        else: box(sc, x - .03, y - .03, w + .06, d + .06, 2.5, hh, P['wall2'])
    else:                    # glass / concrete tower
        glass = r.choice(GLASS)
        hh = min(h * r.uniform(1.4, 2.3), 62)
        box(sc, x, y, w, d, hh, 0, glass, win=((206, 228, 244), max(2, int(hh // 6)), 3))
        if hh > 38 and r.random() < .6:
            box(sc, x + w * .15, y + d * .15, w * .7, d * .7, hh * .25, hh, shade(glass, .9), win=((206, 228, 244), 3, 2))
            hh += hh * .25
        box(sc, x + w * .25, y + d * .25, w * .3, d * .3, 5, hh, (176, 178, 184))

def modern_landmark(sc, cul, size, x, y, s):
    P = PAL[cul]
    k = {0: .85, 1: 1.0, 2: 1.15}[size]
    cx, cy = x + s / 2 + .1, y + s / 2
    box(sc, x, y + .15, s * 1.2, s * .85, 9, 0, (216, 216, 222), win=((120, 160, 190), 1, 5))
    z = 9; th = 20 * k
    for t in range(3):
        bw = s * .62 * (1 - .2 * t)
        box(sc, cx - bw / 2, cy - bw / 2, bw, bw, th, z, GLASS[t], win=((208, 230, 246), max(2, int(th // 6)), 3))
        z += th
    bw = s * .62 * .6
    if cul == 'euro':
        pyramid(sc, cx - bw / 2, cy - bw / 2, bw, bw, z, 26, (190, 195, 205), .0)
    elif cul == 'asia':
        pagoda_roof(sc, cx - bw / 2, cy - bw / 2, bw, bw, z, 18, P['roof'], .35)
    elif cul == 'mide':
        dome(sc, cx, cy, bw * .5, z, (214, 176, 70), 1.0)
        for mx, my in ((x + s * 1.1, y + .2), (x + .05, y + s * .95)):
            cyl(sc, mx, my, .1, 0, 50 * k, (236, 232, 220)); cone(sc, mx, my, .13, 50 * k, 12, (214, 176, 70))
    elif cul == 'meso':
        for t in range(2):
            w2 = bw * (1 - .3 * t); box(sc, cx - w2 / 2, cy - w2 / 2, w2, w2, 8, z, P['stone']); z += 8
        pyramid(sc, cx - bw * .2, cy - bw * .2, bw * .4, bw * .4, z, 12, P['accent'], .04)
    elif cul == 'medi':
        box(sc, cx - bw * .45, cy - bw * .45, bw * .9, bw * .9, 6, z, P['wall'])
        dome(sc, cx, cy, bw * .4, z + 6, (110, 170, 150), .9)
    else:
        for ix in (-1, 1):
            for iy in (-1, 1):
                pyramid(sc, cx + ix * bw * .38 - .06, cy + iy * bw * .38 - .06, .12, .12, z, 10, P['stone'])
        pyramid(sc, cx - bw * .3, cy - bw * .3, bw * .6, bw * .6, z, 9, (200, 200, 205))
    box(sc, cx - .02, cy - .02, .05, .05, 14, z + 12, (190, 190, 195))

# ---------------------------------------------------------------- walls
def wall_line(sc, cul, era, x0, y0, x1, y1, gate=None):
    P = PAL[cul]
    horiz = abs(y1 - y0) < 1e-6
    h = 15 if era == 0 else 19
    t = .16
    if era == 0 and cul != 'medi':   # palisade (Mediterranean: stone wall even in the ancient era)
        n = int(abs((x1 - x0) + (y1 - y0)) / .2)
        for i in range(n):
            f = i / n
            px, py = x0 + (x1 - x0) * f, y0 + (y1 - y0) * f
            if gate and abs((px if horiz else py) - gate) < .75: continue
            box(sc, px, py, .13, .13, h, 0, P['wood']); pyramid(sc, px, py, .13, .13, h, 5, P['wood'])
    else:
        col = P['stone']
        segs = [(x0, x1)] if not gate else [(x0, gate - .7), (gate + .7, x1)]
        for a, b in segs:
            if b - a <= 0: continue
            if horiz:
                box(sc, a, y0 - t / 2, b - a, t, h, 0, col)
            else:
                box(sc, x0 - t / 2, a, t, b - a, h, 0, col)

def tower(sc, cul, x, y):
    P = PAL[cul]
    if cul == 'afri':
        box(sc, x - .28, y - .28, .56, .56, 26, 0, P['stone'], win=((60, 40, 30), 1, 1)); pyramid(sc, x - .2, y - .2, .4, .4, 26, 12, P['stone']); return
    if cul == 'euro':
        cyl(sc, x, y, .3, 0, 28, P['stone']); cone(sc, x, y, .38, 28, 18, P['roof'])
    elif cul == 'asia':
        box(sc, x - .28, y - .28, .56, .56, 24, 0, P['stone']); pagoda_roof(sc, x - .28, y - .28, .56, .56, 24, 14, P['roof'], .18)
    elif cul == 'mide':
        cyl(sc, x, y, .3, 0, 28, P['stone']); dome(sc, x, y, .3, 28, P['roof2'], .8)
    elif cul == 'medi':
        box(sc, x - .28, y - .28, .56, .56, 26, 0, P['stone']); hip(sc, x - .28, y - .28, .56, .56, 26, 10, P['roof2'], .06)
    else:
        box(sc, x - .28, y - .28, .56, .56, 22, 0, P['stone']); pyramid(sc, x - .28, y - .28, .56, .56, 22, 10, P['thatch'], .08)

def tree(sc, x, y, cul):
    if cul == 'afri':
        xs, ys = sc.P(x, y, 0); xs /= SS; ys /= SS
        sc.d.polygon([((xs - 3) * SS, ys * SS), ((xs + 3) * SS, ys * SS), ((xs + 1.5) * SS, (ys - 13) * SS), ((xs - 1.5) * SS, (ys - 13) * SS)], fill=(110, 84, 60, 255))
        sc.d.ellipse([(xs - 11) * SS, (ys - 22) * SS, (xs + 11) * SS, (ys - 11) * SS], fill=(120, 140, 62, 255), outline=(70, 90, 40, 255))
        return
    if cul == 'medi':   # cypress and olive
        xs, ys = sc.P(x, y, 0); xs /= SS; ys /= SS
        cypress = (int(x * 10) + int(y * 10)) % 2 == 0
        col = (46, 96, 58) if cypress else (128, 150, 96)
        sc.d.rectangle([(xs - 1) * SS, (ys - 6) * SS, (xs + 1) * SS, ys * SS], fill=(90, 62, 40, 255))
        box_ = [(xs - 4) * SS, (ys - 30) * SS, (xs + 4) * SS, (ys - 4) * SS] if cypress else [(xs - 8) * SS, (ys - 17) * SS, (xs + 8) * SS, (ys - 5) * SS]
        sc.d.ellipse(box_, fill=col + (255,), outline=shade(col, .6) + (255,))
        return
    xs, ys = sc.P(x, y, 0); xs /= SS; ys /= SS
    pal = (60, 120, 60) if cul != 'mide' else (110, 140, 70)
    sc.d.rectangle([(xs - 1) * SS, (ys - 7) * SS, (xs + 1) * SS, ys * SS], fill=(90, 62, 40, 255))
    for i, (dx, dy, r) in enumerate(((0, -12, 7), (-4, -9, 5), (4, -9, 5))):
        sc.d.ellipse([(xs + dx - r) * SS, (ys + dy - r) * SS, (xs + dx + r) * SS, (ys + dy + r) * SS],
                     fill=shade(pal, 1.0 + .08 * i) + (255,), outline=shade(pal, .6) + (255,))

# ---------------------------------------------------------------- city
def city(cul, era, size, seed=1):
    r = random.Random(seed * 1000 + zlib.crc32(f'{cul}{era}{size}'.encode()) % 997)
    P = dict(PAL[cul])
    if era == 3: P['paving'] = (142, 144, 150)
    sc = Scene()
    # ground slab
    for (a, b, z) in [((0, N, 0), (N, N, 0), -7)]:
        pass
    sc.poly([(0, N, 0), (N, N, 0), (N, N, -8), (0, N, -8)], shade(P['ground'], .6))
    sc.poly([(N, N, 0), (N, 0, 0), (N, 0, -8), (N, N, -8)], shade(P['ground'], .45))
    sc.poly([(0, 0, 0), (N, 0, 0), (N, N, 0), (0, N, 0)], P['ground'])
    for _ in range(90):
        gx, gy = r.uniform(.2, N - .2), r.uniform(.2, N - .2)
        x, y = sc.P(gx, gy, 0)
        sc.d.ellipse([x - 3, y - 1.5, x + 3, y + 1.5], fill=shade(P['ground'], r.choice((.9, 1.08))) + (255,))
    rad = {0: 2.4, 1: 3.0, 2: 3.55}[size]
    c = N / 2
    # paved footprint
    fp = rad + .3
    sc.poly([(c - fp, c - fp, 0), (c + fp, c - fp, 0), (c + fp, c + fp, 0), (c - fp, c + fp, 0)], shade(P['paving'], .96), .85)
    # streets
    sc.poly([(c - .18, c - fp, 0), (c + .18, c - fp, 0), (c + .18, c + fp, 0), (c - .18, c + fp, 0)], shade(P['paving'], 1.1), 1.0)
    sc.poly([(c - fp, c - .18, 0), (c + fp, c - .18, 0), (c + fp, c + .18, 0), (c - fp, c + .18, 0)], shade(P['paving'], 1.1), 1.0)

    items = []
    # landmark
    ls = 1.6 if size == 0 else 1.8
    lx = c - ls / 2 - (.1 if size else 0)
    items.append((lx + ls + lx + ls, lambda: landmark(sc, cul, era, size, lx, lx, ls)))
    # lots
    hmul = {0: 1.05, 1: 1.2, 2: 1.4}[size]
    base_h = {0: 11, 1: 19, 2: 26, 3: 24}[era]
    cells = []
    for i in range(N):
        for j in range(N):
            gx, gy = i + .5, j + .5
            dist = math.hypot(gx - c, gy - c)
            if dist > rad or abs(gx - c) < .75 or abs(gy - c) < .75 and False: continue
            if abs(gx - c) < .5 or abs(gy - c) < .5: continue          # streets
            if abs(gx - c) < ls / 2 + .55 and abs(gy - c) < ls / 2 + .55: continue  # landmark
            cells.append((i, j, dist))
    for i, j, dist in cells:
        w = r.uniform(.62, .86); d = r.uniform(.62, .86)
        x = i + (1 - w) / 2 + r.uniform(-.05, .05); y = j + (1 - d) / 2 + r.uniform(-.05, .05)
        centr = 1.0 + max(0, (rad - dist) / rad) * (.55 if era >= 2 else .25)
        h = base_h * hmul * r.uniform(.8, 1.1) * centr
        items.append((x + w + y + d, (lambda x=x, y=y, w=w, d=d, h=h: house(sc, cul, era, x, y, w, d, h, r))))
    # trees outside
    for _ in range(14 if era < 2 else 8):
        gx, gy = r.uniform(.3, N - .3), r.uniform(.3, N - .3)
        if max(abs(gx - c), abs(gy - c)) < rad + .95: continue
        items.append((gx + gy + .01, lambda gx=gx, gy=gy: tree(sc, gx, gy, cul)))
    # walls
    walled = era < 2
    wr = rad + .75
    if walled:
        lo, hi = c - wr, c + wr
        wall_line(sc, cul, era, lo, lo, hi, lo); wall_line(sc, cul, era, lo, lo, lo, hi)
    items.sort(key=lambda t: t[0])
    for _, fn in items: fn()
    if walled:
        if era == 1:
            tower(sc, cul, lo, lo)
        # mid towers (middle layer) then front
        wall_line(sc, cul, era, lo, hi, hi, hi, gate=c)
        wall_line(sc, cul, era, hi, lo, hi, hi)
        if era == 1:
            tower(sc, cul, hi, lo); tower(sc, cul, lo, hi)
            if size == 2:
                tower(sc, cul, c - 1.0, hi); tower(sc, cul, c + 1.0, hi)
            tower(sc, cul, hi, hi)
    if era == 2 and size >= 1:
        # smoke from factory chimneys on landmark drawn in landmark()
        pass
    out = sc.img.resize((CW, CH), Image.LANCZOS)
    return out

NAMES = {'euro': 'European', 'asia': 'East Asian', 'mide': 'Middle Eastern', 'meso': 'Mesoamerican', 'afri': 'African', 'medi': 'Mediterranean'}
ERAS = ['Ancient', 'Medieval', 'Industrial', 'Modern']
SIZES = ['Small city', 'City', 'Metropolis']

def sheet(cul, seed=1):
    pad = 26
    W, H = CW * 3, CH * 4 + pad
    im = Image.new('RGBA', (W, H), (40, 44, 52, 255))
    d = ImageDraw.Draw(im)
    f = ImageFont.load_default(size=16)
    d.text((10, 4), NAMES[cul], fill=(240, 240, 240), font=f)
    for e in range(4):
        for s in range(3):
            c = city(cul, e, s, seed)
            im.alpha_composite(c, (s * CW, pad + e * CH))
            d.text((s * CW + 8, pad + e * CH + 6), f'{ERAS[e]} / {SIZES[s]}', fill=(200, 205, 215), font=ImageFont.load_default(size=12))
    return im

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    seed = int(sys.argv[2]) if len(sys.argv) > 2 else 1
    for cul in NAMES:
        sheet(cul, seed).convert('RGB').save(f'{out}/city_{cul}.png')
    print('done')
