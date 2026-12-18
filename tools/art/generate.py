#!/usr/bin/env python3
"""Generates runemagic item/GUI textures and item models. No dependencies.
Usage: python3 -I tools/art/generate.py <assets/runemagic dir>"""
import json, math, os, struct, sys, zlib

OUT = sys.argv[1]

def hexc(h, a=255):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)

def shade(c, f):
    return tuple(max(0, min(255, round(v * f))) for v in c[:3]) + (c[3],)

class Img:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.p = [(0, 0, 0, 0)] * (w * h)
    def set(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.p[y * self.w + x] = c
    def rect(self, x, y, w, h, c):
        for j in range(y, y + h):
            for i in range(x, x + w):
                self.set(i, j, c)
    def save(self, rel):
        path = os.path.join(OUT, "textures", rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        raw = b"".join(b"\0" + bytes(v for px in self.p[y*self.w:(y+1)*self.w] for v in px)
                       for y in range(self.h))
        def chunk(t, d):
            return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
        with open(path, "wb") as f:
            f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", self.w, self.h, 8, 6, 0, 0, 0))
                    + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))

# Create-matching palettes
ANDESITE = hexc("8b8d86"); BRASS = hexc("d8a94f"); COPPER = hexc("c1714f")
DARK = hexc("2b2622")

def cog(img, ox, oy, metal, angle=0.0, teeth=8, hub=True, size=16):
    c = size / 2
    r_out, r_in = size * 0.5, size * 0.39
    for y in range(size):
        for x in range(size):
            dx, dy = x + .5 - c, y + .5 - c
            d = math.hypot(dx, dy)
            t = math.cos((math.atan2(dy, dx) - angle) * teeth)
            r = r_out if t > -0.1 else r_in
            if d > r:
                continue
            light = 1.0 - 0.32 * (dx + dy) / size
            col = shade(metal, light)
            if d > r - 1:
                col = shade(metal, 0.55 if dx + dy > 0 else 0.8)
            if hub and d < size * 0.32:
                col = DARK if d < size * 0.29 else shade(metal, 0.5)
            img.set(ox + x, oy + y, col)

G = {  # 7x7 glyphs
 "fire":   "...#...|..##...|..###..|.####..|.##.##.|.#...#.|..###..",
 "frost":  "...#...|.#.#.#.|..###..|#######|..###..|.#.#.#.|...#...",
 "storm":  "....##.|...##..|..##...|.#####.|...##..|..##...|.##....",
 "earth":  "...#...|..###..|..###..|.#####.|.#####.|#######|#######",
 "life":   ".##.##.|#######|#######|#######|.#####.|..###..|...#...",
 "void":   "..###..|.#...#.|#..##.#|#.#.#.#|#.#...#|.#.###.|..#....",
 "point":  ".......|..###..|.#####.|.#####.|.#####.|..###..|.......",
 "line":   "......#|.....#.|....#..|...#...|..#....|.#.....|#......",
 "cone":   "......#|....###|..##..#|##....#|..##..#|....###|......#",
 "sphere": "..###..|.#...#.|#..#..#|#.###.#|#..#..#|.#...#.|..###..",
 "chain":  ".###...|#...#..|#..###.|.###..#|..#...#|..#...#|...###.",
 "trap":   "#.....#|##...##|#.#.#.#|#..#..#|#.....#|#.....#|#######",
 "on_hit": "#..#..#|.#.#.#.|..###..|###.###|..###..|.#.#.#.|#..#..#",
 "after_delay": "#######|.#...#.|..#.#..|...#...|..###..|.#####.|#######",
 "on_expiry": "..###..|.#.#.#.|#..#..#|#..##.#|#.....#|.#...#.|..###..",
 "on_redstone": "...#...|..###..|...#...|.#####.|#######|##.#.##|.#####.",
 "escapement": "..#.#..|#######|.#...#.|##.#.##|.#...#.|#######|..#.#..",
 "power":  "...#...|..###..|.#.#.#.|...#...|..###..|.#.#.#.|...#...",
 "range":  "...####|.....##|....#.#|...#..#|..#....|.#.....|#......",
 "duration": "..###..|.#...#.|#..#..#|#..##.#|#.....#|.#...#.|..###..",
 "split":  "#.....#|##...##|.##.##.|..###..|...#...|...#...|...#...",
 "echo":   "#..#..#|.#..#..|..#..#.|..#..#.|..#..#.|.#..#..|#..#..#",
 "zenith": "#######|.......|...#...|...#...|.#.#.#.|..###..|...#...",
 "gravity_well": "#..#...|.#..##.|..##..#|#.###.#|#..##..|.##..#.|...#..#",
 "ricochet": "#.....#|.#...##|..#.#.#|...#...|#######|.......|#.#.#.#",
 "shaft":  "...#...|...#...|...#...|...#...|...#...|...#...|...#...",
 "large_cog_half": "...#...|...#...|...#...|#..#..#|.#.#.#.|..###..|...#...",
 "large_cog_double": "...#...|..###..|.#.#.#.|#..#..#|...#...|...#...|...#...",
}
RUNES = {
 "fire": (COPPER, "ff8a2a"), "frost": (COPPER, "9fe4ff"), "storm": (COPPER, "c9a4ff"),
 "earth": (COPPER, "d2a35e"), "life": (COPPER, "7fe06a"), "void": (COPPER, "d055e6"),
 **{k: (BRASS, "ffe08a") for k in "point line cone sphere chain trap".split()},
 **{k: (ANDESITE, "ff4438") for k in "on_hit after_delay on_expiry on_redstone escapement".split()},
 **{k: (hexc("d9a0ab"), "ffd7de") for k in "power range duration split echo zenith gravity_well ricochet".split()},
 "shaft": (ANDESITE, "d5d7cf"), "large_cog_half": (hexc("9b7a4b"), "ffe08a"),
 "large_cog_double": (hexc("9b7a4b"), "ffe08a"),
}

