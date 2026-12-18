# Visual effects, part 1: the look

The art direction the effects were built from. `CLAUDE.md` holds the rules in force today; where this file and the code
disagree, the code and `CLAUDE.md` win. Part 2, `VFX-PASS2.md`, adds phases, element signatures, set pieces and filters,
and replaces sections 3, 10 and 12 here for budgets, camera shake and flashes.

## 1. Style pillars

1. **Pixel sprites, cinematic light.** Sprites stay pixel art (8, 16 or 32 px, nearest filtering, 4 to 6 colour
   stops), so the look stays Minecraft. The realistic feel comes from *motion and light*: soft alpha fades, additive
   glow layers under the pixel sprites, eased curves, secondary motion (smoke after fire, steam after frost, dust
   after impact), and sound layers. Do not use smooth high-res textures, bloom shaders or real-photo smoke.
2. **The gear train is visible.** Every cast shows a brass glyph circle whose teeth turn at the real speed and
   direction. Polarity and RPM are never decoration:
   - **CW reads outward.** Particles leave the source, shock rings grow and arcs strike.
   - **CCW reads inward.** Particles converge, rings collapse and tethers pull.
   - **Speed shows in motion.** High RPM means thin, fast, long trails and a higher pitch. Low RPM means fat, slow,
     heavy layers and a lower pitch.
3. **Visuals tell the truth.** Every radius, cone angle, beam length and arc hop comes from the server's compiled
   stats, never from a guess. A player who knows the look reads the spell's real reach. PvP fairness depends on it.
4. **Same picture on every client.** The server sends one cast descriptor with a seed (section 2). All jitter
   (arc zig-zags, spark directions, flicker) comes from that seed, so every observer sees the same lightning.
5. **Readable first.** Gameplay tells survive every quality setting (section 12). Beauty layers scale down, tells
   do not.

## 2. What the client renders from (S2C, client renders only)

The server never waits for visuals. The visuals come from three sources:

- **Cast event:** sent once at release. It carries the glyph, the cells and the resolved shape stats.
- **Impact event:** sent per stage, hop or trigger firing, when it resolves. It carries the real hits in hit order
  and the values actually applied (after the damage cap and diminishing CC).
  - A Point still in flight, a Chain hop or a Trap 30 s later all render from this event, never from the cast.
  - A cancelled third root draws no crust.
- **Persistent state:** rendered from synced entity or status data for as long as it exists. This covers the root
  crust, the silence cog, shield plates, slow and burn overlays, reaction marks, trap glyphs and the steam cloud
  entity. A player who arrives late still sees the truth, and the tell ends when the server state ends (a death, a
  drained shield).

Cast event fields:

| Field | Meaning |
|---|---|
| `seed` | int, `hash(caster uuid, game time, cast counter)`; drives all randomness |
| `caster`, `origin`, `look` | entity id, wand-tip position, aim vector |
| `scale` | `small` / `medium` / `massive` (section 3) |
| `core_rpm`, `wand` | core speed; `andesite` or `brass` (glyph material) |
| `cells[]` | per occupied cell: piece id, row, col, rpm, cw/ccw, BFS order index (for the glyph ripple) |
| `effects[]` | per effect: shape id, the shape's resolved stats, elements `[id, polarity, stack n, rpm]`, modifiers, `reaction` id if any |
| `stage` | 0 for the core stage. Triggered stages send their own cast event when they fire. |

Impact event fields: `seed` (the cast seed + the hop index), the effect index, `hits[]` (entity ids in hit order),
the applied values per hit, and the reaction id if one fired. In the rest of this file, `hits[]` means the impact
event.

## 3. Scales (thresholds proposed except the massive one, which is ordered)

Scale = total stress / wand capacity: **small < 40 %**, **medium 40 to 75 %**, **massive ≥ 75 %**.

| | small | medium | massive |
|---|---|---|---|
| Glyph circle | 1 ring at wand tip, 0.6 block | 2 meshing rings, 0.9 block | 3 rings at the tip + a ground circle (radius 2.5) showing the actual grid |
| Layers per effect | core + 1 secondary | core + 2 (adds smoke/steam/dust after-layer) | core + 3 + shockwave + debris + light pulse |
| Particle multiplier | x1 | x2 | x4 (within the budget of section 12) |
| Emissive light | sprite glow only | + ground glow decal r=2 | + ground glow r=4, light pulse 0.4 s |
| Screen shake | none | none | caster and observers, small (section 10) |
| Sound layers | 1 to 2 | 2 to 3 | 3 to 4 (adds a low tail) |
| Linger (after-layer life) | 0.5 s | 1.2 s | 2.5 s |

