# Wands: how each one reads the Shapes

## File format

`RegistryJson.parseWand` already reads these files: besides the plain keys of `ENGINE.md`:

| Key | Meaning |
|---|---|
| `material` | `andesite` or `brass`: glyph material in `VFX.md` |
| `damage_cap` | per target per cast, before the PvP cap |
| `delivery` | `shell`, `barrier`, `imbue`, `attend`, `drone`, `direct` (see below) |
| `applies_to` | `core_stage`: only effects that start with the cast are delivered this way, and a trigger's payload is read as on a brass wand, at the place the trigger fired. `all_stages`: payloads too |
| `friendly_fire` | `false`: damage and other harm skip allies, healing and shields skip everyone else |
| `include_caster` | whether a Shape that covers the caster also affects the caster |
| `share_shield` | `true`: Earth CCW shields every ally it reaches, not only the caster |
| `delivery_stats` | stats added to every Shape, at that Shape's RPM. `scales_with`: modifiers that multiply the named stat multiply this one too (Range lengthens `throw_range`) |
| `element_multiply` | factor on element stats, in every stage |
| `shapes` | for each Shape: `multiply` (on its own stats), `stats` (added, or replacing a delivery stat), `text` (tooltip) |

**Missing keys** mean the plain wand: `direct`, `all_stages`, `friendly_fire` true, `include_caster` and `share_shield` false, no
change to any Shape. The andesite and brass files therefore only need `material` and `damage_cap`.

**Allies:** the caster, teammates, the caster's own tamed animals, villagers and iron golems, and all players when PvP is off.

**No compiler change is needed.** `WandReadings.derive` builds a copy of the rune registry with these numbers applied. Compile the
grid with the wand's copy; for a `core_stage` wand, take the triggered stages from a second compile without the shape
readings. Errors, directions and stress are the same in both.

## Deliveries

- **shell:** one arcing projectile per effect, thrown up to `throw_range`, resolved on landing with the aim kept. A landing
  under `min_range` fizzles (OnExpiry fires). The Range rune reaches further and widens the shape.
- **barrier:** an entity, never blocks. Each effect acts once on each creature, at first touch; creatures already inside
  count at once. It stops arrows and hostile projectiles until `barrier_health` damage is absorbed, and ends
  after `barrier_seconds`. OnHit fires at the first touch, OnExpiry if it ends untouched.
- **imbue:** each effect waits up to `imbue_seconds` for its blow, fires once and is gone. Recasting replaces the charges
  left. OnExpiry fires for a charge that was never used.
- **attend:** aims at allies first (see each shape's text).
- **drone:** one drone, effects fired in traversal order every `fire_interval_ticks`, each at the nearest hostile in
  `seek_range` with a clear line. It leaves after its last shot or the longest `drone_seconds`. Effects not fired are lost.
  A Deployer can launch it.
- **direct:** as on the andesite and brass wands.

## Damage

Every reading keeps the rule the budget rests on: **one effect hits a target at most once per cast**, however long the
barrier, charge or drone lasts. The cap counts per cast, so the server must keep the damage total of a cast until its last
barrier, charge, trap or shot is gone. A triggered stage that runs at several places (Skyburst: OnExpiry of each Split copy)
also hits a target at most once per effect per cast.

The caps are in each wand file (`damage_cap`); how damage is balanced is in `CLAUDE.md`.

## Crafting

Every ingredient is in `known_items.txt`, checked by the tool.

| Wand | Ingredients |
|---|---|
| Artillery | spyglass, precision mechanism, gunpowder, brass casing |
| Ward | 2 sturdy sheets, powdered obsidian, polished rose quartz, brass ingot |
| Blade | 2 iron sheets, polished rose quartz, andesite alloy |
| Mender | glistering melon slice, 2 honeycombs, veridium, brass ingot |
| Sentinel | propeller, 2 electron tubes, precision mechanism, brass casing |
| Colossus | echo shard, diamond, sturdy sheet, 2 precision mechanisms, large cogwheel, 2 golden sheets, brass casing |

**Brass Wand:** `recipe/brass_wand.json`.
