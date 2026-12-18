# Rules engine

Package `com.runemagic.engine`, source set `src/engine` (its compile classpath is Gson only, so it cannot import
Minecraft or NeoForge). Tests: `src/test/java/com/runemagic/engine`. Entry point:
`new SpellCompiler(registry).compile(grid, wand)` returns a `CompileResult`.

The server receives only a `Grid` (piece id per cell) and recomputes everything from it.

## Data (datapack JSON)

| Path | Content |
|---|---|
| `data/<ns>/rune/<id>.json` | one piece: `kind` (`rune` default, `shaft`, `large_cog`), `family` (`element`, `shape`, `trigger`, `modifier`), `stress`, `ratio` (large cogs), `stats` (shapes), `cw`/`ccw` (elements), `trigger` (trigger type), `multiply`/`add` (modifiers) |
| `data/<ns>/wand/<id>.json` | `width`, `height`, `core {row, col}` (0-based), optional `slots` (one string per row, `#` or `C` a slot, `.` a wall; missing = every cell), `rpm`, `capacity` (stress), `mana_capacity` |
| `data/<ns>/spell_rules/default.json` | `reference_rpm` 32, `min_rpm` 16, `max_rpm` 256, `strength_exponent` 0.75, `cost_exponent` 1.3, `stress_per_mana` 4, `mana_label` "honey", `mana_unit` "mB" |

A stat is either a number (constant) or `{ "base": b, "exp": e }`, meaning `b * (rpm / reference_rpm)^e`. A negative
exponent rewards slow pieces (damage, duration, area), a positive one fast pieces (range, projectile speed).
Fire damage `{base 8, exp -0.7}` gives 5 / 8 / 13 at 64 / 32 / 16 RPM, before the growth below.

## Rotation

1. The core turns clockwise at the wand's RPM.
2. Rotation spreads breadth-first from the core. Neighbours are visited in the order up, right, down, left. The first
   piece to reach a cell drives it (its parent). This fixed order makes the tree unique when loops exist.
3. Contact between two cogs (core, runes, triggers, large cogs) reverses direction. Any contact with a shaft keeps
   it. Shafts connect on all four sides.
4. A large cog multiplies the speed of everything it drives by its ratio (0.5 or 2). The cog itself turns at the
   speed it receives.
5. Every other contact between two turning pieces must agree in both directions on direction and speed. Otherwise the
   later-reached cell jams (`Jam at row 2, col 2: ...`). A loop of cogs on a square grid never jams on direction. A
   large cog touching any turning piece other than its driver and what it drives jams on speed.