**Stacks:** an element stack of n multiplies sprite size by `n^0.375` (the square root of its strength
`n^0.75`) and particle count by `n^0.75`. The look grows with power without filling the screen.

## 4. The gear glyph circle (house signature)

- **Material:**
  - Andesite wand: ring `#A9A99D → #7E7F76 → #55564F` with brass tooth tips.
  - Brass wand: ring `#FFE9A3 → #E7B957 → #B3802F → #6E4A1C`. Translucent body, additive teeth edge.
- **Rotation:** the ring turns at the real core RPM: 6 × rpm degrees per second, so 32 RPM is 192°/s. Above
  64 RPM the rate is compressed to `384 × (rpm/64)^0.5` °/s, so it never strobes or looks reversed at 256. Its direction
  is clockwise as seen by the caster. Medium and massive add an inner ring that turns the opposite way at the gear
  ratio. Their teeth visibly mesh: the circle is a gear pair, never just a halo.
- **Ripple:** the rune icons of the grid light up one after another in
  BFS order, 1 tick each, tinted by element. The player watches power travel through the train. A trigger cell
  shows as a disengaged clutch, a split ring, until its stage fires. Then it snaps shut and its own small ring
  ripples.
- **Ground circle (massive only):** a flat decal with the full grid drawn as cogs at their cell positions, each
  turning at its own RPM and direction. Large cogs are drawn larger. The ring fades with ease-out over 1.5 s after
  release.
- **Timing:** the server casts instantly, so the glyph plays *with* the release, never before it:
  - Ease-out-back pop-in over 3 ticks.
  - Hold 6 ticks (small), 10 (medium) or 20 (massive).
  - Fade over 6 ticks.

  If a real cast time is ever added, the glyph fills it.
- **Sound:**
  - Glyph spin: `create:cogs`, pitched by RPM (section 11), at volume 0.35, 0.5 or 0.7 by scale.
  - Clutch engaging (a trigger fires): `create:wrench_rotate`.
  - Massive adds `minecraft:block.beacon.power_select` at pitch 0.7 at the ring's pop-in.
- **Honey cost tell:**
  - Each cast drops 1 to 3 `minecraft:falling_honey` particles from the wand, by mB spent.
  - A failed cast for low honey sputters `minecraft:dripping_honey` and plays `create:deny`.
  - A failure from a jam or from going over capacity throws 6 brass `minecraft:crit` sparks from the wand, plays
    `minecraft:block.chain.break` and `create:deny`, and the glyph ring cracks and falls in 8 ticks.

## 5. Elements

Colour ramps run from birth to death, hot core to cool edge. "Add" means additive blending on a custom render type.
"Tr" means translucent (`PARTICLE_SHEET_TRANSLUCENT`). Every additive layer has a translucent fallback (section 12).
Custom sprites are named in `runemagic:` and listed in the manifest (section 13). They are grayscale unless noted and
tinted with the ramp.

### Fire (`damage`, `burn_seconds` CW; `slow` CCW, "drains heat")
- **Ramp:** CW `#FFF6CF → #FFC247 → #F2661B → #8C2A12 → #3B2A26` (the end is smoke). CCW `#FFB070 → #C2603E → #6B6A72 → #3A3A40` (cooling to ash).
- **CW (burn):**
  - **Sprites:** `flame_lick` (16 px, 8 frames, Add, flipbook per particle, drifts up 0.04 blk/tick). `ember`
    (8 px, 4 frames, Add, ballistic with gravity −0.02, life 20 to 40 ticks). `smoke_puff` after-layer (16 px,
    8 frames, Tr, grows 1→2.5x, life 30 to 60). Vanilla accents: `minecraft:flame`, `minecraft:small_flame`,
    `minecraft:lava` (massive impact only).
  - **Burning victim:** 2 `flame_lick` per 4 ticks on the hitbox, for `burn_seconds`.
