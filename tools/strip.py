"""The 顓臾山人 seal as one narrow column in 白文: characters cut out of a solid red face.

Drawn for the strip after the widget's square seal. Strokes turn in round shoulders. Characters sit close by
nesting, a stem or peak rising into the space left by the one above, but no stroke runs on into the next character.
"""
import math
import random
import re

WIDTH, HEIGHT = 400, 2270
CUT = 26  # width of a cut

STROKES = {
    '顓': ['M52 76L54 126Q58 168 96 168L136 168Q176 168 178 126L180 76', 'M116 48L116 330', 'M48 250L184 250',
          'M50 588L52 396Q56 330 104 330L128 330Q178 330 180 396L182 548', 'M94 552L95 446Q98 398 116 398Q136 398 138 446L139 552',
          'M220 62L352 62', 'M286 62L286 118', 'M228 200L228 156Q228 118 264 118L312 118Q348 118 348 156L348 324Q348 362 312 362L264 362Q228 362 228 324L228 200',
          'M228 200L348 200', 'M228 281L348 281', 'M262 362Q262 420 242 452Q224 480 224 552',
          'M312 362Q314 408 338 428Q360 450 336 470Q296 486 288 512Q282 560 350 566'],
    '臾': ['M54 646Q48 740 50 796Q54 838 92 836Q136 830 158 808', 'M52 722Q98 722 124 700Q146 680 146 634', 'M94 778Q130 772 156 748',
          'M346 634Q352 740 350 796Q346 838 308 836Q264 830 242 808', 'M348 722Q302 722 276 700Q254 680 254 626', 'M306 778Q270 772 244 748',
          'M200 606L200 898',
          'M50 1128Q46 1010 64 954Q82 900 136 898L286 898Q344 900 346 934Q344 966 292 972Q212 976 162 988Q126 1004 156 1024Q200 1036 262 1040Q334 1048 350 1128'],
    '山': ['M58 1204Q54 1340 62 1426Q74 1498 136 1500L264 1500Q326 1498 338 1426Q346 1340 342 1204', 'M200 1098L200 1376',
          'M200 1372Q164 1420 110 1474', 'M200 1372Q236 1420 290 1474'],
    '人': ['M50 1560Q98 1566 110 1618Q134 1740 116 1920Q100 2090 54 2222',
          'M108 1622L286 1622Q342 1624 344 1664Q342 1704 292 1710L230 1718Q186 1726 186 1764Q188 1800 232 1806Q302 1814 324 1880Q346 1970 350 2222'],
}


def walk(d, step):
    """Evenly spaced points along a path of absolute M, L, Q and C commands."""
    raw = []
    for cmd, args in re.findall(r'([MLQC])([^MLQC]*)', d):
        n = list(map(float, args.split()))
        pts = ([raw[-1]] if raw else []) + list(zip(n[::2], n[1::2]))
        if cmd == 'M':
            raw.append(pts[-1])
            continue
        for i in range(1, 41):
            t, p = i / 40, pts
            while len(p) > 1:
                p = [(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) for a, b in zip(p, p[1:])]
            raw.append(p[0])
    out, carried = [raw[0]], 0.
    for a, b in zip(raw, raw[1:]):
        length = math.dist(a, b)
        at = step - carried
        while at <= length and length:
            out.append((a[0] + (b[0] - a[0]) * at / length, a[1] + (b[1] - a[1]) * at / length))
            at += step
        carried = length - (at - step)
    return out + [raw[-1]] if math.dist(out[-1], raw[-1]) > 2 else out


def cut(d, rnd):
    """One stroke as short knife facets, its two edges wandering separately, with rounded ends."""
    p = walk(d, 15)
    left, right, lean = [], [], [0., 0.]
    for i, (x, y) in enumerate(p):
        a, b = p[max(i - 1, 0)], p[min(i + 1, len(p) - 1)]
        size = math.dist(a, b) or 1
        nx, ny = (a[1] - b[1]) / size, (b[0] - a[0]) / size
        for side, edge in enumerate((left, right)):
            lean[side] = lean[side] * .6 + rnd.gauss(0, 1.5)
            if rnd.random() < .035:
                lean[side] += rnd.choice((-4, 5))  # the knife slips or the stone chips
            r = (CUT / 2 + max(-4, min(5, lean[side]))) * (1 if side else -1)
            edge.append((x + nx * r, y + ny * r))

    def cap(tip, before, start, end):
        """Three facets round the tip."""
        size = math.dist(tip, before) or 1
        ux, uy = (tip[0] - before[0]) / size, (tip[1] - before[1]) / size
        mid = (start[0] + end[0]) / 2, (start[1] + end[1]) / 2
        return [(mid[0] + (q[0] - mid[0]) * k + ux * CUT * r, mid[1] + (q[1] - mid[1]) * k + uy * CUT * r)
                for q, k, r in ((start, .78, .27), (start, .3, .42), (end, .3, .42), (end, .78, .27))]

    outline = left + cap(p[-1], p[-2], left[-1], right[-1]) + right[::-1] + cap(p[0], p[1], right[0], left[0])
    return 'M' + 'L'.join(f'{x:.1f} {y:.1f}' for x, y in outline) + 'Z'


def face(rnd):
    """The worn outline of the stone, its corners rubbed round."""
    m, r = 8, 46
    x1, y1 = WIDTH - m, HEIGHT - m
    path = (f'M{m + r} {m}L{x1 - r} {m}Q{x1} {m} {x1} {m + r}L{x1} {y1 - r}Q{x1} {y1} {x1 - r} {y1}'
            f'L{m + r} {y1}Q{m} {y1} {m} {y1 - r}L{m} {m + r}Q{m} {m} {m + r} {m}')
    pts = []
    for x, y in walk(path, 20):
        bite = abs(rnd.gauss(0, 1.8)) + (rnd.uniform(4, 10) if rnd.random() < .05 else 0)
        dx, dy = WIDTH / 2 - x, max(-1, min(1, (HEIGHT / 2 - y) / (HEIGHT / 2 - 60))) ** 9 * 200
        size = math.hypot(dx, dy) or 1
        pts.append(f'{x + dx / size * bite:.1f} {y + dy / size * bite:.1f}')
    return 'M' + 'L'.join(pts) + 'Z'


def svg():
    rnd = random.Random(26)
    cuts = ''.join(f'<path d="{cut(d, rnd)}"/>' for name in STROKES for d in STROKES[name])
    return (f'<svg class="strip" viewBox="0 0 {WIDTH} {HEIGHT}" role="img" aria-label="顓臾山人"><path fill="var(--red)" d="{face(rnd)}"/>'
            f'<g fill="var(--carved)">{cuts}</g></svg>')