def glyph(img, name, col, center):
    """Draws the glyph with its bounding box centred on pixel (center, center).
    Convention: cogs under a glyph are 15x15 (centre pixel 7) and every glyph bounding box is odd x odd,
    so the centring is exact. Both are checked on the drawn pixels."""
    px = [(i, j) for j, row in enumerate(G[name].split("|")) for i, ch in enumerate(row) if ch == "#"]
    xs, ys = zip(*px)
    ox, oy = center - (min(xs) + max(xs)) // 2, center - (min(ys) + max(ys)) // 2
    dx = min(xs) + max(xs) + 2 * ox - 2 * center
    dy = min(ys) + max(ys) + 2 * oy - 2 * center
    if dx or dy:
        sys.exit(f"glyph {name} off-centre by ({dx / 2}, {dy / 2}) px")
    for i, j in px:
        img.set(ox + i, oy + j, shade(col, 1.08 - 0.05 * j))

HELD = {}  # item models with their own hold: name -> display

def model(name, parent):
    path = os.path.join(OUT, "models", "item")
    os.makedirs(path, exist_ok=True)
    with open(os.path.join(path, name + ".json"), "w") as f:
        m = {"parent": parent, "textures": {"layer0": "runemagic:item/" + name}}
        if name in HELD:
            m["display"] = HELD[name]
        json.dump(m, f, indent=2)
        f.write("\n")

def item(img, name, parent="minecraft:item/generated"):
    img.save(f"item/{name}.png"); model(name, parent)

for name, (metal, col) in RUNES.items():
    im = Img(16, 16)
    cog(im, 0, 0, metal, teeth=6 if name.startswith("large") else 8, size=15)
    glyph(im, name, hexc(col), 7)
    item(im, "shaft" if name == "shaft" else (name if name.startswith("large") else name + "_rune"))

def wand(name, body, gem):
    im = Img(16, 16)
    for k in range(10):
        x, y = 1 + k, 14 - k
        im.set(x, y, body); im.set(x + 1, y, shade(body, .72)); im.set(x, y - 1, shade(body, 1.2))
    for k in (2, 6):
        im.set(1 + k, 14 - k, DARK); im.set(2 + k, 14 - k, DARK)
    head = Img(8, 8); cog(head, 0, 0, shade(body, 1.08), angle=.35, teeth=6, hub=False, size=8)
    for y in range(8):
        for x in range(8):
            px = head.p[y * 8 + x]
            if px[3]:
                im.set(8 + x, y, px)
    im.rect(11, 3, 2, 2, hexc(gem)); im.set(11, 3, shade(hexc(gem), 1.5))
    item(im, name, "minecraft:item/handheld")