- **CCW (drain heat):** embers are *pulled out* of the target toward the caster's wand, cooling along the ramp.
  Grey `minecraft:white_ash` drifts down on the target. The slowed victim gets a pale ash halo at their feet.
- **Light:** warm emissive sprites, ground glow `#FF9A3C` at 60 % alpha.
- **Sound:**
  - CW: cast `minecraft:item.firecharge.use`, impact `minecraft:entity.blaze.shoot` at pitch 0.8, burning loop
    `minecraft:block.fire.ambient`. Massive adds `minecraft:entity.ghast.shoot` at pitch 0.6.
  - CCW: `minecraft:block.fire.extinguish` and `minecraft:block.lava.extinguish` at low volume.

### Frost (`damage`, `slow` CW; `root_seconds` CCW)
- **Ramp:** `#FFFFFF → #D8F6FF → #8FD3F4 → #4C86C6 → #2B4A7A`.
- **CW (shards):**
  - **Sprites:** `ice_shard` (16 px, 4 rotations, Tr with an Add rim, spins in flight and shatters into 3 to 5
    `frost_mote` on impact). `frost_mote` (8 px, Add, slow fall). Vanilla `minecraft:snowflake` as filler.
  - **Slowed victim:** `minecraft:snowflake` at their feet every 6 ticks.
- **CCW (root):** an ice crust grows on the ground around the victim's feet, as particles only:
  - `frost_crust` decal (32 px, Tr) grows from 0 to 1.2 × the hitbox width in 4 ticks, ease-out.
  - 6 `ice_shard` stand upright around the shins and hold for `root_seconds`.
  - On release they crack: `minecraft:item` particles of `minecraft:ice`, `frost_mote` and a short steam wisp.
  - It is particles only: no block is ever placed.
- **Light:** cool emissive, ground glow `#9FE2FF` at 40 %.
- **Sound:** cast `minecraft:block.amethyst_block.chime` at pitch 1.4, impact `minecraft:block.glass.break` at
  volume 0.5, pitch 1.5, and `minecraft:entity.player.hurt_freeze`. Root: `minecraft:block.powder_snow.step`, then
  `minecraft:block.amethyst_cluster.break` when it breaks. Massive adds `minecraft:block.amethyst_block.resonate` at
  pitch 0.6.

### Storm (`damage`, `knockback`, `chain_targets` CW; `damage`, `pull` CCW)
- **Ramp:** `#FFFFFF → #EAF2FF → #9CC0FF → #6B5BE0 → #2E2570`.
- **Arcs (signature):** procedural ribbons, not sprites.
  - **Shape:** a polyline from A to B with 6 to 12 seeded midpoint displacements. The jitter amplitude is 8 % of
    the length at high RPM and 15 % at low RPM, so a heavy storm looks jagged.
  - **Layers:** a 2 px white core ribbon (Add), a 6 px `#9CC0FF` glow ribbon (Add, 40 %), and 1 or 2 branch forks
    at 30 % length. Each stage re-rolls the seed.
  - **Timing:** life 4 ticks, re-struck once at tick 2 with a new sub-seed, for a real flicker.
  - **Accents:** `minecraft:electric_spark` at both ends.
- **CW (knockback):** a radial gust ring at impact (`shockwave_ring`, Add, 0.3→1.5 blocks in 5 ticks) plus
  `minecraft:small_gust`, or `minecraft:gust` at massive scale.
- **CCW (pull):** arcs strike *from* the victim *to* the caster's aim point. `spark_streak` particles (8 px, Add,
  stretched along velocity) converge.
- **Light:** a white-blue flash on the target, emissive only, 2 ticks.
- **Sound:**
  - Arc: `minecraft:entity.lightning_bolt.impact` at volume 0.35, pitch 1.6.
  - Gust: `minecraft:entity.breeze.wind_burst`.
  - Charge (massive): `minecraft:block.respawn_anchor.charge`.
  - Massive impact: `minecraft:item.trident.thunder` at volume 0.6. `minecraft:entity.lightning_bolt.thunder` is
    reserved for the Storm+Storm and Storm+Frost reactions at massive scale.