6. Speeds outside `min_rpm`..`max_rpm` fail (over-speed / under-speed).
7. Pieces the core does not reach fail ("not connected to the core").
8. Walls (cells outside the wand's `slots`) take nothing: a piece on a wall fails (`No slot at row 3, col 1`) and the
   server refuses such a layout before any rune changes hands. Since nothing turns on a wall, nothing meshes through
   it. Every slot must be reachable from the core through other slots, and the core must be a slot. The shipped wands
   are spines with branches: the core on top of the spine (in the middle for the Colossus).

## Spell structure

- **Stage:** what turns together. The core's stage casts at once. A Trigger is a clutch: what it drives forms its
  own stage, which runs when the trigger fires. A contact that reaches behind a trigger without going through it is
  an error (the trigger would be bypassed).
- **Effect:** each Shape rune in a stage is one effect. All effects of a stage fire at the same time.
- **Ownership:** each Element, Modifier or Trigger belongs to the nearest Shape on its path back to the stage
  origin. So a Shape comes first, then what fills it, until the next Shape or Trigger. An Element or Modifier with no
  Shape before it is an error. So is a Trigger with no Shape before it, since it needs something to fire from.
- **Stacking:** identical Elements (same rune, same direction) or identical Modifiers (same rune) in one effect form
  a stack of n. Strength is `n^0.75` (x1, x1.68, x2.28). Element stats are computed at each rune's own RPM,
  averaged, then multiplied by the strength. Opposite directions do not stack: they are two effects of opposite
  polarity.
- **Modifiers** apply to their effect's shape stats and element stats of the same name. All `add` entries apply
  first (`+ amount * n^0.75`), then all `multiply` entries (`x (1 + fraction * n^0.75)`). An `add` creates the stat
  on the shape when the shape lacks it (Split adds `projectiles` to any shape); element stats, and every `multiply`,
  change only stats that already exist.
- **Polarity on modifiers:** a modifier with `cw` / `ccw` stats (Uplift) stacks per direction like an element: each
  rune's stats at its own RPM, averaged, times `n^0.75`, and added to the effect's shape stats. Its `multiply` / `add`
  still work as usual.
- **Polarity:** an element turning clockwise uses its `cw` stats (push, damage), counter-clockwise its `ccw` stats
  (pull, drain, hold).

## Synergies and overcharge

- **Synergy** (`data/<ns>/synergy/<id>.json`: `name`, two `runes`, `multiply` {stat: fraction} and/or `add`
  {stat: amount}, `description`): when one
  Shape carries both runes (the Shape itself counts), the named stats grow, on the shape and on those of
  the two runes that are elements. It applies after the modifiers and before the stat limits. One that changes nothing the
  game would see (no such stat, at its limit, a count that rounds the same) is not at work. A delivery stat that
  `scales_with` range follows range here too, and in the overcharge. `Spell.Effect.synergies` lists those at work.
- **Reactions** between two elements stay what they were (`Reactions`). `Synergies.links` foretells the ones a spell sets
  off by itself, by playing its hits on one target in the order they land (delays, Pillar, Zenith, a drone's intervals; a
  Trap by itself); the wand screen shows them beside the synergies.
- **Overcharge:** from `overcharge_fraction` (0.95) of the wand's capacity, every stat in the rules' `overcharge` grows by
  its fraction: 15 % on damage, healing, draining, shields, impact and crush, 5 % on range and radius. Damage caps still hold.
  The price: `overcharge_cast_time_mult` (1.15) on the charge and `overcharge_cooldown_mult` (2) on the wait after the cast
  (`CompileResult.castTicks`, `cooldownTicks`), for players and Deployers alike.

## Stress and mana

- The stress of the connected pieces adds up in traversal order, deferred stages included (a spell must be able to
  run all of its stages). Shafts are free. In a stack, the k-th identical rune costs
  `base * (k^1.3 - (k-1)^1.3)`, so n of them cost `base * n^1.3` in total.
- Total stress is rounded up. Above the wand's capacity the spell does not cast. The error names the first cell in
  traversal order where the running total passes capacity: `stress 130/100: breaks at Sphere (row 3, col 3)`.
- Each cast drains `ceil(stress / stress_per_mana)` from the wand's reserve. A short reserve fails with
  `honey 40/78 mB` (have/need). The engine only knows the label and unit from the data, so the mana source can
  change without code changes.

## Damage growth

Every stat that hurts (`damage`, `drain`, `impact`, `crush`) is multiplied by `(stress / damage_growth_from) ^
damage_growth_exponent`, at least 1 (32 and 0.48 in the data). The stress is the whole spell's, counted without polish.
It comes after overcharge and before the limits and an Escapement's share. Elements carry the factor as the stat `growth`,
which reactions and healing that hurts the undead use.

## Charging

- **Time.** `spell_rules.cast_time` holds two piecewise-linear curves of `[stress, seconds]`: `points` (ordinary casts:
  0.4 s up to 64 stress, 1 s at 128, 1.8 s at 200, 2.2 s from 400) and `massive_points` (2.5 s up to 200, 4 s from
  640). "Massive" is a massive template or `massive_fraction` of the wand's capacity. A wand file's `cast_time_mult`
  scales the time (Blade 0.7, Colossus 1.3, Artillery 2): an ordinary cast never exceeds the massive floor, a massive one stays
  between its curve's ends. RPM no longer changes the time.
- **Hold, ready, release.** The server counts its own ticks from `use`. Ready: a `charge_fx` READY, a chime, and for a
  player an action-bar line. The cast happens when the player lets go at or after ready, with no time limit (vanilla
  slows a player using an item). Letting go earlier, drawing another item or dying ends the charge: nothing is cast and
  no honey is spent. Honey is drawn at release.
- **Deployers** charge the same time, then fire by themselves; honey is drawn at that moment. Their cooldown is
  `max(deployerCooldownTicks, charge)`. Taking the wand or card out, or breaking the Deployer, ends the charge.
- **Packet** `ChargeFx(caster, phase, ticks, power, element, shape, delivery, origin, direction, cw, flags, template)`,
  to every player within a cast's visual range (96 blocks, 128 massive). `phase`: START 0, READY 1, CANCEL 2; all
  carry every field. A charge that ends in a cast sends no end: the `cast_fx` is it. `power` 0..1 (0.1 small, 0.25
  medium, 0.45 large, 0.6 to 1 massive). `element`, `shape`: full ids of the main element (strongest of the first stage
  that has any) and its effect. `flags`: UPLIFT 1 (also slam), TRIGGER 2, ZENITH 4, MASSIVE 8. `template`: full massive
  template id or empty. A Deployer's `caster` has no entity on the client: use `origin`. The client keeps the latest
  per caster in `client/vfx/Charges`.

## Failure messages

Error codes are in `SpellError.Code`. Each error has a player-facing message and the cell to show in red. If the
grid size, a piece id or the core cell is wrong, the compiler stops early. Otherwise it reports every error it
finds. The result always carries per-cell rotations and the stress total, for the live preview.

## Worked example (brief, 4x3, on a plain 4x4 wand with a corner core, as the brass wand was)

```
core  cone   fire   shaft
.     .      .      fire
.     frost  sphere on_hit
```

Directions: core CW, Cone CCW, Fire CW, Shaft CW, Fire CW, OnHit CCW, Sphere CW, Frost CCW. The result is one Cone
effect with Fire CW x2 (strength 1.68), plus an OnHit trigger whose stage is a Sphere with Frost CCW (root). Stress
is 16 + 24 + 0 + 24 * (2^1.3 - 1) + 12 + 20 + 22 = 129.1 (shafts are free), which rounds up to 130 of 512, and the
cast drains 33 mB of honey. If the second Fire sits right next to the first instead, it turns the other way, and the cone carries Fire CW
and Fire CCW separately.

## Pillar and Uplift

**Pillar** is a Shape: a vertical column on the ground under the aim. Stats (all data-driven in `rune/pillar.json`):
`range` 10 at 32 RPM (exp 0.6: faster pieces reach further, the first block within range then straight down),
`radius` 2.2 (exp -0.25: 2.5 at 16 RPM, 1.6 at 64), `height` 8, `telegraph_ticks` 10. A cast sends an `FxPillar` tell to
every player near the spot, enemies included (when a shell or a drone delivers the effect, or a trigger fires it, on
hit, after a delay or on expiry, the column stands on the ground under the point of impact or the trigger's point,
with no further aim), and fires once `telegraph_ticks` later on everything inside the column
(live at fire time, so a target that steps out is spared). It launches nothing by itself: it carries its Element.

**Uplift** is a Modifier with polarity, so the launch is its own rune and works on every shape and delivery (Sphere,
Trap, Cone, Pillar, a barrage shell, an Echo, Sentinel drone recasts, Deployers). I chose a modifier over a Storm
stat or a Pillar stat because it composes: the engine hands every effect an `uplift` (clockwise: vertical velocity,
blocks per tick, 1.2 at 32 RPM, exp -0.3, so slower is stronger: about 8 blocks) or `slam`
(counter-clockwise: downward velocity, 1.2) stat, and the one place that applies an effect's hits
(`SpellCaster.applyReach`, and the Trap blast) calls `Uplift.apply`. Limits: `uplift` 3.0, `slam` 2.5. With no Uplift
an effect has no such stat and nothing moves. Stacking is the normal `n^0.75`. Allies, the caster and bosses are never
moved; a slam only moves airborne targets. The launch ignores an Echo's strength (it is displacement, not damage): the
echo launches as hard again.

Uplift hits hard of its own. Clockwise it also gives an `impact` stat (damage, 20 at 32 RPM, exp -0.7, so
strong at low RPM; stacks `n^0.75`), dealt to every target it launches through the cast's `DamageLedger` like any
damage: wand cap, PvP x0.6 and the 12 HP PvP cap. It follows the effect's damage factors (Split's -15%, the Mender's
0.6) and the hit's strength (an Echo hits at its strength, a Chain jump at its falloff). It is not crowd control:
diminishing returns shorten the launch, not the hit, and a boss takes it though it is not moved.
- **Main rune.** The compiler compares, per effect, the clockwise Uplift runes with the element runes. With as many
  Uplift or more, Uplift is the effect's main rune: the effect gets the stat `uplift_main` = 1 and the full impact.
  With fewer, the impact is scaled by the rune's `support_impact` (0.25). (An effect with no element at all does not
  compile today: a Shape needs an Element. If that rule changes, such an effect counts as Uplift-main.)
