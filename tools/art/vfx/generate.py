#!/usr/bin/env python3
"""Generates runemagic VFX sprites per docs/VFX.md section 13 and docs/VFX-PASS2.md. No dependencies.
Animated sprites are vertical strips. Grayscale (tinted in code) unless marked colour.
Usage: python3 -I tools/art/vfx/generate.py <assets/runemagic/textures/vfx dir>"""
import math, os, random, struct, sys, zlib

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
TAU = 2 * math.pi

def clamp(v, a=0.0, b=1.0): return max(a, min(b, v))
def hexc(h): return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))
def gray(v, a):
    a = clamp(a); v = clamp(v)
    if a < 0.08: return (0, 0, 0, 0)
    g = round(round(v * 4) / 4 * 255)          # 5 value steps: pixel-art ramp
    return (g, g, g, round(round(a * 5) / 5 * 255))
def col(c, a=1.0, f=1.0): return tuple(min(255, round(x * f)) for x in c) + (round(clamp(a) * 255),)

def save(name, w, h, fn, frames=1):
    """fn(x, y, frame) -> rgba, x/y are pixel coords within one frame"""
    raw = bytearray()
    for f in range(frames):
        for y in range(h):
            raw.append(0)
            for x in range(w): raw += bytes(fn(x, y, f))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    with open(os.path.join(OUT, name + ".png"), "wb") as out:
        out.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h * frames, 8, 6, 0, 0, 0))
                  + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b""))

def uv(x, y, n):
    return (x + .5) / n * 2 - 1, (y + .5) / n * 2 - 1
def dither(x, y): return ((x + 2 * y) % 4) / 4 * 0.3

def flame(x, y, f):
    u, v = uv(x, y, 16); t = (v + 1) / 2; p = f / 8 * TAU
    u -= 0.22 * math.sin(p + t * 4) * (1 - t)
    w = 0.62 * math.sin(clamp(t) ** 0.75 * math.pi) * (0.9 + 0.1 * math.sin(p * 2 + 1))
    d = 1 - abs(u) / max(w, .01)
    return gray(0.35 + d * t * 1.3, 1 if d > 0 else 0)
save("flame_lick", 16, 16, flame, 8)

def twinkle(x, y, f):
    u, v = uv(x, y, 8); s = [0.55, 0.85, 1.0, 0.7][f]
    d = (abs(u) + abs(v)) / s
    return gray(1.3 - d, 1.2 - d)
save("ember", 8, 8, twinkle, 4)

def puff(x, y, f):
    u, v = uv(x, y, 16); r = 0.45 + f * 0.07; a = math.atan2(v, u)
    d = math.hypot(u, v) / (r * (1 + 0.18 * math.sin(a * 5 + f)))
    return gray(0.85 - 0.35 * d - 0.2 * v, (1.15 - d - dither(x, y)) * (1 - f / 11) * 2)
save("smoke_puff", 16, 16, puff, 8)
def steam(x, y, f):
    u, v = uv(x, y, 16); best = 9
    for i in range(4):
        a = i * TAU / 4 + f * 0.2; o = 0.22 + f * 0.035
        best = min(best, math.hypot(u - o * math.cos(a), v - o * math.sin(a)) / (0.42 + f * 0.02))
    return gray(1.05 - 0.35 * best, (1.2 - best - dither(x, y)) * (1 - f / 12) * 2)
save("steam_puff", 16, 16, steam, 8)

def shard(x, y, f):
    u, v = uv(x, y, 16); a = f * math.pi / 4
    p, q = u * math.cos(a) + v * math.sin(a), -u * math.sin(a) + v * math.cos(a)
    d = abs(p) / 0.38 + abs(q) / 0.95
    if d > 1: return (0, 0, 0, 0)
    return gray(1.0 if d > 0.78 else (0.75 if p < 0 else 0.5), 1 if d > 0.78 else 0.75)
save("ice_shard", 16, 16, shard, 4)

def mote(x, y, f):
    u, v = uv(x, y, 8)
    d = math.hypot(u, v) if f else min(abs(u) * 3 + abs(v), abs(v) * 3 + abs(u))
    return gray(1.3 - d, 1.25 - d)
save("frost_mote", 8, 8, mote, 2)
def life(x, y, f):
    u, v = uv(x, y, 8); arm = min(abs(u), abs(v)); l = max(abs(u), abs(v))
    on = arm < 0.3 and l < (0.95 if f else 0.7)
    return gray(1.2 - l * 0.6, 1 if on else 0)
save("life_mote", 8, 8, life, 2)

rng = random.Random(7)
cracks = [(rng.uniform(0, TAU), rng.uniform(.35, .7)) for _ in range(9)]
def crust(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); a = math.atan2(v, u)
    if 0.72 < r < 0.96: return gray(0.75 + 0.25 * math.sin(a * 13), 0.8 - dither(x, y))
    for ca, start in cracks:
        da = (a - ca - 0.12 * math.sin(r * 14) + math.pi) % TAU - math.pi
        if start < r < 0.75 and abs(da) * r < 0.04: return gray(1, 0.8)
    return (0, 0, 0, 0)