### Earth (`damage`, `knockback`, `armour_reduction` CW; `shield`, `slow` CCW)
- **Ramp:** `#F1D9A0 → #C9A266 → #8E6B43 → #5A4630 → #2F2820`.
- **Debris:** `minecraft:block` particles using the block state *under the target*. This only reads the world
  (the vanilla footstep technique) and never changes a block. `pebble` (8 px, 4 variants, Tr, tinted with the
  ramp) is the fallback when the target stands in the air.
- **CW (slam):**
  - A ground-hugging `shockwave_ring` (Tr dust colour, not additive) and `minecraft:dust_plume`.
  - Pebbles thrown up on ballistic paths.
  - Armour reduction shows as 3 `armour_crack` chips (8 px, Tr) falling off the victim at hit.
- **CCW (shield):** 6 `stone_plate` sprites (16 px, Tr) orbit the shielded entity at 0.9 blocks. Their orbit speed
  follows the rune's RPM. The ring visibly thins as absorption is used up: one plate drops per 1/6 of the shield
  lost. A slowed target gets dust at their feet.
- **Light:** none. Earth is the one unlit element, and that contrast reads as weight.
- **Sound:**
  - Slam: `minecraft:item.mace.smash_ground`, or `minecraft:item.mace.smash_ground_heavy` at massive scale, plus
    `create:mechanical_press_activation` at pitch 0.7.
  - Debris: `minecraft:block.basalt.break`.
  - Shield: `minecraft:block.heavy_core.place` when it forms, `minecraft:block.deepslate.break` per plate lost.

### Life (`heal` CW; `drain` CCW)
- **Ramp:**
  - Heal: `#FFFFFF → #F3FFC8 → #9BE36A → #3FA34D`, with honey-gold accents `#F5B83D`, which tie it to the honey
    mana.
  - Drain: `#8E1B3A → #B8435A → #7BC86A`, red at the victim turning green at the caster.
- **CW (heal):** `life_mote` (8 px, Add) rises in a gentle helix around the target for 1 s. 2 to 4 `leaf`
  sprites (8 px, 4 frames, Tr) flutter down. One `minecraft:heart` at the end, per 4 hp healed, max 3.
- **CCW (drain):**
  - A tether ribbon from the victim to the caster: a 4 px Tr ribbon with a slight sag, 4 ticks per hop.
  - Motes travel along the tether to the caster and change colour on the way.
  - The victim emits `minecraft:damage_indicator`. The caster's chest gets a green pulse at arrival.
- **Light:** soft green emissive glow on the motes.
- **Sound:**
  - Heal: `minecraft:entity.allay.item_given` and `minecraft:block.amethyst_block.resonate` at pitch 1.2.
  - Drain: `minecraft:entity.warden.heartbeat` at volume 0.5, then `minecraft:entity.experience_orb.pickup` at
    pitch 0.6 on arrival.
  - Massive heal: `minecraft:block.beacon.activate`.

### Void (`damage`, `blink` CW; `pull`, `silence_seconds` CCW)
- **Ramp:** `#FFFFFF (rim) → #D4B5FF → #7B3FD1 → #2A0F4F → #0B0614`.
- **Rendering:** Void is the only element drawn *dark*. Its body uses `void_swirl` (32 px, 8 frames, Tr, dark),
  and only its rim glows (additive edge).
- **CW (damage, blink):**
  - Damage: a rift tear on the victim, `rift` (16 px, 6 frames, Tr dark + Add rim) opening then closing.
  - Blink: two collapsing rings, at the departure and arrival points, joined by a 2-tick streak of
    `minecraft:reverse_portal`.
- **CCW (pull):** a 2-arm spiral of `minecraft:portal` and `void_swirl` sucked inward along the pull vector. The
  victim trails `minecraft:reverse_portal`.
- **Silence (house tell):** a cracked cog (`silence_cog`, 16 px, 4 frames, Tr) floats above the silenced entity's
  head and turns *backwards*, slowing to a stop. It shows for exactly `silence_seconds`. The tell never scales down
  (section 12).
- **Light:** negative, no glow. The ground decal is a dark vignette `#0B0614` at 35 %.
- **Sound:**
  - Hit: `minecraft:block.respawn_anchor.deplete`.
  - Blink: `minecraft:entity.enderman.teleport`.
  - Pull: `minecraft:block.end_portal_frame.fill` at pitch 0.6.
  - Silence: `minecraft:entity.illusioner.mirror_move`, then `create:haunted_bell_use` at pitch 1.5.
  - Massive: `minecraft:entity.warden.sonic_charge` at volume 0.6.

