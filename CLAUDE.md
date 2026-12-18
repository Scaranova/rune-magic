# Rune Magic: handbook for agents

A Minecraft 1.21.1 / NeoForge mod built on Create 6.0.10. A wand holds a small gearbox: runes are cogs meshed on a grid, and
the gear train **is** the spell. Read this before changing a rune, a spell or an effect, and keep it true when you change a
rule. Players' side: `README.md`. Engine rules in detail: `docs/ENGINE.md`.

## Never break these

1. **Spells touch creatures only.** Never place, break or light a block, never spawn real lightning or fire.
2. **The server decides.** A client sends only a grid; the server compiles it and computes every number. Never trust or send
   client numbers. Visuals are drawn from what the server says happened, never from a guess.
3. **Deterministic.** No random damage, no AI. The same grid always gives the same spell.
4. **Every item must exist and be obtainable in survival**, in vanilla 1.21.1 or Create 6.0.10. Check the registered id and
   its source, add it to `docs/ITEMS.md` and `src/test/resources/known_items.txt`; the build fails on an unknown one. Never
   `create:chromatic_compound`, `create:refined_radiance` or `create:shadow_steel` (registered, not obtainable).
5. **Numbers live in data** (`src/main/resources/data/runemagic/`), not in code.
6. **The rules engine stays pure Java.** `src/engine` compiles against Gson only; no Minecraft import.
7. **Mana is Create honey.** Do not add a fluid for it.
8. **Fair in PvP:** x0.6, then 12 HP per cast per player; second root or silence in 10 s lasts half, the third none. Falls after a launch are *not* capped, on
   purpose: players face the full consequence of being thrown. Filters and shake never hamper a player the caster can harm.

## Build and test

JDK 21. Create and JEI come from their public mavens on the first build; after that `--offline` works.

```
./gradlew build                    # compile + unit tests; the jar is in build/libs
./gradlew runGameTestServer        # in-game tests, no window
./gradlew build runGameTestServer --continue   # both: run this before every commit
./gradlew runClient -Pvfxshoot=<absolute dir> -Pvfxonly=<mode>    # scripted screenshots in <dir>/screenshots
tools/hidden/run.sh ./gradlew runClient ...                        # Linux: same, the window never shows, no sound
```

Modes of `-Pvfxonly` are in `client/VfxShoot.java`: `ui`, `group`, `charge`, `massive`, `vfx2` (every template), `showcase`,
`escapement`, ... Add a scene there for what you make. A visual change is not done until you have **looked** at its pictures.

## Where things are

| Path | What |
|---|---|
| `src/engine/java/com/runemagic/engine` | Grid to spell: `SpellCompiler`, `SpellRules`, `WandReadings`, `Synergies`, `Reactions`, `DamageLedger` (caps), `GridMove` |
| `src/main/java/com/runemagic` | `SpellCaster` runs a spell on entities; `Deliveries` (shell, drone, blade, barrier), `Pillar`, `Uplift`, `Zenith`, `GravityWell`, `Ricochet`, `Barrage`, `Charging`, `WandItem`, `RuneData` (datapack loading and sync) |
| `.../vfx` | Server side of visuals: what happened, as packets (`CastFx`, `FxImpact`, `ChargeFx`...) |
| `.../client/vfx` | Drawing: `ShapeFx`, `HitFx`, `PhaseFx`, `ChargeShow`, `GearCircle`, `BlastFx`, `Spectacle`; `style/` one class per element; `setpiece/` one picture per massive spell |
| `.../client/post`, `.../client/cinematic` | Screen filters and shake; camera styles |
| `.../client/WandScreen`, `.../client/ui` | The grid screen and the interface kit |
| `data/runemagic/` | `rune`, `wand`, `template`, `reaction`, `synergy`, `spell_rules`, `mob_bonus`, `recipe` |
| `tools/art` | Generators of every texture |
| `docs/VFX.md`, `docs/VFX-PASS2.md` | Full visual reference: ramps, sprites, sounds, element x shape table, set pieces, filters. This file wins where they differ |

## How a spell works

- The core turns clockwise at the wand's RPM. Neighbours mesh up, right, down, left. **Each mesh reverses direction; a Shaft
  keeps it.** Large cogs halve or double the speed after them. Speeds stay within 16 to 256 RPM.
- **Order:** Shape first, then the Elements and Modifiers it carries. A Trigger is a clutch: what follows is a second stage.
- **Direction is polarity:** clockwise pushes, burns, damages, heals; counter-clockwise pulls, holds, drains, shields.
- **Speed is character:** slow = damage, duration, area; fast = range. A stat is `base * (rpm / 32) ^ exp`.
- **Stacks** of n the same: strength n^0.75, stress n^1.3. From 95 % of the capacity a spell is overcharged: 15 % stronger, 15 % longer charge, double
  cooldown. From 75 % it is *massive*: long charge, and on the bigger wands its own cinematic.

## Damage: keep it coherent