save("frost_crust", 32, 32, crust)

save("spark_streak", 8, 8, lambda x, y, f: gray((x + 1) / 8 + .2, (x + 1) / 7 if y in (3, 4) else 0))
save("shockwave_ring", 32, 32, lambda x, y, f: (lambda r: gray(1, 1 - abs(r - .9) / .1))(math.hypot(*uv(x, y, 32))))
save("ground_glow", 32, 32, lambda x, y, f: (lambda r: gray(1, (1 - r) ** 1.6 if r < 1 else 0))(math.hypot(*uv(x, y, 32))))

def pebble(x, y, f):
    u, v = uv(x, y, 8); a = math.atan2(v, u)
    d = math.hypot(u, v) / (0.75 + 0.2 * math.sin(a * (2 + f) + f))
    return gray(0.65 - 0.3 * (u + v), 1 if d < 1 else 0)
save("pebble", 8, 8, pebble, 4)

def bitmap(rows, fn):
    return lambda x, y, f: fn(rows[y][x], f)
crackrows = ["...#....", "...#....", "..#.....", "..##....", "...##.#.", "....##..", "....#...", "...#...."]
save("armour_crack", 8, 8, bitmap(crackrows, lambda c, f: gray(.25, 1 if c == "#" else 0)))

STONE = hexc("8b8d86")
def plate(x, y, f):
    if not (1 <= x <= 14 and 2 <= y <= 13) or (x in (1, 14) and y in (2, 13)): return (0, 0, 0, 0)
    k = 1.2 if x == 1 or y == 2 else .6 if x == 14 or y == 13 else .88 + ((x * 7 + y * 5) % 5) * .06
    return col(STONE, 1, k)
save("stone_plate", 16, 16, plate)

def leaf(x, y, f):
    u, v = uv(x, y, 8); a = f * math.pi / 4
    p, q = u * math.cos(a) + v * math.sin(a), -u * math.sin(a) + v * math.cos(a)
    d = (p / 0.55) ** 2 + (q / 1.0) ** 2
    return gray(.55 if abs(p) < .15 else .9, 1 if d < 1 else 0)
save("leaf", 8, 8, leaf, 4)

def swirl(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); a = math.atan2(v, u)
    if r > 1: return (0, 0, 0, 0)
    s = math.cos(2 * a + r * 7 - f / 8 * TAU)          # 2 arms, loops over 8 frames
    if r > 0.88: return gray(1, (1 - r) * 6)
    return gray(.25 if s > 0 else 0, (0.95 if s > 0 else 0.6) * (1 - r * .5))
save("void_swirl", 32, 32, swirl, 8)

def rift(x, y, f):
    u, v = uv(x, y, 16); w = [.08, .2, .38, .5, .3, .12][f]
    u -= 0.12 * math.sin(v * 5)
    d = abs(u) / (w * math.sqrt(max(0, 1 - v * v)) + .001)
    if d > 1.45: return (0, 0, 0, 0)
    return gray(1, .9) if d > 1 else gray(0, 1)
save("rift", 16, 16, rift, 6)

BRASS = [hexc(c) for c in ("FFE9A3", "E7B957", "B3802F", "6E4A1C")]
ANDES = [hexc(c) for c in ("A9A99D", "7E7F76", "55564F")]
def cog_at(u, v, teeth, r_out, r_in, rot=0):
    a = math.atan2(v, u)
    return r_out if math.cos((a - rot) * teeth) > 0 else r_in

def silence(x, y, f):
    u, v = uv(x, y, 16); r = math.hypot(u, v); rot = f * 0.06
    a = (math.atan2(v, u) - rot) % TAU
    ro = cog_at(u, v, 8, .98, .72, rot)
    if a < TAU / 8 * .5 or a > TAU - TAU / 16: ro = .72   # missing tooth
    if r > ro or r < .28: return (0, 0, 0, 0)
    if abs(u - v * .5 - .12 * math.sin(v * 9)) < .09 and v > 0: return col(hexc("2b2622"))
    return col(BRASS[min(3, int((u + v + 2) / 1.01))])
save("silence_cog", 16, 16, silence, 4)

def pip(x, y, f):
    u, v = uv(x, y, 8); r = math.hypot(u, v)
    return gray(1, 1 if .25 < r < cog_at(u, v, 6, 1.05, .72) else 0)
save("mark_pip", 8, 8, pip)
def sealed(x, y, f):
    u, v = uv(x, y, 8); r = math.hypot(u, v)
    if r > cog_at(u, v, 6, 1.05, .78): return (0, 0, 0, 0)
    return gray(.25 if (x + y) % 3 == 0 or (x - y) % 3 == 0 else .9, 1)