## 6. Shapes (geometry comes from the stats; the element supplies the layers)

| Shape | Geometry from stats | Emitters and layers | Timing |
|---|---|---|---|
| **Point** | projectile; flight time = `range` / `projectile_speed` | head: 0.35 blk core sprite (element core layer) + Add halo 0.8 blk; trail ribbon, length = 0.6 × speed (fast = long thin streak, slow = short fat comet); sub-emitter 1 particle/tick (2 at massive) | impact burst: 8 / 16 / 32 particles by scale, ease-out spread over 6 ticks |
| **Line** | instant beam from wand to `range`, width = `width` | 2 ribbons (core Add, outer Tr) + `beam_teeth` texture scrolling along the beam at the rune's RPM (gear teeth running down the beam = Create identity); 1 particle per block along the beam | 2-tick ease-in grow, hold 4, ease-out fade 6 |
| **Cone** | apex at the wand, half-angle = `angle_degrees` / 2, length = `range` | particles launched in a seeded fan that exactly fills the cone and reaches `range` in 8 ticks (drag-adjusted); a faint ground arc at the edge | 0 to 8 ticks emit; secondary layer trails 6 ticks later |
| **Sphere** | centre = effect origin (impact point, or the caster for a core-stage sphere), radius = `radius` | `shockwave_ring` (CW expands 0→r, CCW collapses r→0) + a shell of element particles on the radius, density per m² constant | CW ease-out-cubic over 6 ticks; CCW ease-in-quad over 8 |
| **Chain** | first hop to `range`, then `jumps` hops within `jump_range`, real victims from `hits[]` | element "link" between hops: Storm uses arcs; every other element uses a ribbon in its ramp (Fire: flame ribbon; Frost: ice-crystal ribbon; Life: tether; Void: rift streak; Earth: pebble stream) | 3 ticks per hop; each hop's intensity x `jump_falloff` (0.8) so the chain visibly weakens |
| **Trap** | placed at up to `range`; trigger ring = `trigger_radius`; payload area = `radius` | `trap_glyph` ground decal (32 px, Tr, element tinted) with a small cog turning at the rune's RPM; arming: ring fills clockwise over `arm_seconds`; armed: idle pulse every 2 s | lives `lifetime_seconds`; on trigger the glyph snaps up 0.3 blk and fires its stage |

**Trap visibility (needs a decision from the designer):**
- Proposed default: the caster and their allies see the full glyph.
- Other players see a faint ring (20 % alpha) within 8 blocks, so traps stay fair in PvP.
- Mobs need nothing.
- Make it a server setting.

## 7. Composition

- **One element, one shape:** the shape's geometry, filled with the element's layers.
- **Several elements in one effect, no reaction:** each element keeps its own colours (never blend them into mud).
  - The element with the most stress draws the core layer, the others the rim or sub-emitter.
  - The particle budget is split by stress share.
  - A CW and a CCW layer in one effect run their motions in opposite directions, outward and inward. That
    reads as "two polarities" at a glance.
- **Modifiers:**
  - **Power:** a brighter core and size x1.15 per stack.
  - **Range:** longer trails.
  - **Duration:** the after-layer life scales by the same multiplier.
  - **Split:** n projectiles in a seeded, even fan.
  - **Echo:** a ghost replay after 10 ticks at 40 % alpha in a desaturated ramp, its glyph a hollow ring.
- **Triggers:**
  - The clutch closes: the split-ring icon in the glyph snaps shut, with `create:wrench_rotate`.
  - **OnHit:** no extra visual beyond the clutch.
  - **AfterDelay:** a thin countdown ring around the effect origin, draining counter-clockwise; a tick sound
    `minecraft:block.tripwire.click_on` each second.
  - **OnExpiry:** the parent's after-layer fades, then pops.
  - **OnRedstone:** `minecraft:block.copper_bulb.turn_on` and a red `minecraft:dust` spark.
- **Reaction marks:** the `mark_seconds` 4. A marked entity shows a small cog pip (`mark_pip`, 8 px, element
  tinted) that orbits it once per second. Players see that a reaction is primed.