**A spell that costs clearly more must hit clearly harder.** All damage (`damage`, `drain`, `impact`, `crush`, reactions) is
multiplied by the size of the whole spell:

    growth = max(1, stress / 32) ^ 0.48       x1.0 at 32, x1.7 at 100, x2.4 at 200, x3.4 at 400, x4.2 at 640

Stress counts here as if no rune were polished, so polishing never weakens. Both numbers are in `spell_rules/default.json`.

Guide per target, everything landing, no bonuses: small (under 60 stress) 5 to 25 HP; medium (100) 15 to 40; andesite's
biggest (200) 50 to 90; brass massive (400) 110 to 210; colossus (630) 150 to 420. Spells made to hold, heal, silence or
sweep a crowd sit at the low end. Uplift as main rune is the one favourite: about 1.5 times its neighbours, because being
thrown must hurt.

Base damage at 32 RPM: Fire 8 (+3 s burn), Storm 6 (4 ccw), Frost 5, Void 5, Life drain 5, Earth 4, Uplift impact 20, well
implosion 12, reactions 3 to 5. Caps per target and cast are in `wand/*.json` and must leave templates room.

`DamageBalanceTest` prints every template's damage and fails if a massive spell is outdone by one a third of its cost, or a
cap swallows a template. Change the data, run it, read the table. A massive control spell goes in its `NOT_FOR_DAMAGE` list.

## Recipe: add a spell (template)

1. `data/runemagic/template/<id>.json`. Copy a neighbour. `grid` is one string per row (`.` empty, `core`, rune ids),
   on that wand's slots. `role` is one of `pve_clear`, `control`, `pvp_duel`, `support`, `utility`, `massive`. `text` says plainly what happens;
   `lore` is one dry, short line. `order` sorts the list. Check every gear's direction: a cog next to a cog turns the other way.
2. Run the tests: it must compile, fit the wand and sit in the damage guide.
3. Massive: give it a set piece (below). Otherwise its look comes from its runes, for free.
4. Shoot it, look, fix. Update the count of templates in `README.md`, `neoforge.mods.toml` and `M2EngineTest` (it expects the exact number).

## Recipe: add a rune

Good runes add a *verb*, work with every Shape, and mean something in both directions or say why not.

1. **Data:** `rune/<id>.json` (family, stress, stats or `cw` / `ccw`). Stress tells its worth: Fire 24, Power 20, Echo 60.
2. **Engine**, only if the data cannot say it: `SpellCompiler` / `SpellRules` (limits in `DEFAULT_LIMITS`), with a unit test.
3. **Game:** an element goes in the switch of `SpellCaster.applyElement`; a modifier or trigger gets its own class like `GravityWell` or
   `Ricochet`. Damage goes through `SpellCaster.addDamage`, so caps and PvP rules hold. Think of every wand, Echo, Split,
   triggers, Deployers, bosses and allies.
4. **Item:** id in `ItemIds`, plain and polished models, `item/<id>_rune.png` and `gui/glyph/<id>.png` from
   `tools/art/generate.py`, then the screen's icons with `tools/art/ui/GenUi.java`; two sequenced-assembly recipes (plain and polished blank).
5. **Words:** `lang/en_us.json` (name, `.desc` or `.cw` / `.ccw`, stat names), `RuneJei`, `README.md`, the manual.
6. **Look and sound:** below. 7. **Tests:** a case in `CastingGameTests.cases()`, the count in `M2EngineTest`, one GameTest
   for what is new. Add synergies or a template that shows it off.

A new element also needs: `FxLook` ramps, an `ElementStyle`, `SpellSounds`, a reaction with each other element and one with itself,
`mob_bonus`, and its case wherever elements are listed: `HitFx`, `ChargeMotes`, `ChargeSound`, `FxSound`, `BlastFx`, `Spectacle`,
`ScreenFx`, `Ui`, `TrainingDummyRenderer`, `SpellCaster.particle`, the list in `RuneJei`. Grep for `"frost"` to find them all.

Regenerating art: `python3 -I tools/art/generate.py src/main/resources/assets/runemagic`, then
`git checkout src/main/resources/assets/runemagic/textures/item/power_rune.png` (edited by hand), then
`java tools/art/ui/GenUi.java src/main/resources/assets/runemagic/textures`. Effects: `tools/art/vfx/generate.py`. Check `git diff` afterwards.

## Visual style

**In one line:** clockwork anime magic: pixel sprites under soft, stylised glowing light, with brass gears always turning.
Impressive and weighty, still Minecraft: neither photo-real nor plain blocky.

**See it:** `docs/examples/` holds about 100 screenshots sorted by theme; its `README.md` says which to open first.

### The six laws

1. **The gears show.** Every cast has a brass circle of teeth turning at the real speed and direction.
2. **Clockwise goes out, counter-clockwise comes in.** Rings grow and sparks leave, or rings close and tethers pull.
   Fast = thin, quick, high-pitched; slow = fat, heavy, low.