save("sealed_icon", 8, 8, sealed)

def trap(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v)
    if .9 < r < 1: return gray(1, .9)
    if .28 < r < cog_at(u, v, 10, .76, .6): return gray(.75, .75)
    return (0, 0, 0, 0)
save("trap_glyph", 32, 32, trap)

def beam(sig):
    def fn(x, y, f):
        u = (x + .5) / 16 * 2 - 1
        wave = 0.88 + 0.12 * math.sin(y / 64 * TAU * 2)
        return gray(1, math.exp(-(u / sig) ** 2) * wave)
    return fn
save("beam_core", 16, 64, beam(.3))
save("beam_glow", 16, 64, beam(.75))
def teeth(x, y, f):
    t = y % 8; w = 7 if t < 4 else 4
    d = abs(x - 7.5)
    if d > w: return (0, 0, 0, 0)
    return col(BRASS[3] if d > w - 1 else BRASS[0] if t == 0 else BRASS[1] if d < 2.5 else BRASS[2], .85)
save("beam_teeth", 16, 64, teeth)

def ring(n, ramp, tip, teeth, inner=False):
    def fn(x, y, f):
        u, v = uv(x, y, n); r = math.hypot(u, v); px = 2 / n
        out = cog_at(u, v, teeth, .99, .9)
        if .9 <= r < out: return col(tip[0] if r > .99 - 2 * px else tip[1])
        if .76 <= r < .9:
            k = int((r - .76) / .14 * len(ramp))
            return col(ramp[len(ramp) - 1 - min(k, len(ramp) - 1)], .72)
        a = math.atan2(v, u)
        if .55 < r < .76 and abs(math.sin(a * 3)) * r < 2.2 * px: return col(ramp[1], .6)
        if .48 <= r <= .55: return col(ramp[-1], .6)
        return (0, 0, 0, 0)
    return fn
save("glyph_ring_andesite", 128, 128, ring(128, ANDES, BRASS[:2], 32))
save("glyph_ring_brass", 128, 128, ring(128, BRASS, BRASS[:2], 32))
save("glyph_ring_inner", 64, 64, ring(64, BRASS, BRASS[1:3], 16))

def ground(x, y, f):
    u, v = uv(x, y, 128); r = math.hypot(u, v)
    if .84 <= r < cog_at(u, v, 40, .99, .93): return col(BRASS[1], .75)
    if .78 < r < .8 or .66 < r < .675: return col(BRASS[0], .6)
    if r < .66: return col(BRASS[3], .28)
    return (0, 0, 0, 0)
save("ground_circle", 128, 128, ground)

# ---- pass 2 (docs/VFX-PASS2.md, sprite list) ----------------------------------------------
FIRE = [hexc(c) for c in ("FFF4C2", "FFC04A", "F2701D", "A8321A")]
VOID = [hexc(c) for c in ("E3C4FF", "A968E8", "5B2A91", "1C0B33")]
LIFE = [hexc(c) for c in ("F4FFD6", "A8E86A", "4FA83E", "2C6B30")]
SKY = [hexc(c) for c in ("FFFFFF", "BFE8FF", "7FB8F0", "4A6FC0")]
NONE = (0, 0, 0, 0)

def rnd(i, j, s=0):
    return (((i * 374761393 + j * 668265263 + s * 2147483647) ^ 0x5bf03635) * 1274126177 >> 7 & 0xffff) / 65535