## 8. Reactions (all 21 of `data/runemagic/reaction/`)

Each reaction plays *instead of* the two elements' impact layers, on the area its `applies_to` names. It always
keeps both parent colours somewhere. That is how players learn the table.

| Reaction | Signature visual | Sound |
|---|---|---|
| Fire+Frost **Blinding Steam** | dense `steam_puff` cloud (16 px, 8 frames, Tr, white→grey) filling `radius`, rolling outward then hanging; shows how long the blindness lasts | `create:steam` + `minecraft:block.fire.extinguish` |
| Fire+Storm **Overload** | white-orange spark nova: 24 `spark_streak` radial + `minecraft:explosion` (single, not emitter) + orange shock ring | `minecraft:entity.generic.explode` at volume 0.4, pitch 1.4 |
| Fire+Earth **Slag** | glowing orange-brown drips (`minecraft:falling_lava` + `minecraft:dripping_lava`) running down the victim, a cooling crust of `armour_crack` | `minecraft:block.lava.pop` |
| Fire+Life **Cauterise** | thin orange seam lines (Add) glowing on the victim, then a grey `sealed_icon` (cross-hatched cog) over the target for the duration; `mark_pip` stays reserved for primed reactions | `minecraft:entity.generic.burn` at pitch 1.3 |
| Fire+Void **Black Flame** | `flame_lick` drawn with the void ramp (dark body, violet rim) + silence cog | `minecraft:block.respawn_anchor.deplete` + `minecraft:item.firecharge.use` at pitch 0.6 |
| Frost+Storm **Freezing Chain Lightning** | chain arcs in an icy ramp (`#FFFFFF → #BFF0FF`), each victim gets a mini frost crust, and arcs leave hanging `frost_mote` | `minecraft:entity.lightning_bolt.impact` + `minecraft:block.glass.break` |
| Frost+Earth **Permafrost** | the frost crust, but brown-white and spiked (stone and ice shards together) | `minecraft:block.powder_snow.step` + `minecraft:block.basalt.break` |
| Frost+Life **Slow Bloom** | cool mint mist (Tr) over `radius`, with `leaf` sprites frosted white falling slowly | `minecraft:block.amethyst_block.chime` at pitch 0.8 |
| Frost+Void **Deep Freeze** | the victim is wrapped in a dark-blue crystal shell (Tr) + silence cog; no motion at all inside it (stillness reads as "can't cast") | `minecraft:block.amethyst_cluster.break` at pitch 0.6 |
| Storm+Earth **Magnetise** | iron-grey `pebble` and `minecraft:crit` filings streaming in curved field lines toward the target over `radius` | `minecraft:block.respawn_anchor.charge` at pitch 0.6 |
| Storm+Life **Galvanise** | caster: green-white sparks along the legs and a faint speed streak, while the buff lasts | `minecraft:entity.breeze.wind_burst` at pitch 1.5 |
| Storm+Void **Rift Arc** | arcs that end in small `rift` tears; each victim is tugged along a violet streak | `minecraft:entity.lightning_bolt.impact` + `minecraft:entity.enderman.teleport` at pitch 1.5 |
| Earth+Life **Living Bulwark** | `stone_plate` with moss-green edges orbiting each ally in `radius` | `minecraft:block.heavy_core.place` + `minecraft:entity.allay.item_given` |
| Earth+Void **Crushing Gravity** | a dark downward vortex onto the victim with `minecraft:block` debris pressed outward flat | `minecraft:item.mace.smash_ground_heavy` at pitch 0.6 |
| Life+Void **Life Drain** | the drain tether doubled, the second strand in the void ramp, plus a spiral | `minecraft:entity.warden.heartbeat` + `minecraft:block.sculk_catalyst.bloom` |
| Fire+Fire **Thermal Shock** | a flash of white heat, then a black-red ring collapsing inward (CW and CCW at once) | `minecraft:item.firecharge.use` + `minecraft:block.fire.extinguish` |
| Frost+Frost **Shatter** | the victim's outline flashes white and 12 `ice_shard` burst off | `minecraft:block.glass.break` at pitch 0.7 |
| Storm+Storm **Static Lock** | 4 arcs pinned from the ground around the victim to their chest, re-struck every 10 ticks (2 Hz, under the no-strobe rule); the arcs' glow is dimmed when `flashes` is off | `minecraft:block.copper_bulb.turn_on` (repeat) |
| Earth+Earth **Quake** | a ground ripple of `minecraft:block` debris travelling out over `radius`, victims bounced | `minecraft:item.mace.smash_ground_heavy` |
| Life+Life **Transfusion** | a gold-green ribbon from the target to the most wounded ally (the real one from `hits[]`) | `minecraft:block.beacon.power_select` at pitch 1.4 |
| Void+Void **Singularity** | a black point with a violet accretion ring; `void_swirl` and nearby particles spiral in, then a silence cog pops | `minecraft:entity.warden.sonic_charge` at volume 0.5 |