wand("andesite_wand", ANDESITE, "ff9d2e"); wand("brass_wand", BRASS, "e0485f")

# Grimoire: a thick leather book, brass corners and clasp, a turning cog with a garnet on the cover
im = Img(16, 16)
LEATHER, PAGE = hexc("5a2f4a"), hexc("efe3c2")
im.rect(2, 1, 12, 14, shade(LEATHER, .55)); im.rect(3, 1, 10, 13, LEATHER)
im.rect(2, 1, 1, 13, shade(LEATHER, .8)); im.rect(3, 1, 10, 1, shade(LEATHER, 1.35))
im.rect(3, 13, 10, 1, PAGE); im.rect(13, 2, 1, 12, shade(PAGE, .85)); im.rect(3, 14, 11, 1, shade(LEATHER, .45))
for (x, y) in ((4, 1), (11, 1), (4, 11), (11, 11)):
    im.rect(x - (x == 4), y, 2, 2, BRASS); im.set(x - (x == 4), y, shade(BRASS, 1.25))
g = Img(9, 9); cog(g, 0, 0, BRASS, teeth=8, size=9)
for y in range(9):
    for x in range(9):
        if g.p[y * 9 + x][3]: im.set(4 + x, 3 + y, g.p[y * 9 + x])
im.rect(7, 6, 3, 3, hexc("a8263f")); im.set(7, 6, hexc("ff9aa8")); im.set(8, 7, hexc("e0485f"))
im.rect(13, 6, 2, 3, BRASS); im.set(14, 7, shade(BRASS, .6))
def hold(rot, move, scale):
    return {"rotation": rot, "translation": move, "scale": [scale] * 3}

# a book, not a stick: its face to the viewer
HELD["grimoire"] = {
    "thirdperson_righthand": hold([0, 0, 0], [0, 3, 1], 0.6), "thirdperson_lefthand": hold([0, 0, 0], [0, 3, 1], 0.6),
    "firstperson_righthand": hold([0, -70, 12], [1.1, 2.6, 0.6], 0.45), "firstperson_lefthand": hold([0, 110, -12], [1.1, 2.6, 0.6], 0.45)}
item(im, "grimoire")

# Training dummy: item sprite
STRAW, SACK, WOOD = hexc("d9b64a"), hexc("c9a878"), hexc("7a5433")
im = Img(16, 16)
im.rect(7, 10, 2, 5, WOOD); im.rect(4, 14, 8, 1, shade(WOOD, .8)); im.rect(1, 6, 14, 2, WOOD); im.rect(1, 6, 14, 1, shade(WOOD, 1.2))
im.rect(1, 5, 2, 4, STRAW); im.rect(13, 5, 2, 4, STRAW)
im.rect(5, 5, 6, 6, SACK); im.rect(10, 5, 1, 6, shade(SACK, .75)); im.rect(5, 5, 6, 1, shade(SACK, 1.15)); im.rect(5, 11, 6, 1, STRAW)
im.rect(5, 1, 6, 4, SACK); im.rect(10, 1, 1, 4, shade(SACK, .75)); im.rect(5, 4, 6, 1, BRASS)
im.set(6, 2, DARK); im.set(9, 2, DARK); im.set(7, 3, DARK); im.set(8, 3, DARK)
im.rect(6, 6, 4, 4, hexc("efe3c2")); im.rect(7, 7, 2, 2, hexc("c8402f"))
item(im, "training_dummy")

# Training dummy: entity texture 64x64, laid out for client/TrainingDummyModel (box UVs: w,h,d at u,v)
tx = Img(64, 64)
import random
rnd = random.Random(7)
def box(u, v, w, h, d, paint):
    """Fills the six faces of a ModelPart box; paint(face, x, y, w, h) gives a colour."""
    for (face, x0, y0, fw, fh) in (("top", u + d, v, w, d), ("bottom", u + d + w, v, w, d), ("right", u, v + d, d, h),
                                   ("front", u + d, v + d, w, h), ("left", u + d + w, v + d, d, h), ("back", u + 2 * d + w, v + d, w, h)):
        for y in range(fh):
            for x in range(fw):
                tx.set(x0 + x, y0 + y, paint(face, x, y, fw, fh))