def noise(x, y, cx, cy, s=0):
    """value noise on a cx x cy lattice that wraps, x/y in 0..1: tiles along both axes"""
    fx, fy = x * cx, y * cy; i, j = int(math.floor(fx)), int(math.floor(fy)); tx, ty = fx - i, fy - j
    tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
    a, b, c, d = (rnd((i + p) % cx, (j + q) % cy, s) for q in (0, 1) for p in (0, 1))
    return (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty
def seg(u, v, x0, y0, x1, y1):
    dx, dy = x1 - x0, y1 - y0; l = dx * dx + dy * dy or 1
    t = clamp(((u - x0) * dx + (v - y0) * dy) / l)
    return math.hypot(u - x0 - t * dx, v - y0 - t * dy)
def near(u, v, lines): return min(seg(u, v, *l) for l in lines)
def polar(a, r, b=None):
    return (math.cos(a) * r, math.sin(a) * r)
def rays(n, r0, r1, rot=0):
    return [(*polar(rot + i * TAU / n, r0), *polar(rot + i * TAU / n, r1)) for i in range(n)]
def poly(pts): return [(*pts[i], *pts[(i + 1) % len(pts)]) for i in range(len(pts))]
def inside(u, v, pts):
    hit = False
    for x0, y0, x1, y1 in poly(pts):
        if (y0 > v) != (y1 > v) and u < x0 + (v - y0) / (y1 - y0) * (x1 - x0): hit = not hit
    return hit
def branches(seed, n, depth, r0=0.0, reach=0.9, wob=0.5):
    """forking jagged figure from the centre"""
    R = random.Random(seed); out = []
    def walk(x, y, a, length, d):
        for k in range(3):
            a2 = a + R.uniform(-wob, wob); x2, y2 = x + math.cos(a2) * length / 3, y + math.sin(a2) * length / 3
            out.append((x, y, x2, y2)); x, y = x2, y2
            if d > 0 and k == 1: walk(x, y, a + R.choice((-1, 1)) * R.uniform(.6, 1.1), length * .55, d - 1)
    for i in range(n): a = i * TAU / n + R.uniform(-.3, .3); walk(*polar(a, r0), a, reach - r0, depth)
    return out

# -- circle kit --
def runeband(x, y, f):
    u, v = uv(x, y, 128); r = math.hypot(u, v); a = math.atan2(v, u); px = 2 / 128
    if .93 <= r <= .97 or .66 <= r <= .70: return col(BRASS[1] if r > .8 else BRASS[2])
    if .70 < r < .93:
        k = int((a % TAU) / (TAU / 12)); ac = (k + .5) * TAU / 12
        du = (a % TAU - ac) * r; dv = r - .815
        if max(abs(du), abs(dv)) < .085:                       # rune slot
            if max(abs(du), abs(dv)) > .085 - 1.5 * px: return col(BRASS[0])
            return col(BRASS[3], .55)
        if abs(a % (TAU / 12)) * r < px: return col(BRASS[2])
        return col(BRASS[3], .35)
    return NONE
save("circle_runeband", 128, 128, runeband)
def ticks(x, y, f):
    u, v = uv(x, y, 128); r = math.hypot(u, v); a = math.atan2(v, u); px = 2 / 128
    if .97 >= r > .94: return gray(.9, .9)
    k = round(a / (TAU / 60)); d = abs(a - k * TAU / 60) * r; long = k % 5 == 0
    if (.76 if long else .85) < r <= .94 and d < (px * 1.3 if long else px * .7): return gray(1 if long else .7, .95)
    return NONE
save("circle_ticks", 128, 128, ticks)
def segment(x, y, f):                                          # quarter ring, centre at bottom-left
    u, v = (x + .5) / 64, (63.5 - y) / 64; r = math.hypot(u, v); a = math.atan2(v, u)
    out = .98 if int(a / (TAU / 48)) % 2 == 0 else .91
    if .64 <= r <= out:
        if r > out - .03 or r < .67: return col(BRASS[3])
        if r > .85: return col(BRASS[1])
        if abs(a - TAU / 8) * r < .03 or abs(a - TAU / 24) * r < .03 or abs(a - TAU * 5 / 24) * r < .03: return col(BRASS[0])
        return col(BRASS[2])
    return NONE
save("circle_segment", 64, 64, segment)
def gear(n, teeth, spokes, ramp):
    def fn(x, y, f):
        u, v = uv(x, y, n); r = math.hypot(u, v); a = math.atan2(v, u); px = 2 / n
        out = cog_at(u, v, teeth, .98, .86)
        lit = 0 if u + v < -.35 else 2 if u + v > .5 else 1
        if r > out: return NONE
        if r > out - 1.4 * px or r < .12: return col(ramp[3])
        if r >= .66: return col(ramp[2] if .70 < r < .74 else ramp[lit])
        if r < .26: return col(ramp[lit])
        d = abs(math.sin(a * spokes / 2)) * r
        if d < max(.08, px): return col(ramp[lit])
        if d < max(.08, px) + 1.2 * px or r > .66 - 1.4 * px: return col(ramp[3])
        return NONE
    return fn
save("planet_cog", 16, 16, gear(16, 8, 4, BRASS))
save("sky_gear", 256, 256, gear(256, 24, 8, BRASS))

def _sigil_lines(k):
    if k == 0: return poly([(0, -.85), (.55, .05), (.4, .65), (0, .85), (-.4, .65), (-.55, .05)]) + poly([(0, -.05), (.22, .45), (0, .65), (-.22, .45)])
    if k == 1:
        l = rays(6, 0, .85, -TAU / 4)
        for i in range(6):
            a = i * TAU / 6 - TAU / 4; p = polar(a, .5)
            for s in (-.7, .7): q = polar(a + s, .3); l.append((*p, p[0] + q[0], p[1] + q[1]))
        return l
    if k == 2: return poly([(.25, -.9), (-.45, .1), (-.02, .1), (-.25, .9), (.48, -.14), (.05, -.14)])
    if k == 3: return poly([(-.85, .65), (-.25, -.6), (.1, .05), (.35, -.3), (.85, .65)])
    if k == 4: return [(0, .85, 0, -.1)] + poly([(0, -.1), (-.6, -.25), (-.7, -.7), (-.2, -.55)]) + poly([(0, -.1), (.6, -.25), (.7, -.7), (.2, -.55)])
    l = []; prev = (0, 0)
    for i in range(1, 29):
        p = polar(i * .42, i * .03); l.append((*prev, *p)); prev = p
    return l
SIGILS = [_sigil_lines(k) for k in range(6)]
def sigil(x, y, f):
    u, v = uv(x, y, 32); d = near(u, v, SIGILS[f])
    return gray(1, 1) if d < .075 else gray(.55, .5) if d < .14 else NONE
save("element_sigil", 32, 32, sigil, 6)
def clock_hand(x, y, f):
    u = x + .5 - 4; t = y + .5
    w = .5 + 1.8 * clamp((t - 2) / 22) if t < 26 else 0
    hub = math.hypot(u, t - 26); tail = 27 < t < 31 and abs(u) < 2
    if hub < 3.4: return col(BRASS[3] if hub > 2.3 else BRASS[0])
    if (t < 26 and abs(u) < w) or tail: return col(BRASS[0] if u < 0 else BRASS[2])
    return NONE
save("clock_hand", 8, 32, clock_hand)
def reticle(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); a = math.atan2(v, u)
    if .66 < r < .80 and abs(math.sin(a * 2)) > .35: return col(BRASS[1])
    if near(u, v, rays(4, .45, .97)) < .07: return col(BRASS[0])
    if r < .09: return col(BRASS[0])
    return NONE
save("reticle", 32, 32, reticle)

# -- fire --
def fire_core(x, y, f):
    u, v = uv(x, y, 16); a = math.atan2(v, u); r = math.hypot(u, v)
    e = .62 + .2 * math.sin(a * 4 + f * TAU / 6) + .1 * math.sin(a * 7 - f * TAU / 3)
    return gray(1.35 - r / e * .8, (1 - r / e) * 2.5)
save("fire_core", 16, 16, fire_core, 6)
def heat_ribbon(x, y, f):
    t = y / 64; u = (x + .5) / 8 - 1; u += .28 * math.sin(t * TAU * 2) * noise(.3, t, 2, 4, 3)
    n = noise((x + .5) / 16, t, 4, 8, 1)
    d = 1 - abs(u) / (.45 + .45 * n)
    return gray(.35 + d * .8 + n * .3, d * 1.6 - dither(x, y) * .5)
save("heat_ribbon", 16, 64, heat_ribbon)
def flame_wall(x, y, f):
    t = (y + .5) / 64; s = (x + .5) / 32
    n = noise(s, t, 5, 6, 2) * .65 + noise(s, t, 9, 14, 7) * .35
    d = n * 1.5 - .55 + .35 * t
    return gray(.25 + d * 1.2 + .2 * t, d * 2.5)
save("flame_wall", 32, 64, flame_wall)
def scorch(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); n = noise(x / 32, y / 32, 7, 7, 4)
    d = .95 - r - (n - .5) * .7
    return gray(.05 + .5 * r * n, d * 2.2) if d > 0 else NONE
save("scorch", 32, 32, scorch)
def smoke_cap(x, y, f):
    u, v = uv(x, y, 32); best = 9
    for i, (cx, cy, rr) in enumerate(((0, -.2, .55), (-.45, .1, .4), (.45, .08, .42), (0, .25, .45))):
        g = 1 + f * .08; best = min(best, math.hypot(u - cx * g, v - cy * g) / (rr * (1 + f * .03)))
    n = noise(x / 32, y / 32, 6, 6, 10 + f)
    return gray(.75 - .35 * best - .25 * v, (1.05 - best - dither(x, y) * f / 2) * 3 * (1 - f / 6)) if n > f * .12 else NONE
save("smoke_cap", 32, 32, smoke_cap, 4)

# -- frost --
def shard(u, v, pts, lit=1.0, rim=True):
    if not inside(u, v, pts): return NONE
    if rim and near(u, v, poly(pts)) < .11: return gray(1, 1)
    return gray((.75 if u < 0 else .45) * lit, .85)
def ice_crystal(x, y, f):
    u, v = uv(x, y, 16); g = .3 + .7 * f / 5; best = NONE
    for cx, h, w, lean, start in ((-.45, 1.0, .24, -.3, 2), (.45, 1.15, .22, .32, 1), (0, 1.8, .34, 0, 0)):
        if f < start: continue
        hh = h * g; base = .9
        p = shard(u, v, [(cx - w * g - .05, base), (cx - w * g + lean * .5, base - hh * .65), (cx + lean, base - hh), (cx + w * g + lean * .5, base - hh * .65), (cx + w * g + .05, base)])
        if p[3]: best = p
    return best
save("ice_crystal", 16, 16, ice_crystal, 6)
def frost_fern(x, y, f):
    px_, py = x + .5, y + .5; sx = 8 + 1.5 * math.sin(py / 64 * TAU)
    d = abs(px_ - sx)
    for k in range(-1, 9):
        for side in (-1, 1):
            by = k * 8 + (0 if side < 0 else 4); bx = 8 + 1.5 * math.sin(by / 64 * TAU)
            d = min(d, seg(px_, py, bx, by, bx + side * 6.5, by - 6), seg(px_, py, bx + side * 3, by - 2.8, bx + side * 3.2, by - 6.5) + .2)
    return gray(1 if d < .6 else .7, 1) if d < 1.0 else gray(.8, .25) if d < 2 else NONE
save("frost_fern", 16, 64, frost_fern)
FROST = branches(21, 6, 2, reach=.95, wob=.15)
def frost_sheet(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); n = noise(x / 32, y / 32, 8, 8, 5)
    edge = .92 - r - (n - .5) * .35
    if edge < 0: return NONE
    if near(u, v, FROST) < .045: return gray(1, .95)
    return gray(.45 + .5 * n, .35 + .35 * r + min(edge, .1))
save("frost_sheet", 32, 32, frost_sheet)
def flake(x, y, f):
    u, v = uv(x, y, 8)
    d = near(u, v, rays(4 if f else 6, 0, .85, TAU / 8 if f else 0))
    return gray(1, 1) if d < .15 else gray(.8, .4) if d < .28 else NONE
save("flake", 8, 8, flake, 2)

# -- storm --
BALL = [branches(31 + f, 5, 1, r0=.25, reach=.95, wob=.9) for f in range(4)]
def plasma_ball(x, y, f):
    u, v = uv(x, y, 16); r = math.hypot(u, v); d = near(u, v, BALL[f])
    if r < .34: return gray(1, 1)
    if d < .07: return gray(1, 1)
    return gray(.6, max((.62 - r) * 2, .5 if d < .17 else 0))
save("plasma_ball", 16, 16, plasma_ball, 4)
LICHT = branches(44, 5, 2, reach=.95, wob=.7)
def lichtenberg(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); d = near(u, v, LICHT)
    if r < .1: return gray(1, 1)
    return gray(1 - .4 * r, 1) if d < .04 else gray(.6, .45) if d < .1 else NONE
save("lichtenberg", 32, 32, lichtenberg)

# -- earth --
def rock(x, y, f):
    u, v = uv(x, y, 16); R = random.Random(50 + f)
    pts = [polar(i * TAU / 7 + R.uniform(-.25, .25), R.uniform(.62, .95)) for i in range(7)]
    pts = [(px_, py * .75) for px_, py in pts]
    if not inside(u, v, pts): return NONE
    if near(u, v, poly(pts)) < .1: return gray(.15, 1)
    return gray(.85 if v < -.2 else .55 - .25 * (u > .25) + (noise(x / 16, y / 16, 5, 5, f) - .5) * .3, 1)
save("rock_slab", 16, 16, rock, 4)
def spike(x, y, f):
    u, v = uv(x, y, 16); h = .55 + f * .45; w = .3 + f * .13
    pts = [(-w, 1), (-w * .45, 1 - h * .55), (.08, 1 - h), (w * .5, 1 - h * .45), (w, 1)]
    if not inside(u, v, pts): return NONE
    if near(u, v, poly(pts)) < .1 and v < .85: return gray(.2, 1)
    return gray((.85 if u < .05 else .45) + (noise(x / 16, y / 16, 6, 6, 9) - .5) * .3, 1)
save("rock_spike", 16, 16, spike, 4)
WEB = branches(61, 7, 1, reach=.98, wob=.35)
def crack_web(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); d = near(u, v, WEB)
    ring_ = abs(r - .42 - .07 * math.sin(math.atan2(v, u) * 7)) < .03
    if d < .038 * (1.3 - r) or ring_: return gray(.1, 1)
    return gray(.7, .55) if d < .085 * (1.2 - r) else NONE
save("crack_web", 32, 32, crack_web)
def dust_curtain(x, y, f):
    t = y / 64; s = (x + .5) / 16; n = noise(s, t, 3, 8, 12) * .6 + noise(s, t, 6, 20, 13) * .4
    e = 1 - abs(s * 2 - 1) ** 2
    return gray(.4 + .5 * n, (n * 1.7 - .45) * e - dither(x, y) * .4)
save("dust_curtain", 16, 64, dust_curtain)
def basalt(x, y, f):
    cx = (x // 8) % 4; off = (0, 11, 5, 19)[cx]; yy = (y + off) % 32; top = yy % 16
    if x % 8 == 0 or top == 0: return gray(.1, 1)
    v = .62 if x % 8 < 3 else .45 if x % 8 < 6 else .3
    if top < 3: v += .25
    return gray(v + (noise(x / 32, y / 32, 10, 10, 14) - .5) * .25, 1)
save("basalt_segment", 32, 32, basalt)

# -- life --
def petal(x, y, f):
    u, v = uv(x, y, 8); a = f * TAU / 8 + .4; p, q = u * math.cos(a) + v * math.sin(a), v * math.cos(a) - u * math.sin(a)
    d = (p / .95) ** 2 + (q / (.55, .42, .25, .42)[f]) ** 2
    return gray(1 if q < 0 else .7, 1) if d < 1 else NONE
save("petal", 8, 8, petal, 4)
def bloom(x, y, f):
    u, v = uv(x, y, 16); r = math.hypot(u, v); a = math.atan2(v, u); g = .3 + .175 * f
    out = g * (.62 + .38 * abs(math.cos(a * 2.5 + f * .15)))
    if r < .14 + .04 * f: return col(BRASS[1] if u + v > 0 else BRASS[0])
    if r < out: return col(LIFE[2] if f == 0 else (255, 196, 214) if r < out * .72 else (255, 236, 242))
    if f and r < g * .95 and abs(math.cos(a * 2.5 + 1.57)) > .93: return col(LIFE[2])
    return NONE
save("bloom", 16, 16, bloom, 5)
def vine(x, y, f):
    px_, py = x + .5, y + .5; sx = 8 + 3 * math.sin(py / 64 * TAU * 2)
    d = abs(px_ - sx)
    if d < 1.6: return gray(.75 if px_ < sx else .45, 1)
    for k in range(8):
        by = k * 8 + 3; bx = 8 + 3 * math.sin(by / 64 * TAU * 2); side = 1 if k % 2 else -1
        lx, ly = px_ - (bx + side * 3.5), ((py - by + 32) % 64) - 32 + 1
        if (lx / 3.6) ** 2 + ((ly + side * lx * .5) / 1.9) ** 2 < 1: return gray(1 if ly < 0 else .7, 1)
    return NONE
save("vine", 16, 64, vine)
def firefly(x, y, f):
    u, v = uv(x, y, 8); r = math.hypot(u, v)
    return gray(1.2 - r * (.4 if f == 0 else .9), (1.15 if f == 0 else .8) - r * (1 if f == 0 else 1.3))
save("firefly", 8, 8, firefly, 2)

# -- void --
def void_shard(x, y, f):
    u, v = uv(x, y, 8); a = f * TAU / 4 + .35
    pts = [polar(a, .98), polar(a + 2.2, .6), polar(a + 3.5, .75), polar(a + 4.6, .4)]
    if not inside(u, v, pts): return NONE
    return gray(1, 1) if near(u, v, poly(pts)) < .22 else gray(.2, 1)
save("void_shard", 8, 8, void_shard, 4)
def void_stain(x, y, f):
    u, v = uv(x, y, 32); r = math.hypot(u, v); a = math.atan2(v, u)
    n = noise(x / 32, y / 32, 6, 6, 15)
    e = .75 + .2 * math.sin(a * 5 + 4 * r) + (n - .5) * .3 - r
    if e < 0: return NONE
    return gray(.85, .9) if e < .06 else gray(.05 + .25 * r * n, .92)
save("void_stain", 32, 32, void_stain)
def rift_seam(x, y, f):
    t = y / 64; c = 8 + 3 * (noise(.2, t, 2, 7, 16) - .5) * 2
    w = 1.2 + 3.8 * noise(.7, t, 2, 9, 17); d = abs(x + .5 - c)
    if d < w - 1: return gray(0.0, 1)
    if d < w + .5: return gray(1, 1)
    return gray(.6, .6 - (d - w) * .2)
save("rift_seam", 16, 64, rift_seam)

# -- shared --
def glint(x, y, f):
    u, v = uv(x, y, 8); s = (.45, .9, 1.05, .65)[f]
    d = (abs(u) ** .5 + abs(v) ** .5) / s ** .5
    return gray(1, 1) if d < 1 else gray(.8, .4) if d < 1.3 else NONE
save("glint", 8, 8, glint, 4)
def speed_line(x, y, f):
    u = (x + .5) / 4 - 1; t = (y + .5) / 32
    a = math.sin(t * math.pi) ** .7 * (1 - abs(u) * (1.3 + 1.5 * t))
    return gray(1, a * 1.5)
save("speed_line", 8, 32, speed_line)
def after_image(x, y, f):
    u, v = uv(x, y, 16)
    body = math.hypot(u, v + .55) < .3 or (abs(u) < .42 - .1 * max(v, 0) and -.25 < v < .35) or (.35 <= v < .95 and .08 < abs(u) < .34)
    return gray(.9, .75 - .25 * (v + 1) / 2 - (y % 2) * .25) if body else NONE
save("after_image", 16, 16, after_image)
def dome_panel(x, y, f):
    # hex lattice wrapping at 32: cells 16 wide, rows 16 high, offset by half
    best = []
    for j in range(-1, 4):
        for i in range(-1, 4):
            cx, cy = i * 16 + (8 if j % 2 else 0), j * 16
            best.append((math.hypot(x + .5 - cx, y + .5 - cy), cx, cy))
    best.sort(); edge = (best[1][0] - best[0][0]) / 2
    d, cx, cy = best[0]; a = math.atan2(y + .5 - cy, x + .5 - cx)
    if edge < .8: return gray(1, .95)
    if edge < 2.2 and math.cos(a * 12) > .2: return gray(.85, .8)
    if 2.2 < d < 3.4: return gray(.8, .55)
    return gray(.5, .2)
save("dome_panel", 32, 32, dome_panel)

# -- sky and set pieces --
def cloud_ring(x, y, f):
    u, v = uv(x, y, 128); r = math.hypot(u, v)
    n = noise(x / 128, y / 128, 9, 9, 18) * .65 + noise(x / 128, y / 128, 22, 22, 19) * .35
    d = 1 - abs(r - .7) / .27 + (n - .5) * 1.8
    return gray(.35 + .6 * n, min(d * 1.4, (.99 - r) * 8)) if d > 0 else NONE
save("cloud_ring", 128, 128, cloud_ring)
def sun_disc(x, y, f):
    u, v = uv(x, y, 64); r = math.hypot(u, v); a = math.atan2(v, u)
    if r < .52: return gray(1, 1)
    flare = .7 + .14 * math.sin(a * 12) + .1 * math.sin(a * 7)
    if r < flare: return gray(.95, .8)
    return gray(.7, (1 - r) * 1.6 - dither(x, y) * .3)
save("sun_disc", 64, 64, sun_disc)
def moon_disc(x, y, f):
    u, v = uv(x, y, 64); r = math.hypot(u, v)
    if r > .9: return col(SKY[1], .25) if r < .98 else NONE
    base = (226, 232, 246) if math.hypot(u + .2, v + .2) < .85 else (178, 188, 216)
    for cx, cy, cr in ((-.3, -.25, .2), (.28, .05, .27), (-.12, .45, .14), (.35, -.45, .1), (-.55, .2, .09)):
        d = math.hypot(u - cx, v - cy)
        if d < cr: base = (150, 160, 194) if d < cr * .75 or v - cy < 0 else (240, 244, 255)
    return col(base, 1, .94 + .12 * noise(x / 64, y / 64, 12, 12, 20))
save("moon_disc", 64, 64, moon_disc)
def aurora(x, y, f):
    t = y / 64; s = (x + .5) / 16
    band = .55 + .45 * math.sin(t * TAU * 3 + 5 * noise(.4, t, 2, 6, 22))
    a = (1 - abs(s * 2 - 1)) * (.35 + .65 * band) * (.6 + .8 * noise(s, t, 8, 3, 23))
    return gray(.5 + .5 * band, a * 1.3 - dither(x, y) * .2)
save("aurora", 16, 64, aurora)
def god_ray(x, y, f):
    s = (x + .5) / 8 - 1; n = noise((x + .5) / 16, y / 64, 6, 2, 24)
    return gray(1, math.exp(-(s / .55) ** 2) * (.35 + .65 * n))
save("god_ray", 16, 64, god_ray)
def honeycomb(x, y, f):
    best = sorted((math.hypot(x + .5 - (i * 16 + (8 if j % 2 else 0)), y + .5 - j * 16), i, j) for j in range(-1, 4) for i in range(-1, 4))
    edge = (best[1][0] - best[0][0]) / 2; d = best[0][0]
    if edge < .9: return gray(1, 1)
    if edge < 2: return gray(.75, .8)
    return gray(.55 - .02 * d, .35 if d > 3 else .6)
save("honeycomb", 32, 32, honeycomb)
def stained(x, y, f):
    R = random.Random(77); seeds = [(R.uniform(0, 32), R.uniform(0, 32)) for _ in range(11)]
    tones = [FIRE[1], SKY[2], VOID[1], LIFE[2], BRASS[1], FIRE[2], SKY[3]]
    ds = sorted((math.hypot((x + .5 - sx + 16) % 32 - 16, (y + .5 - sy + 16) % 32 - 16), i) for i, (sx, sy) in enumerate(seeds))
    if ds[1][0] - ds[0][0] < 1.3: return col((43, 38, 34))
    d, i = ds[0]
    return col(tones[i % len(tones)], .85, 1.18 if d < 2.5 else 1.0 if d < 5 else .82)
save("stained_glass", 32, 32, stained)
def frost_rim(x, y, f):
    u, v = uv(x, y, 256); e = max(abs(u), abs(v)) * .55 + math.hypot(u, v) / math.sqrt(2) * .45
    n = noise(x / 256, y / 256, 14, 14, 25) * .55 + noise(x / 256, y / 256, 40, 40, 26) * .3 + noise(x / 256, y / 256, 110, 110, 27) * .15
    d = (e - .68) * 3.2 + (n - .5) * 1.5
    if d <= 0: return NONE
    return gray(.65 + .35 * (n > .58) + .1 * d, d)
save("frost_rim", 256, 256, frost_rim)