3. **Visuals tell the truth.** Radius, range, angle and targets are the server's. Decoration stays inside them.
4. **Size follows power.** A small spell is crisp and short. A massive one fills the view, in several beats. Never give a
   small spell a big one's show: if everything shouts, nothing does.
5. **Never one puff.** Charge, beat, release, travel, impact, second wave, linger: at least three for a small spell, all for a massive one.
6. **Readable first.** Tells (trap ring, root crust, silence cog, warning circles) survive every quality setting.

### Elements: a verb each, not just a colour

| Element | Moves like | Ramp, hot core to edge | Made of | Leaves |
|---|---|---|---|---|
| Fire | licks and rolls, rises | `FFF6CF FFC247 F2661B 8C2A12` | flame tongues, embers that bounce, late smoke | scorch, glowing cracks |
| Frost | snaps, then hangs still | `FFFFFF D8F6FF 8FD3F4 4C86C6` | crystals grown in 4 ticks, glitter, ground mist | ice sheet |
| Storm | strikes and stutters | `FFFFFF EAF2FF 9CC0FF 6B5BE0` | jagged bolts redrawn every 2 ticks, forks | branching burn |
| Earth | heaves, then drops | `F1D9A0 C9A266 8E6B43 5A4630` | slabs, spikes, dust, pebbles; **no glow** | cracked ground |
| Life | blooms and breathes | `FFFFFF F3FFC8 9BE36A 3FA34D` | braids, petals, fireflies; crimson when draining | flowers, moss |
| Void | folds and vanishes | `D4B5FF 7B3FD1 2A0F4F 0B0614` | **dark body, bright violet rim**, things that lag | a shrinking stain |

Metal is brass `FFE9A3 E7B957 B3802F 6E4A1C` or andesite `A9A99D 7E7F76 55564F`; honey gold is `F5B83D`. Mixed elements keep
their own colours side by side; never blend them. The ramps in code are in `FxLook`; take them from there.

### How to draw it

- Sprites: grey pixel art, 8 to 64 px, few tones, nearest filter, tinted by the ramp. Glow is an additive layer *under* or
  around them. Big shapes are ribbons, decals, meshes (`VfxRibbon`, `VfxDecal`, `VfxMesh`) or sculpted models (`VfxSculpt`,
  for a dragon's head or an axe), not heaps of particles. Budgets per cast: 100 / 320 / 800 particles, 2000 for a set piece (`FxMath`).
- Curves: pop, burst (out), collapse (in), fade, flicker (`FxMath`). Never linear fades on light. Nothing teleports: it grows,
  overshoots, settles.
- White is for the core and two or three ticks. If the element's hue is gone in a still picture, there is too much white.
- Never dark blots on the ground, opaque planes, or plain vanilla particles as the main picture.
- Sound in layers, vanilla and Create events only, pitch from RPM; counter-clockwise 10 % lower.
- All randomness comes from the cast's seed, so every player sees the same bolt. Everyone near sees the spell.

### Charge, camera, screen

- **The charge is at the wand and around the caster, and only there.** It grows with time, power and element; at ready it
  locks, flares and bursts into rays. **No "ready" text, no ring or bar at the crosshair.** Bigger spells charge longer.
- **The camera moves only for the biggest spells**, and never the same way twice: `CameraStyle` picks among directing styles by
  spell. While it runs, the whole HUD is hidden. Small spells never take the camera.
- **Filters** (`ScreenFx`, strengths in `FilterTable`): impact frames, speed lines, ripples, frost lens, heat shimmer, cracks,
  broken glass. At most a signature one per spell on top of its element's. Explosive, Power-heavy spells hit the screen harder (`BlastForce`).
- **Flashing:** `reduceFlashing` is on by default. No full-screen brightness change twice within 10 ticks. Keep it so; every
  new filter needs its calmer version, and honours the settings in `ClientConfig`.

### A set piece for a massive spell

Register it under the template's id in `HeatPieces`, `ColdPieces` or `SpiritPieces`: `cast`, `impact`, `echo`, and a `signature`
filter. Start from **one image you can name** ("an eclipse rises and falls back in fire"), not from a list of effects. The
common spine (circles, sky, shockwaves, aftermath) is drawn for you. Add its camera styles to `CameraStyle.SUITS`.

### Interface

Blocky Create workshop: brass frames with rivets, dark planks, sockets, cogs, the game's own font. One texel per interface
pixel, whole pixels only; nothing scaled, rotated or blurred (a cog turns in drawn steps). Use `Ui` and `UiScreen`, never
vanilla widgets. Gold = chosen, green = fits or clockwise, orange = counter-clockwise, red = wrong, teal = synergy. Icons sit
centred to the pixel. Screens must work in the smallest window (424 x 236).

## Writing and code

- Player text: short, plain, concrete; say what happens, then the number. Names are two words of image ("Cold Snap").
- Comments say why. Follow the file around you. Small commits, tests green.
- GameTests: use one batch per test that watches packets or spans plots; compare damage with `Scene.lost`, which adds the growth.