def noisy(c, k=.10): return shade(c, 1 - k / 2 + k * rnd.random())
def sack(face, x, y, w, h):
    c = noisy(SACK, .12)
    if (x + y) % 2: c = shade(c, .95)                       # weave
    if x == 0 or x == w - 1: c = shade(c, .8)
    if face not in ("top", "bottom") and y in (0, h - 1): c = noisy(STRAW, .3)  # straw sticks out of the seams
    return c
def torso(face, x, y, w, h):
    c = sack(face, x, y, w, h)
    if face == "front":                                      # a painted target
        d = math.hypot(x + .5 - w / 2, y + .5 - h / 2)
        if d < 1.2: c = noisy(hexc("c8402f"))
        elif d < 2.3: c = noisy(hexc("efe3c2"))
        elif d < 3.5: c = noisy(hexc("c8402f"))
    if y == h - 3 and face not in ("top", "bottom"): c = noisy(hexc("6b4a2e"))  # rope belt
    return c
def head(face, x, y, w, h):
    c = sack(face, x, y, w, h)
    if face == "front":
        if (x, y) in ((1, 2), (2, 3), (2, 2), (5, 2), (6, 3), (5, 3)): c = DARK           # stitched eyes
        if y == 5 and 1 <= x <= 6: c = DARK if x % 2 else shade(SACK, .7)                 # stitched mouth
    return c
def wood(face, x, y, w, h):
    c = noisy(WOOD, .2)
    return shade(c, .85) if (x % 3 == 0 if h >= w else y % 2 == 0) else c
def straw(face, x, y, w, h): return noisy(STRAW if (x + rnd.randrange(2)) % 2 else shade(STRAW, .78), .25)
def brass(face, x, y, w, h):
    c = noisy(BRASS, .08)
    return shade(c, .7) if x in (0, w - 1) or y in (0, h - 1) else c
box(0, 0, 8, 8, 8, head)       # head
box(32, 0, 10, 2, 5, brass)     # collar
box(0, 16, 10, 12, 6, torso)    # body
box(32, 8, 12, 2, 2, wood)      # half a crossbar
box(32, 12, 4, 5, 4, straw)     # hands
box(48, 12, 2, 12, 2, wood)     # post
box(0, 36, 12, 2, 12, wood)     # foot
box(32, 27, 11, 2, 5, straw)    # skirt of straw
tx.save("entity/training_dummy.png")

im = Img(16, 16); cog(im, 0, 0, hexc("e9b7bf"), size=15)
item(im, "blank_rune")
im = Img(16, 16)
im.rect(3, 1, 10, 14, shade(BRASS, .6)); im.rect(4, 2, 8, 12, hexc("efe3c2"))
g = Img(8, 8); cog(g, 0, 0, COPPER, teeth=6, size=8)
for y in range(8):
    for x in range(8):
        if g.p[y*8+x][3]: im.set(4 + x, 4 + y, g.p[y*8+x])
item(im, "spell_card")

# --- GUI (individual sprites, drawn at any layout by the screen) ---
def bevel(im, x, y, w, h, fill, hi, lo):
    im.rect(x, y, w, h, fill)
    im.rect(x, y, w, 1, hi); im.rect(x, y, 1, h, hi)
    im.rect(x, y + h - 1, w, 1, lo); im.rect(x + w - 1, y, 1, h, lo)

panel = Img(256, 256)
bevel(panel, 0, 0, 176, 222, hexc("c2a262"), hexc("f2d892"), hexc("5d4824"))
bevel(panel, 3, 3, 170, 216, hexc("a98a4f"), hexc("5d4824"), hexc("f2d892"))
for (x, y) in ((6, 6), (167, 6), (6, 213), (167, 213)):
    panel.rect(x, y, 3, 3, hexc("5d4824")); panel.set(x, y, hexc("f2d892"))
panel.save("gui/grid_panel.png")

def cell(fill, hi, lo):
    im = Img(20, 20); bevel(im, 0, 0, 20, 20, hexc(fill), hexc(lo), hexc(hi)); return im
cell("4a443c", "7d7366", "231f1b").save("gui/cell.png")
cell("625a4d", "d8a94f", "d8a94f").save("gui/cell_hover.png")
cell("8e1f1b", "ff6a5c", "ff6a5c").save("gui/cell_jam.png")