**Massive versions** add the scale-table extras of section 3. The two "storm" reactions at massive scale add
`minecraft:entity.lightning_bolt.thunder` at volume 0.5. This is a sound only: no lightning entity, no fire.

## 9. Timing curves (named, so the engine implements each once)

| Curve | Formula (t in 0..1) | Used for |
|---|---|---|
| `pop` | ease-out-back, overshoot 1.2 | glyph pop-in, trap snap |
| `burst` | ease-out-cubic `1-(1-t)^3` | CW rings, impact spreads |
| `collapse` | ease-in-quad `t^2` | CCW rings, pulls, tethers |
| `fade` | alpha 1 until t=0.3, then smoothstep to 0 | every particle's alpha |
| `grow` | size from 0.6x to 1x by t=0.2, then 1x to 1.4x linear | smoke, steam, dust |
| `flicker` | `0.85 + 0.15 * noise(seed, tick)` | fire, arcs, emissive alpha |

Particle life is jittered ±20 % from the seed. Never use linear fades on emissive layers.

## 10. Light, flash and shake

- **Dynamic light without blocks.** Spells never place light blocks, not even invisible ones, so no light-engine
  writes. Light is simulated:
  - Emissive particles render at full brightness.
  - An additive `ground_glow` decal lies under bright effects, sampling the ground height only.
  - A brief view tint applies only when the caster is inside a massive fire, frost or storm effect.
- **Optional compat:** if a dynamic-lights mod with an API is installed, register projectiles as light sources. It
  is never required.
- **Flash:** massive casts only. A white-tinted vignette, max alpha 0.2, 3 ticks, at most once every 0.5 s per
  player: no strobing (below the 3 Hz photosensitivity line). There is a client toggle.
- **Screen shake:** cosmetic camera roll and pitch noise, massive casts only.
  - **Caster:** amplitude 0.6°, 8-tick decay.
  - **Observers:** `0.6° × (1 - d/24)` within 24 blocks.
  - **Victims of a player-cast spell:** **no shake**, so it is never a PvP handicap.
  - **Cinematics:** off while the spell camera runs.
  - **Settings:** a client slider from 0 to 100 %, default 60 %.

## 11. Sound rules

- **RPM sets the pitch:** `pitch = clamp((rpm / 32)^0.25, 0.7, 1.4)` times the per-sound base pitch in the tables.
  Fast spells sound bright, slow ones heavy.
- **CCW** plays 10 % lower in pitch.
- **Pitch limits:** vanilla clamps pitch to 0.5 to 2. Base pitches stay at 0.6 or above, so the RPM and CCW
  factors still apply.
- **Seeded variation:** ±5 % pitch jitter from the seed.
- **Per-cast cap:** at most 4 sounds at once (glyph, cast, impact, tail). Further hits in the same tick are merged:
  one impact sound, with volume `+0.1 × log2(hits)`.
- **Distance:** vanilla attenuation, 16 blocks for small and medium. Massive tails can carry to 48 blocks (custom
  range).
- **Custom `.ogg` files: none are required.** The tables only use vanilla and Create events.  Up to
  3 generated (procedural, legally clean) sounds if testing shows a gap:
  - `runemagic:glyph.lock`, a short mechanical ratchet when the ring settles.
  - `runemagic:silence.snap`, a cog tooth breaking.
  - `runemagic:arc.crackle`, a dry electric crackle under arcs.

## 12. Performance budget and quality

- **Particles per cast** (core stage, after the scale multiplier): small 60, medium 200, massive 600. Each triggered
  stage gets half of its parent's cap. Reaction layers come out of the cast's cap.
