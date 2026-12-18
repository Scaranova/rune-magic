# Rune Magic 1.0.0

Magic built out of Create. A wand is a small gearbox: you mesh runes on its grid like cogs, and the gear train is the spell.

Needs Minecraft 1.21.1, NeoForge 21.1.228 or newer and Create 6.0.10 or newer. Install it on the server **and** on every
client. JEI is optional.

![Dragon's Exhale](docs/images/dragons_exhale.webp)

| | |
|---|---|
| ![The wand screen](docs/images/wand_screen.webp) | ![Black Sun](docs/images/black_sun.webp) |
| ![Colossal Lance](docs/images/colossal_lance.webp) | ![Artillery Strike](docs/images/artillery_strike.webp) |

## How to start

1. Craft a **Rune Manual** (book + andesite alloy) if you want the short version in game.
2. Craft an **Andesite Wand**: a diagonal of stick (bottom left), andesite alloy (centre), cogwheel (top right).
3. Make a **Point** rune and a **Fire** rune (next section).
4. Sneak + use the wand to open its grid. Put the Point next to the core and the Fire next to the Point, then **Save**.
   The runes move from your inventory into the wand.
5. Put a honey bottle in your other hand and sneak + use the wand to fill it.
6. Hold use to charge the spell. When it is ready (a chime, and the circle at the wand locks and bursts
   into white-hot rays) aim as long as you like and let go. Letting go early cancels it and costs no honey.

Bigger spells charge longer: about 0.4 s for a small one, 1 s for a medium one, 1.8 s for a large one and 2.5 to 4 s
for a massive one. The Blade Wand is quicker, the Colossus Wand slower. The grid screen shows the time. While you
hold, you walk as slowly as with a drawn bow, and everyone near can see and hear when you are ready. A Deployer
charges the same time and fires by itself.

Spells built on Power runes, and anything that bursts in fire, explode: debris, smaller blasts, a cloud and a glowing
crater, with a pressure wave, a jump of the view, charred edges and, for the most violent, a screen that cracks like
glass. The more Power, the stronger. These are looks only: the damage and the area stay what the grid screen says.

Big spells also colour your screen (speed lines, frost, heat shimmer and the like) and shake your view. All of it can be
turned down or off in the config: screen filters, screen shake, reduced flashing (on by default) and flashes. See the
client settings below.

The grid screen draws the wand itself: the core at the top under its gem, a spine of slots running down to the
handle, and branches off the spine. Only the slots take runes; runes mesh with the slots next to them, along the
links drawn between them. To move several runes at once, draw a box around them (or Shift + click them, or Ctrl+A), then
drag them or use the arrow keys. Delete, or a drop on the rack, takes them out. Each turning rune shows its cog, its direction (green ↻ clockwise, orange ↺
counter-clockwise) and its speed.

The **Templates** button in the grid screen lists 79 ready-made spells, with search and a role filter. A spell is
greyed out until you carry the runes for it.

## Crafting chain

1. **Blank rune:** mix andesite alloy + rose quartz in a Mechanical Mixer (makes 2). Sandpaper turns it into a
   Polished Blank Rune; runes can be assembled from either.
2. **Every rune is a sequenced assembly** on a blank rune: deploy the rune's ingredient, press, deploy sand paper.
   Triggers (marked *) need a Clutch deployed right after their ingredient.

| Family | Rune: deployed ingredient |
|---|---|
| Shape (where) | Point: flint. Line: prismarine shard. Cone: propeller. Sphere: slime ball. Chain: super glue. Trap: string. Pillar: lightning rod. |
| Element (what) | Fire: crimsite. Frost: asurine. Earth: ochrum. Life: veridium. Storm: electron tube. Void: scoria or scorchia. |
| Modifier (how much) | Power: blaze powder. Range: spyglass. Duration: amethyst shard. Split: prismarine crystals. Echo: echo shard. Uplift: wind charge. Zenith: glowstone dust. Gravity Well: ender pearl. Ricochet: slime block. |
| Trigger (when)* | On Hit: brass hand. After Delay: clock. On Expiry: phantom membrane. On Redstone: redstone dust. Escapement: precision mechanism. |

3. **Gears**, each with a Deployer: a shaft = blank rune + Create shaft; a large cog = blank rune + Create large cogwheel
   (halves the speed); deploy a cogwheel on that one for the doubling large cog.
4. **Spell cards**: deploy a brass nugget on paper.

JEI, if installed, shows every recipe.

## Honey

Honey is mana. Each wand has its own tank, and a cast burns about a quarter of the spell's stress in mB.

- Honey Bottle: +250 mB (you get the glass bottle back).
- Create Honey Bucket: +1000 mB (you get the bucket back).

Hold the honey in your other hand and sneak + use the wand. Wands also accept honey as a fluid.

## The gear rules

- The **core** turns clockwise at the wand's speed. Rotation spreads to neighbouring cells (up, right, down, left).
- Two meshing runes turn in **opposite directions**. A **shaft** passes the direction on unchanged.
- **Direction is polarity.** An element does one thing clockwise and another counter-clockwise (Life heals or drains).
  Hold Shift on a rune to read both.
- A **large cog** halves or doubles the speed of everything it drives. **Slow** runes hit harder and last longer,
  **fast** runes reach further.
- Two paths that meet must agree on direction and speed, or the train **jams**. Every rune must be connected to the core.
- A **Shape** comes first; the elements and modifiers behind it belong to it. Several Shapes fire at once.
- A **Trigger** is a clutch: what it drives waits until the trigger fires, then casts as a second stage.
- **Stacking** the same rune in one effect makes it stronger with diminishing returns (x1, x1.68, x2.28) and dearer.
- **Bigger spells hit harder.** All damage grows with the spell's stress: x1 up to 32, x1.7 at 100, x2.4 at 200, x3.4 at
  400. Polished runes count in full here, so polishing never costs damage.
- Every rune adds **stress**. Over the wand's capacity the spell does not cast, and the cell that breaks it turns red.

## Synergies and overcharge

- **Reactions:** two elements that hit the same target react (Fire and Frost make Blinding Steam, and so on: 21 in all).
- **Rune synergies:** some runes help each other when one Shape carries both, such as Cone and Fire (Bellows: longer burns)
  or Void and Gravity Well (Black Hole). Datapacks can add more in `data/<namespace>/synergy/`.
- **In the wand screen** teal frames mark the runes that work with the one you point at or hold, and the slots where the
  one you hold would start a synergy. Those at work are listed above the spell; point at one to see its runes.
- **Overcharge:** a spell that uses 95 % or more of the wand's stress hits 15 % harder and reaches 5 % further,
  but takes 15 % longer to charge, and the wait before the next cast is twice as long.

## Wands

| Wand | Slots (frame) | Speed | Stress | Honey (mB) | Max damage per target | Main ingredients | What it does |
|---|---|---|---|---|---|---|---|
| Andesite | 12 (3x6) | 32 | 256 | 1000 | 90 | stick, andesite alloy, cogwheel | Plain spells. Start here. |
| Blade | 17 (3x7) | 32 | 320 | 1500 | 160 | iron sheets, polished rose quartz, andesite alloy | Held in the off hand, charges your melee weapon; the spell goes off with a swing or a hit. |
| Brass | 21 (5x7) | 32 | 512 | 2000 | 240 | stick, brass ingot, precision mechanism | Plain spells, bigger. |
| Mender | 17 (3x7) | 32 | 448 | 2500 | 120 | glistering melon, honeycomb, veridium, brass ingot | Help goes to allies and you, harm to others. 60 % damage. |
| Sentinel | 17 (5x5) | 32 | 512 | 5000 | 205 | propeller, electron tubes, precision mechanism, brass casing | Launches a drone that fires the spell at nearby hostiles, up to four times; each volley costs the spell's honey again. |
| Ward | 23 (5x7) | 16 | 512 | 2500 | 220 | sturdy sheets, powdered obsidian, polished rose quartz, brass ingot | Turns the spell into a wall, dome or shield. |
| Artillery | 26 (5x8) | 64 | 640 | 3000 | 270 | spyglass, precision mechanism, gunpowder, brass casing | Lobs the spell as a shell, up to about 60 blocks away. Slow to charge, blind up close. |
| Colossus | 34 (7x8) | 32 | 800 | 5000 | 420 | echo shard, diamond, sturdy sheet, precision mechanisms, golden sheets, large cogwheel, brass casing | Giant spells from a central core. You can barely walk while casting. |
| Grimoire | 21 (5x7) | 32 | 448 | 3000 | 185 | precision mechanism, spell cards, book, brass sheet | Holds four spells, one per page. |

**The Grimoire** keeps a full set of runes on each of its four pages, with one honey tank for all. Hold `R` (change it in
Controls) for the wheel, point at a spell and let go; scrolling and the keys 1 to 4 work too. In the grid screen the tabs
I to IV turn the pages.

**The Training Dummy** (hay block, sticks, andesite alloy) cannot die: it measures. Over its head it shows the last hit,
the total, the damage per second, how high it was thrown and how much each rune did, with falls and burning apart. A few
seconds after the last hit it goes back to its place. Use it with an empty hand to clear the report; sneak + use picks
it up.

Spells only affect creatures: they never place or break blocks. A Create Deployer holding a loaded wand casts it.

## PvP settings

By default spell damage between players is multiplied by 0.6 and capped at 12 HP (6 hearts) per cast and target.
Set `pvpDamageMultiplier = 0` to turn spell damage between players off. Deployer-cast spells leave players alone by
default. Spell cinematics are off for a caster who was in PvP in the last 10 seconds. See the server settings below.

**Zenith casts from above.** The Shape comes from a point 12 blocks above you (16 with two Zeniths), down onto what you
aim at: a Line, Point or Chain runs down to the target, a Cone opens downwards, a Sphere is dropped on it. A glint at
that point warns everyone for 8 ticks before the strike. The point stays under the first block above your head, and a
roof between it and the target stops the strike. On the Artillery Wand the shell leaves the sky point, one per copy
with Split (no barrage). It also works from the Sentinel drone (above the drone) and Sweep Blade charges. Pillar, Trap
and the Ward Wand's barriers ignore it. Templates: Sky Lance, Sky Battery, Anvil Drop.

**Gravity Well gathers a crowd.** Where the spell lands, a well drags every enemy near to one point. Counter-clockwise it
holds them for about 2 seconds; clockwise it pulls for 1 second and ends in an implosion (12 damage at 32 RPM) at its
heart. Follow it with an After Delay and a Pillar, or call a shell on it. Walls block the pull, bosses and allies are not
moved, and a player caught again within ten seconds is held half as long, then not at all.

**Ricochet bounces.** Point, Line, Chain and Cone come back off walls, twice per rune, and gain 25 % damage at each bounce;
an artillery shell hops on before it bursts. The other shapes, the Mender's aimed help and the Ward Wand ignore it.

**The Escapement repeats.** This trigger casts what follows it several times (5 beats at 32 RPM, 4 at 16, 8 at 128), the
last beat half as strong again. All beats together deal about 1.5 times the spell, within the wand's cap, and the honey is
paid once, through the rune's stress. Its direction says where it beats: **clockwise** where the Shape before it landed,
**counter-clockwise** from your wand, following your aim. Right on the core it turns counter-clockwise and needs no Shape
before it. Duration adds beats. One per spell, and the wand rests until a burst from it is over (a burst set off by a
Trap, or by a charged blow, starts when it is sprung and does not hold the wand). Shields, blinks and helpful reactions
come once per cast, not at each beat. The Sentinel's drone fires the beats itself in every volley, and a charged blade's
blow goes on beating in the creature it struck while you stay within 8 blocks. Templates: Clockwork
Gatling, Jackhammer, Standing Storm.

**Uplift hits hard.** Besides the launch, a clockwise Uplift deals damage of its own to what it launches (20 at
32 RPM, more at low RPM and in bigger spells), within the wand cap and the PvP limits. When Uplift is the spell's main
rune (as many Uplift as element runes, or more) it hits in full: Rising Lance deals about 39, the most of any spell its
size, and Colossal Lance about 172. Beside more elements it hits for a quarter. Massive casts launch higher (x1.25).

**Falls are not covered by those limits.** A spell that launches or slams a player (Uplift) leaves them with ordinary
vanilla fall damage: it ignores the 0.6 multiplier, the 12 HP cap and the wand's cap, and it can kill. A server can
change this with `upliftPlayerHeightCap` and `displacementFallUnderCaps`, both off by default.

## Config reference

### Server: `<world>/serverconfig/runemagic-server.toml`

| Key | Default | Range | Meaning |
|---|---|---|---|
| `maxDamagePerCast` | 1000.0 | 0-1000 | Ceiling on what one cast deals to one target, in HP. Each wand's own cap is lower. |
| `pvpDamageMultiplier` | 0.6 | 0-10 | Multiplier on spell damage from a player to a player. 0 disables it. |
| `pvpDamageCap` | 12.0 | 0-1000 | Most damage one cast deals to one player, in HP, after the multiplier. |
| `castCooldownTicks` | 10 | 0-1200 | Wand cooldown after a cast, in ticks (20 = 1 s). |
| `rootWindowSeconds` | 10 | 0-600 | Diminishing roots: within this window the next root lasts half and the one after is cancelled. |
| `cinematicsWhilePvpTagged` | false | | Allow spell cinematics for a caster who was recently in PvP. |
| `cinematicPvpTagSeconds` | 10 | 0-600 | How long PvP damage, dealt or taken, keeps a caster tagged. |
| `deployerCooldownTicks` | 20 | 1-1200 | Least ticks between two casts by the same Deployer. |
| `deployerTargetsPlayers` | false | | Whether Deployer-cast spells may hit players. |
| `trapVisibleRange` | 8.0 | 0-96 | How close a player the trap could harm must be to see it (as a faint ring). |
| `upliftPlayerHeightCap` | false | | Cap how high Uplift launches a player (a 4-block fall at most). Off: players are launched like mobs. Repeated launches still diminish (half, then cancelled). |
| `displacementFallUnderCaps` | false | | Charge the fall after a spell launch to the cast's damage caps and the PvP multiplier. Off: ordinary vanilla fall damage, which can kill. |

### Client: `config/runemagic-client.toml`

Also in game: Mods, Rune Magic, Config.

| Key | Default | Range | Meaning |
|---|---|---|---|
| `spellCinematics` | true | | Short camera move on massive spells; the HUD is hidden meanwhile. Skip with Esc or a movement key. |
| `cinematicIntensity` | FULL | FULL, CALM, OFF | CALM keeps the framing but drops whip pans, rolls, slow motion and rides. |
| `effects.vfxQuality` | FULL | FULL, REDUCED, MINIMAL | REDUCED halves the particles; MINIMAL keeps only what you need to play. |
| `effects.screenShake` | 60 | 0-100 | Camera shake, in percent: charge tremble, release kick, impact rumble, the jump of a blast (vanilla's FOV Effects slider counts too). A hostile spell that hits you shakes your view too. The view moves, never your aim. |
| `effects.screenFilters` | FULL | OFF, SUBTLE, FULL | Screen effects of big spells. SUBTLE: faint colours and overlays only. Mostly off with a shader pack. |
| `effects.reduceFlashing` | true | | One soft frame instead of strobing or inverted ones; no full-screen brightness change twice within half a second, and the biggest flashes in the world at half strength. |
| `effects.flashes` | true | | Flashes of light on the screen and the large ones in the world. |
| `effects.spectacleSky` | true | | Darken the sky around the caster of the biggest spells. |
| `effects.castGlyphs` | true | | The turning gear circle at the wand on a cast. |
| `effects.othersMultiplier` | 0.6 | 0-1 | Particle multiplier for other players' spells. |
| `effects.particleCap` | 3000 | 0-20000 | Most spell particles alive at once. |
| `effects.translucentOnly` | false | | Plain translucent glow instead of additive light. Automatic with a shader pack. |

## Credits and license

Rune Magic is released under the MIT License (see `LICENSE`), copyright 2026 Scaranova.

Built by Scaranova. Built on Create by the Create team (simibubi and contributors).

## Building from source

```
JAVA_HOME=<JDK 21> ./gradlew build
```

The first build downloads Create and JEI from their public mavens; after that `--offline` works. In-game tests:
`./gradlew runGameTestServer`.

To add or change runes, spells and effects in the same style, with or without an AI agent, start from [`CLAUDE.md`](CLAUDE.md).
The rules as implemented are in `docs/ENGINE.md`, the visual reference in `docs/VFX.md` and `docs/VFX-PASS2.md`.