def strip(name, metal, direction, teeth=8, frames=8):
    im = Img(16, 16 * frames)
    for i in range(frames):
        a = direction * i * (2 * math.pi / teeth) / frames
        cog(im, 0, 16 * i, metal, angle=a, teeth=teeth, size=15)
    im.save(f"gui/{name}.png")
# 8 frames = one tooth pitch, loops seamlessly; screen y is down, so +angle is clockwise
for d, s in (("cw", 1), ("ccw", -1)):
    strip(f"cog_copper_{d}", COPPER, s); strip(f"cog_brass_{d}", BRASS, s)
    strip(f"cog_andesite_{d}", ANDESITE, s); strip(f"core_{d}", hexc("e8c36a"), s, teeth=6)
for name, (_, col) in RUNES.items():
    g = Img(7, 7); glyph(g, name, hexc(col), 3); g.save(f"gui/glyph/{name}.png")

# --- Half-made rune, blank variants and the polished overlay  ---
im = Img(16, 16)
cog(im, 0, 0, ANDESITE, teeth=8, size=15)
for x in range(5, 10):  # half-cut gear face, unfinished glyph
    for y in range(5, 10):
        im.set(x, y, shade(COPPER, .6) if (x + y) % 3 else shade(COPPER, .9))
item(im, "incomplete_rune")
im = Img(16, 16); cog(im, 0, 0, hexc("e9b7bf"), size=15)
item(im, "polished_blank_rune")
# Polished variant: an animated sheen overlay drawn over any rune texture (layer1). Every rune shares the cog
# silhouette, so the sheen is masked to it: a warm gloss, a top-left rim light and sparkles on every frame, plus a
# light band sweeping diagonally across the face every 2.5 s (readable in item frames and the inventory).
sil = Img(16, 16); cog(sil, 0, 0, ANDESITE, teeth=8, size=15)
inside = lambda x, y: 0 <= x < 16 and 0 <= y < 16 and sil.p[y * 16 + x][3] > 0
SWEEP = 8
ov = Img(16, 16 * (SWEEP + 1))
def sheen(f, x, y, a, tint=(255, 255, 255)):
    old = ov.p[(16 * f + y) * 16 + x]
    if a > old[3]: ov.set(x, 16 * f + y, tint + (a,))
for f in range(SWEEP + 1):
    for y in range(16):
        for x in range(16):
            if not inside(x, y): continue
            sheen(f, x, y, 34, (255, 236, 190))  # warm gloss over the whole face
            if not inside(x - 1, y) or not inside(x, y - 1): sheen(f, x, y, 115)  # rim light from the top left
            if f > 0:  # the sweeping band, x + y = c
                d = abs(x + y - (-4 + 5 * f))
                if d <= 1: sheen(f, x, y, 190)
                elif d == 2: sheen(f, x, y, 90)
    for (x, y, a) in ((3, 2, 255), (12, 4, 200), (2, 11, 160), (10, 12, 220), (7, 7, 255)):
        for (dx, dy, k) in ((0, 0, 1), (1, 0, 2), (-1, 0, 2), (0, 1, 2), (0, -1, 2)):
            if 0 <= x + dx < 16 and 0 <= y + dy < 16: sheen(f, x + dx, y + dy, a // k)
ov.save("item/polished_overlay.png")
with open(os.path.join(OUT, "textures", "item", "polished_overlay.png.mcmeta"), "w") as f:
    json.dump({"animation": {"frames": [{"index": 0, "time": 50}] + list(range(1, SWEEP + 1)), "frametime": 1}}, f, indent=2)
    f.write("\n")
for name in RUNES:
    fn = "shaft" if name == "shaft" else (name if name.startswith("large") else name + "_rune")
    path = os.path.join(OUT, "models", "item", fn + "_polished.json")
    with open(path, "w") as f:
        json.dump({"parent": "minecraft:item/generated",
                   "textures": {"layer0": "runemagic:item/" + fn,
                                "layer1": "runemagic:item/polished_overlay"}}, f, indent=2)
        f.write("\n")
    # the base model switches to it when the stack has the polished component
    with open(os.path.join(OUT, "models", "item", fn + ".json"), "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "runemagic:item/" + fn},
                   "overrides": [{"predicate": {"runemagic:polished": 1}, "model": "runemagic:item/" + fn + "_polished"}]},
                  f, indent=2)
        f.write("\n")