- **Global live cap** for `runemagic` particles: 2,000 (client config). Above it, new beauty-layer particles are
  dropped, oldest effect first. Tells never are.
- **Ribbons, arcs and decals** are drawn as quads in a single custom renderer, not as particles. Cap 64 live
  ribbons and 32 decals.
- **LOD by camera distance:**
  - **Under 16 blocks:** full.
  - **16 to 48:** half the particle count, no sub-emitters or debris.
  - **48 to 96:** core sprites, arcs, glyph ring and tells only.
  - **Beyond 96:** nothing, except massive glyph and ground circles up to 128 blocks.
- **Others' spells:** multiplier, default 0.6.
- **Client config:**
  - `vfx_quality`: `full` / `reduced` (x0.5, no after-layers) / `minimal` (tells only).
  - `screen_shake` 0 to 100 %, `flashes` on/off, `cast_glyphs` on/off, `others_multiplier`.
  - The vanilla Particles setting (All / Decreased / Minimal) multiplies on top.
- **Tells, never removed at any setting:**
  - Trap ring, root crust, silence cog, shield plates and chain arcs (thin).
  - The direction of a pull or push (at least the ring).
  - Reaction marks.
- **Frame-time goal:** a massive cast within 16 blocks costs at most 1 ms of client frame time on the reference
  machine.
- **Shader packs:** every additive layer has a translucent fallback, used automatically when a shader pack is
  active or the config forces it.

## 13. Asset manifest

All are pixel art with nearest filtering, grayscale with the tint applied in code, unless marked *colour*. Frames are
vertical strips.

| Sprite | px | Frames | Blend | Notes |
|---|---|---|---|---|
| `flame_lick` | 16 | 8 | Add | tongue shape, rising |
| `ember` | 8 | 4 | Add | twinkle |
| `smoke_puff` | 16 | 8 | Tr | soft-edged pixel cloud, dithered alpha |
| `ice_shard` | 16 | 4 | Tr + Add rim | 4 rotations of one crystal |
| `frost_mote` | 8 | 2 | Add | |
| `frost_crust` | 32 | 1 | Tr | ground decal, cracked ring |
| `spark_streak` | 8 | 1 | Add | stretched along velocity |
| `shockwave_ring` | 32 | 1 | Add / Tr | thin ring, scaled as a quad |
| `ground_glow` | 32 | 1 | Add | radial falloff |
| `pebble` | 8 | 4 | Tr | 4 variants |
| `armour_crack` | 8 | 1 | Tr | |
| `stone_plate` | 16 | 1 | Tr | *colour* andesite-like stone, tinted at the edges for Living Bulwark |
| `life_mote` | 8 | 2 | Add | |
| `leaf` | 8 | 4 | Tr | tumbling |
| `void_swirl` | 32 | 8 | Tr (dark) + Add rim | 2-arm spiral |
| `rift` | 16 | 6 | Tr + Add rim | opening tear |
| `steam_puff` | 16 | 8 | Tr | |
| `silence_cog` | 16 | 4 | Tr | *colour* brass cog with a missing tooth and a crack |
| `mark_pip` | 8 | 1 | Add | small cog |
| `sealed_icon` | 8 | 1 | Tr | cross-hatched cog, Cauterise |
| `trap_glyph` | 32 | 1 | Tr | cog in a ring; the arming fill is done in code |
| `beam_core` | 16x64 | 1 | Add | tileable along V |
| `beam_glow` | 16x64 | 1 | Add | tileable along V |
| `beam_teeth` | 16x64 | 1 | Tr | *colour* brass gear-tooth strip, scrolls |
| `glyph_ring_andesite` | 128 | 1 | Tr + Add teeth | *colour*; rotated in code |
| `glyph_ring_brass` | 128 | 1 | Tr + Add teeth | *colour* |
| `glyph_ring_inner` | 64 | 1 | Tr | *colour*, meshes with the outer ring |
| `ground_circle` | 128 | 1 | Tr | *colour*; cell cogs are drawn on top in code |

The glyph rings and the ground circle exceed the 32 px sprite limit on purpose. They are textures drawn as quads,
not particles. Arcs and tethers need no texture; they are vertex-coloured ribbons. Rune icons reuse
`textures/gui/`.