- **Massive casts.** A cast is massive when its grid is a template flagged `massive` or it uses at least
  `massive_fraction` (0.75) of its wand's capacity (`SpellCaster.cast(..., massive)`, set by the wand and the
  Deployer). Then the launch is multiplied by the rune's `massive_lift` (1.25, within the `uplift` limit) and the
  impact by `massive_impact` (1: the damage growth already does it). All three factors live in `rune/uplift.json` under `stats`.
- **Numbers** (`UpliftBalanceTest`, per target, before armour and falls): Rising Lance 39 HP, about 8 blocks high; Updraft
  37; Juggler 75 with its echo; Colossal Lance (brass, massive) 108 at the first rise and 172 with its echo, about 30 blocks
  high (Rising Lance x3.6).

Rules against players (players face the whole consequence of displacement), stacked and repeated casts included:
- a player is launched like a mob (limit `uplift` 3.0, about 40 blocks). The old cap, `Uplift.PLAYER_MAX_SPEED`
  (about 0.806 blocks/tick, a rise of `Uplift.MAX_FALL` = 4 blocks), is behind the server option `upliftPlayerHeightCap`
  (default false);
- diminishing returns stay, shared by launches and slams, per target, window `rootWindowSeconds` (10 s): the second is
  half as strong, the third is cancelled (the same `CrowdControl` as roots). They stop endless juggling, not falls;
- the fall is ordinary vanilla fall damage: it ignores the wand cap, the PvP multiplier and the 12 HP PvP cap, so a
  strong launch can kill. With `displacementFallUnderCaps` = true (default false) the landing event is instead
  cancelled and the damage vanilla would deal is added to the cast's `DamageLedger` (wand cap, PvP multiplier 0.6,
  PvP cap 12; with the height cap also on, charged as at most a 4-block fall). The record lasts 10 s or until the
  first landing. This applies to a slam too, and is the rule for any later displacement rune.

Cast packet for the VFX, `FxPillar(caster, centre, radius, height, delayTicks, lift, element, cw, scale, shake,
upliftMain)`, sent at cast: the circle on the ground at `centre` for `delayTicks` (10), then the column rises `height`
blocks; `lift` > 0 launches (the cast's real launch speed, massive factor included), < 0 slams, 0 is a plain column;
`upliftMain` is true when Uplift is the column's main rune (the impact should hit hard). Other shapes carry the same
flag as the stat `uplift_main` = 1 in their `FxEffect` stats. The hits arrive later as the usual `FxImpact` bundle (shape id `runemagic:pillar`). The
server sends no particles of its own: the client's `PillarFx` draws the circle and the column.

## Zenith

Modifier `zenith`, stress 30: `add` `zenith_height` 12 (stacks n^0.75, limit 16), stat `zenith_delay_ticks` 8. Server
logic in `Zenith`:

- **Sky point**: `zenith_height` straight above the caster's eye (the drone's, for a drone shot; the trigger point, for
  a triggered stage), stopped 0.3 under the first block with a collision shape on the way. No shot through a roof.
- **Target**: the creature or surface the eye's aim meets within the effect's `range` (`throw_range` on a shell wand),
  else the point at range. A triggered stage, a drone or a blade on-hit charge already has its target. On the Mender
  Wand a Point or helping Chain locks from the eye as without Zenith: the creature nearest the crosshair within
  `lock_radius`, the caster with none.
- **Dodge window**: a manual cast (swing charges included) keeps the spot fixed at the tell, so stepping off it dodges;
  a locked ally is reached only while still within `lock_radius` of that spot, otherwise nobody is (the caster's own
  self-lock always holds). A blade on-hit
  discharge and a drone shot instead follow the chosen creature until the strike (split copies keep their offset).
  Following stops at the last spot if the creature is gone or more than 8 blocks from where it was chosen.
- **Strike**, `zenith_delay_ticks` after the tell, from the sky point: Line, Point, Chain and Cone run downwards over
  the distance to the target + 1; a Sphere is centred where the drop lands (the target, or the first block in the way).
  Sight, friendly-fire, PvP, caps, ledger, Echo and Uplift are those of any hit.
- **Cone**: it reaches the whole way down and is narrowed so that its footprint at the target is at most 1.5 x the radius
  a normal cone of its `range` has at its end (never wider than its own angle). Its `FxImpact` carries the real length
  and angle.
- **Split**: the aim is resolved once; the first copy comes down on it, the others beside it, right and left in turn,
  max(2, `radius`) apart. On the Artillery Wand each copy is a shell leaving the sky point (3 ticks apart, at most 10),
  `min_range` still measured from the caster; a Zenith Sphere with Split is not a barrage. A Zenith shell has no lob (so
  a low roof does not catch it) and bursts on reaching its spot.
- Pillar and Trap ignore it, as do Ward Wand barriers.

Cast packet for the VFX, `FxZenith(caster, sky, target, delayTicks, shape, element, cw, scale, shell, follow)`, one
per strike (per shell on the Artillery Wand), sent to everyone near the target. `target` is where the way down stops (a
block in between included), `shell` says a shell leaves the sky point (no beam), `follow` is the followed creature's
entity id or -1. Clients draw one sky glyph per sky point. The hits then arrive as the usual `FxImpact`, whose origin is
the sky point (the drop point for a Sphere).

## Gravity Well and Ricochet

**Gravity Well** (`rune/gravity_well.json`, `GravityWell`) is a Modifier with polarity. Both directions give `well_radius`,
`well_seconds` and `well_pull`; only clockwise gives `crush`, which scales and is factored like damage. The well opens where
the effect lands (the middle of the enemies hit, or the end point), runs on the server tick and sets velocities only.
At most 4 wells per cast, two nearer than half a radius are one, an Echo opens none. The implosion reaches 2.5 blocks and
goes through the cast's ledger. A massive cast: radius x1.25 (the crush already grows with the stress). Limits: radius 10, seconds 6, pull 1.
Players: diminishing returns on the same window as roots.

**Ricochet** (`rune/ricochet.json`, `Ricochet`) gives `bounces` (limit 6) and 25 % gain per bounce. Point, Line, Chain and
Cone re-run from the wall along the mirrored direction every 3 ticks with 0.8 of their range; triggers fire once. Shells
bounce themselves (`ShellEntity.bounce`). Sphere, Trap, Pillar, the Mender's lock-on and Ward barriers ignore it.

**Launch height.** The vanilla knockback of a hit holds a standing target to 0.4 upwards, so `SpellCaster.flush` and `push`
keep a launch given just before (`keepRising`), and `Uplift` ignores that hop when the target stands on the ground.

## Escapement

`rune/escapement.json` is a Trigger with `cw`/`ccw` stats; `from_wand` (counter-clockwise) picks where it beats. Numbers live in
`engine/Escapement`: 2 to 10 beats, 4 to 40 ticks apart. Strength is shared out at compile time (`beat_total` over the beats,
the last x1.5), so the screen shows what one beat does. In the core's stage, with no Shape before it and turning
counter-clockwise, it is folded away: the effects it drives become core effects with `beats` and `beat_ticks`. A second
one in a spell is an error.

Each beat is a `SpellCaster.Cast` that shares the ledger (caps, reaction limit), and adds its number to the hit-once key, so
deferred parts (columns, echoes, bounces) keep their own beat. At most 3 clocks per cast, 2 blocks apart (Split copies);
from the wand only one. A Gravity Well opens on the first beat; Uplift throws a creature again after 30 ticks, though it
hits at each beat. Shields, blinks and helpful reactions come once per cast (`Cast.once`). Core beats follow the strike on the
Sentinel and Blade wands (`SpellCaster.repeat`); on the Ward Wand they leave the wand directly; on the Artillery Wand each
core beat is a shell (without the finale's extra). `cooldownTicks` is at least the length
of a burst from the wand, After Delay included, plus the overcharge's extra rest. The clock wheel is its own event
(`FxEffect.CLOCK_SHAPE`), sent when a clock really starts.

## Training Dummy and Grimoire

`SpellCaster.addDamage` takes the source of every amount (a piece id, `!` + reaction id, or `~fall`); for a dummy the
batch's sources are handed over just before the hit (`TrainingDummyEntity.expect`) and scaled to what the caps let through.
The report is one synced tag, drawn by `TrainingDummyRenderer`.

The Grimoire's open page is the ordinary `GRID` component, so casting, charging and the screen know nothing of pages; the
closed ones lie in `PAGES` (`GrimoirePages`) with their free-runes flag. Turning a page is asked for by the client
(`Net.SelectPage`) and done by the server.
