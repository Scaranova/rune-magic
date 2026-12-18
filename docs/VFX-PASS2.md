# Visual effects, part 2: phases, signatures, set pieces, filters

Extends `VFX.md`. Section numbers are referred to from the code; 1, 10 and 12 are left out (they were about the work, not the
look). The camera of section 8 has since become randomised directing styles: see `CameraStyle`.

## 2. Phase model (the anime grammar)

Every spell plays named phases. Small and medium: at least 3. Massive: all 7, with the beat mandatory.

| Phase | What it shows | Small | Medium | Massive |
|---|---|---|---|---|
| **P1 Charge** | Gear circles assemble and turn, the grid's runes light in power order, motes spiral in to the wand | the hold (2 ticks minimum, as a muzzle gather) | hold | hold, plus ground circle and sky circle |
| **P2 Beat** | Circles lock with a clack, sound drops out, the sky dims, VFX hit-stop | no | 2 ticks, no dim | last 6 ticks of the hold, or the ticks before a delayed burst |
| **P3 Release** | Flash frame, radial burst, recoil ring at the wand, speed lines along the aim | 2 ticks | 3 | 4 |
| **P4 Travel** | Spiralling ribbons, after-images, the element's trail | flight | flight | flight, shells, columns, sky answer |
| **P5 Impact** | Layered shockwaves: core, element body, ground ring, vertical ring | 6 to 8 ticks | 10 | 24 |
| **P6 Second** | The delayed secondary: the real echo or delayed stage when there is one, else a decorative bloom | no (a 4-tick pop) | at +5 | at the echo, or +10 |
| **P7 Linger** | Residue decal, lingering sparkles (`glint`), smoke or mist, light fading | 16 to 24 ticks | 30 to 40 | 5 to 8 s |

Rules:
- **Truth rule.** P5 and every tell are driven by server events, never by a guessed timer. P1 to P4, a decorative P6 and P7 are decoration: they stay inside the real radius and never look like a hit that did not happen.
- **The hold is the charge.** Holds listed in `TEMPLATES.md`: 0.1 to 0.6 s for basic spells, 2.1 to 3.1 s for the three massives listed there. P1 scales to the real hold; the camera stays in first person until release, so P1 and P2 are composed for the caster's own eyes (circles stacked along the aim like a gun barrel). Only 3 of the 28 massive holds are listed: when a hold is under 12 ticks, the beat moves to just after release as a 2 to 3 tick hit-stop of the decoration.
- **Phase budget.** A cast's particle cap is split 15 % charge, 25 % release and travel, 40 % impact, 20 % linger, so a late phase is never starved.

### The gear circle kit (`GearCircle`, used by P1, telegraphs and the sky)

Layers, outside in: toothed ring (`glyph_ring_*`, existing) → rune band (`circle_runeband`, the cast's real runes drawn in its slots, lighting in power order) → tick ring (`circle_ticks`, counter-turning) → meshing inner gear (existing) → planet cogs orbiting and meshing (`planet_cog`, one per Split or Echo) → element sigil (`element_sigil`).
- **Assembly:** four `circle_segment` arcs fly in and lock (`create:contraption_assemble`), then the inner gear engages (`create:mechanical_press_activation`), ticks run with `create:crafter_click`.
- **Tiers:** small 1 ring + sigil, 0.6 blocks. Medium 2 rings + planet cogs, 1.0. Massive 3 to 5 circles stacked along the aim, a ground circle under the caster, a sky circle.
- Rings turn at the real core speed and direction, as today.

## 3. Primitives

| Primitive | Purpose |
|---|---|
| `VfxMesh` | Dome, cylinder sheet, cone sheet, disc, torus; tiled sprite with UV scroll; rim-lit alpha (brighter at grazing angles); additive or translucent |
| `VfxRibbon` + | Per-point width (taper), sprite tiling on every ribbon, per-tick jitter, head-to-tail alpha, facing mode (camera, ground, vertical), `trailOf(particle)` |
| `VfxParticle` + | Stretch along velocity, ground bounce, sub-emitter on death, curl turbulence, `afterImage(n)` ghosts, helpers `orbit`, `helix`, `homing` |
| `VfxDecal` + | Terrain-hugging (split into 1-block tiles snapped to the ground, capped), long linger with edge-in fade, frame animation |
| `VfxClock` | `scale(factor, ticks)` and `hitStop(ticks)` for decoration only; tells and server-timed schedules run in real time |
| `PhaseFx` | Runs P1..P7 for a cast, hands each phase its budget share |
| `ElementStyle` | One class per element with a hook per shape (`point`, `line`, `cone`, `sphere`, `chain`, `trap`, `pillar`, `hit`), replacing the sprite-swap of `FxLook` |

## 4. Element signatures

Each element owns a **motion verb**; the timing alone must identify it. CCW keeps today's inward reading.

| | Fire: *lick and roll* | Frost: *snap and hang* | Storm: *strike and stutter* |
|---|---|---|---|
| Motion | Fast in, turbulent, rises; smoke leaves slowly | Instant crystallisation, then stillness: things stop and hang | Instant, staccato; arcs redraw every 2 ticks and re-strike once |
| Core | Flame tongues around a white-hot `fire_core` | `ice_crystal` growing in 4 ticks | Jittering bolt, white core, forks 2 deep |
| Secondary | Embers that bounce and spit sparks | Snow motes almost still; mist on the ground | `plasma_ball` nodes; stretched sparks |
| Ribbons | Two `heat_ribbon` helices | `frost_fern` racing over the ground | Ground crawlers running out from the hit |
| Ground decal | `scorch`, cracks glow 3 s, stays 12 s | `frost_sheet` spreads, melts from the edge, 8 s | `lichtenberg` figure, blue, 6 s |
| Light | Orange glow, flickering | Short cyan-white flash | White flash; the stutter is on ribbon alpha, never on the light |
| Linger | Smoke rising, ember twinkle | `glint` sparkles hanging 1.5 s | Static sparks hopping on victim and ground |
| Sound | `minecraft:entity.blaze.shoot`, `minecraft:item.firecharge.use` | `minecraft:block.glass.break`, `minecraft:block.amethyst_block.chime` | `minecraft:entity.lightning_bolt.impact`, `minecraft:item.trident.thunder` |
| Screen edge | Heat haze | Frost rim | Edge jitter |
| CCW | Embers drawn out, greying to ash | Crust climbs the legs, an ice shackle ring closes | Arcs converge from the victim to the aim |

| | Earth: *heave and drop* | Life: *bloom and breathe* | Void: *fold and vanish* |
|---|---|---|---|
| Motion | A dip first, slow mass, hard fall; everything bounces | Slow ease in and out, upward spirals, a 1 Hz pulse | Inward and silent; things lag behind, then snap |
| Core | `rock_slab` and `rock_spike` thrust up | Motes in helices, `petal` | A dark body with a bright violet rim |
| Secondary | Dust puffs; debris tinted by the block below | `vine` ribbons budding leaves | `void_shard` fragments, dark motes |
| Ribbons | Cracks: dark line with glow inside; `dust_curtain` | Braids of 2 to 3 strands | Space-fold streaks converging |
| Ground decal | `crack_web`, 12 s | `bloom` flowers and moss ring, 10 s | `void_stain` shrinking, 6 s |
| Light | None; brass sparks where stone strikes | Green-gold glow that breathes | Ground darkens, then one violet snap |
| Linger | Dust settling, pebbles rolling | `firefly` drift, 3 s | Dark embers rising, one faint ring |
| Sound | `minecraft:item.mace.smash_ground`, `minecraft:block.deepslate.break` | `minecraft:block.amethyst_block.resonate`, `minecraft:block.note_block.chime` | `minecraft:block.respawn_anchor.deplete`, `minecraft:entity.enderman.teleport` |
| Screen edge | Brown vignette, a short kick | Soft bright grade | Edge desaturation, inward blur |
| CCW | Plates assemble on the body (shield) | Red threads to the caster, petals wither | Two-arm spiral sucked inward (kept) |

## 5. Shape signatures and the element x shape matrix

| Shape | P1 Charge | P3 Release | P4 Travel / body | P5 to P7 |
|---|---|---|---|---|
| Point | Motes spiral into the tip | Muzzle ring + recoil ring | Head, two corkscrew ribbons, 3 after-images | Splash along the bolt's direction (not a ball), surface ring, pop at +4, residue |
| Line | Three circles in a row along the aim | Beam ignites tip to end in 2 ticks | Core + glow + gear teeth (kept), two ribbons winding round it, ring pulses running down it | End splash, thin after-beam, a ground line when the beam is within 3 blocks of the ground |
| Cone | A gear sector (half circle) | Fan burst | **Three wave fronts** leaving 3 ticks apart, not a spray; side ribbons | Sector residue decal |
| Sphere | Radius-true ground circle, energy drawn to the centre | Centre flash | Rim-lit dome mesh expands with a ground ring and a tilted second ring | Inner second wave at +5, residue disc |
| Chain | Small circle + one planet cog per jump | First link | One link per hop, a node burst on each victim, a hop pip that shrinks | The whole path re-glows once, faintly |
| Trap | Glyph stamps down with a dust ring | (armed: idle animation, owner and allies only; the enemy's faint ring is unchanged) | On trigger the glyph flips upright and breaks into the effect | Residue |
| Pillar | Telegraph circle (kept) + rings stacking upward | Column erupts | Element body, cap burst at the top | Falling debris, dust skirt |

| | Fire | Frost | Storm | Earth | Life | Void |
|---|---|---|---|---|---|---|
| **Point** | Comet with a corkscrew of embers; flame runs up the target | Ice lance: dead straight, breaks into a crystal fan | No head: an instant zig-zag bolt that re-strikes 3 ticks later | Tumbling boulder; a thud of dust, pebbles bounce | A seed of light on a slow sine; opens into a flower ring | A dark streak whose after-images lag; pops in a rift |
| **Line** | Flame rolling along the beam; burning scorch line | Fern races down the beam; crystals grow off it and hang | Rail: white core wound with helical arcs, `lichtenberg` at both ends | A fault on the ground: slabs pop up in sequence | A braided vine; leaves bud, pulses run to the end | A black seam that opens to a slit and closes |
| **Cone** | Three rolling flame waves | A gust: shards fly straight, mist hugs the ground, frost sector | 5 to 7 forked bolts fill the fan and flicker twice | The ground ripples out; rows of slabs flip up | A petal wave with curl; flowers in the sector | Undertow: dark streaks run back to the wand, rim arcs close in |
| **Sphere** | Fire dome, then a rising mushroom puff | Nova: a crown of crystals at the radius, glitter hangs | Thunderclap: ball lightning, spokes to the radius, crawlers | Stomp: a ripple of slabs, a dust dome | A ring of light rolls out, flowers open behind it | Collapse to a dot, a held beat, a rim snap |
| **Chain** | A fuse: a spark runs a burning cord, pops per victim | An ice bridge freezes link by link, then crumbles | Arcs (kept), thicker, forked, a plasma node per victim | A skipping stone bounces victim to victim | A sagging braid of light, a heart bloom per ally | A dark tether that pulls taut and snaps |
| **Trap** | Smouldering glyph; trigger: a fire jet | Rime glyph; trigger: two jaws of ice snap shut | Arcs hop between the cog's teeth; trigger: a caged bolt | A stone pressure plate; trigger: plates flip up as spikes | A fairy ring; trigger: a fountain of light | A pit (dark disc); trigger: a rift opens upward |
| **Pillar** | A fire geyser with a rolling cap | A spire growing segment by segment | A bolt column that comes **down** from the sky | Hex basalt segments stacking (the Rising Lance look) | A tree of light: trunk and canopy | A dark shaft; debris falls upward |

Mixed elements: the dominant element draws the body as today; each other element now adds its *secondary and decal* layer, not just sparks.

### Modifiers, triggers and delivery

| Rune | Upgrade |
|---|---|
| Power | Thicker core, one extra circle ring, lower pitch, a 3 % FOV kick for the caster |
| Range | Longer speed lines; one extra far circle on the barrel |
| Duration | P7 doubled; the decal stays and pulses slowly |
| Echo | The secondary explosion: a clock hand sweeps the ground circle for the 15 ticks, then a hollow, paler replay |
| Split | One small circle per bolt on a planet-gear carrier; releases 1 tick apart |
| After Delay | The countdown ring becomes a clock gear with a hand; ticks speed up; the last 4 ticks dim |
| On Hit | A small clutch gear pops at the hit point and engages before the next stage leaves |
| On Expiry | The bolt folds into a pip that unfolds into the next stage |
| On Redstone | A red pulse runs along the ground from the block |
| Uplift | CW: upward speed lines, dust skirt, target trail. CCW: downward streaks, a crater ring |
| Zenith | The warning glint stays a tell. Around it a gear circle assembles at the sky point, facing the target (`FxZenith` gives point, target and delay); the spell leaves through it; a thin designator line fades as it falls |
| Shell (artillery) | Arcing trail with after-images, landing mark, crater decal |
| Drone (sentinel) | Rotor ring, targeting reticle on each victim |
| Blade | A sheath on the weapon; a crescent slash ribbon on the blow |
| Ward | Domes and walls built from gear-toothed panels that assemble ring by ring |

## 6. Reactions: three beats each (mark flares, clash, residue)

The `ReactionSig` shapes stay and grow 1.5 x; each gains a residue of its own.

| Reaction | Clash upgrade | Residue |
|---|---|---|
| thermal_shock | The star freezes for 2 ticks, then bursts | Steam shards |
| blinding_steam | A rolling steam dome lit gold from inside | Wet sheen decal |
| overload | The nova throws a ring of gear teeth | Gold sparks |
| slag | Molten drops arc out | Glowing blobs cooling to dark |
| cauterise | The helix closes with a hiss | `sealed_icon` stamp |
| black_flame | Violet flame, orange core, burning downward | Dark embers |
| shatter | A victim-sized crystal breaks into mirror shards; 2-tick hit-stop | `glint` fall |
| freezing_chain_lightning | Arcs freeze into ice bolts that hang 1 s | They crumble |
| permafrost | Three rings clamp in turn | Frost-and-stone crust |
| slow_bloom | Frost flowers open slowly | Flowers stay 6 s |
| deep_freeze | A dark ice sphere implodes | Glaze on the victim, the silence cog stops mid-turn |
| static_lock | A cage of upright arcs under a gear ring | Static sparks |
| magnetise | Curved field-line ribbons, pebbles align on them | Pebbles drop |
| galvanise | A green bolt runs up the body | An outline glow, 1 s |
| rift_arc | Two rifts joined by a bolt | Twin stains |
| quake | Slabs tilt along the cracks | `crack_web`, dust |
| living_bulwark | Plates bound by vines | Leaves |
| crushing_gravity | Downward streaks, a dished ground ring | Pinned debris |
| transfusion | A double pulse, gold then green | A thread fading |
| life_drain | A crimson spiral into a violet rift | Withered petals |
| singularity | An eclipse disc with a corona | Motes falling in |

## 7. Massive tier: one set piece per template

**Selection, on the client, no wire change.** Templates are already synced (`RuneData.clientExtras()`), and a held wand's grid is visible to every client (the hold glyph reads it today). `SetPieces.match` compares that grid during the hold, and `CastFx.cells` at release, with the massive templates, so the id is known from the first tick of P1. No match (a player-built grid): a **family** piece composed from the dominant element (ties broken by cell order) and the first impact's shape, using sections 4 and 5 at massive size. The id is kept in the cast ledger by seed (one minute today), so a later hit still finds it.

**Fairness before release.** During the hold no server flag says whom the caster could harm. So the pre-release sky dim and screen filters play for the caster only; other viewers see the circles, which are world-space decoration.

**Deferred hits** (a blade's next blow, a trap, a parry, a redstone trigger). The cast plays the arming phases P1 to P3 and a short camera move. If the hit lands while the cinematic still runs, it gets its shots; if it lands later, it plays P5 to P7 with no camera.

**Common spine** (all phases real-scale, tens of blocks): P1 barrel of circles + ground circle + sky circle assembling → P2 lock, sky dim, silence → P3 flash frame, speed lines → P4 the piece's travel → P5 layered shockwaves → P6 the real echo or delayed stage, staged as the secondary → P7 aftermath and sky recovery. `Spectacle.onStage` now receives *every* event of the cast (impacts, pillars, barrages, Zenith strikes, trap triggers), so P6 lands on the real event.

**Sky kit** (`sky/*`): `SkyVeil` (a dome that really darkens or brightens the sky, replacing the fog-only tint), `SkyCircle` (`sky_gear`, 20 to 48 blocks across, at +30 to +50), `CloudRing` (can be punched open), `SkyBolt`, `Aurora`, `Fall` (snow, ember, ash or petal fall around the viewer), `SunDisc` / `MoonDisc`, `GodRays`, `SkyCrack`. All obey `spectacleSky` and the server's fairness flag: never for a player the caster could harm.

Shot codes are defined in section 8. `@x` is the beat a shot waits for.

| Template | Set piece | Sky | Shot list |
|---|---|---|---|
| `worldbreaker` | **The Unmaking.** A 20-block dark disc swallows the ground, frost creeps in, debris floats up and hangs through the quiet second. Burst: 8 fire geysers on a ring, a lightning web between them, a shock dome. Echo: the ring again, turned 22° | An iris opens in the clouds over the caster; bolts drop from its rim | CRANE · TOP@quiet+HOLD · LOW@burst+SLO8 · ORB120@echo · WIDE |
| `siege_barrage` | **Three Arguments.** Three comets (violet, orange, cyan) braid one triple-helix trail. They land on three interlocked ground gears: an implosion, a fireball, an ice crown. Echo: the gears counter-turn and two fire again | Three small sky circles, the "barrels" they are fired through | CRANE · RIDE · SIDE@imp+SLO6 · ORB90@echo · WIDE |
| `winter_citadel` | **The Keep.** The dome builds upward ring by ring from gear panels, frost filigree crawls over it, four brass buttresses, a lightning curtain between two posts, a fire sigil at the door. Echo: a flash wave from base to apex | Snow falls inside 30 blocks; an aurora over the apex | CRANE · ORB180 low · RACK wall→door · TOP · WIDE |
| `artillery_strike` | **Fire Mission.** The flare opens a sky reticle whose 8 marks light as shells are "loaded"; searchlight beams join landing marks to it. Meteor shells with after-images, mushroom caps, crater decals for 15 s; the three cook-offs are fire fountains | The reticle circle; clouds lit orange from below per hit | CRANE · LOW@lock+HOLD · RIDE@shell1 · SIDE+hh · TOP@last · WIDE |
| `kiln_heart` | **Open the Kiln.** A grate-pattern floor glows like a kiln door; embers are drawn in during the hold; a flame-wall cylinder rolls out. Echo: a hollow white-hot ring, slag drops leave glowing dots | A smoke ceiling at +14 lit from below, an ember updraft (one iron cog, no gear stack) | WHIP · TOP · LOW@echo+SLO6 · WIDE |
| `thunderhead` | **The Hunt.** Thick forked bolts hop victim to victim; a small storm cloud forms over each. Echo: one sky bolt falls on every link at the same instant | One anvil cloud over the chain, lit from inside | WHIP · SIDE+RACK per hop · LOW@echo+HOLD · WIDE |
| `gravewell` | **Open Grave.** The ground turns black under a flat spiral; a dark ribbon reaches each victim and drags it in; frost grips the feet on arrival. Echo: the well tolls and dust lifts toward the centre | A column of darkness; motes fall into the well from above | CRANE · TOP+SLO6 · ORB60@echo |
| `dynamo_storm` | **Full Generator.** Three torus coils spin up round the caster, who becomes a Tesla coil: arcs out along the chain, arcs in from the ring, a forked sheet ahead | The sky circle is a stator: arcs crawl round its teeth | WHIP · ORB270 fast+roll · DZ@echo · WIDE |
| `dragons_exhale` | **Forge Dragon.** Two gear segments open at the wand like a jaw; fire rolls down the cone in waves and leaves a burning furrow. First victim: the ground bursts in molten rock. Echo: a blue-white, hotter breath | A smoke pall drifting downwind, ember rain | WHIP · SIDE tracking the flame front · PUSH@burst+SLO6 · LOW@echo · WIDE |
| `event_horizon` | **Let Go.** A black sphere with a bright photon ring; sparks spiral in on a disc; a silent second. Then a white-blue nova with lightning spokes; the echo's nova is larger | The sky circle is dragged into a spiral toward the sphere | CRANE · DZ · HOLD@burst · WIDE thrown back · ORB90@echo |
| `whiteout` | **The Forecast.** Ice comets with crystal trails; each impact grows an ice crown; frost sheets spread and merge; arcs web the craters. Echo: the crowns shatter outward | A white `SkyVeil` and snow curtain over the whole scatter; aurora | CRANE · LOW@shell1+SLO4 · SIDE · TOP@last · WIDE |
| `collapse_shell` | **Soft Landing.** One slow dark shell with a long violet trail lands almost silently. A well opens and draws dust *down*; one silent second; then the largest fireball in the game: a fire dome rising into a mushroom with a rolling cap. Echo: a detonation inside the cloud | The cloud ring is punched open; red underglow | CRANE · RIDE · TOP@land · HOLD@burst · LOW+SLO10 · WIDE far |
| `rolling_thunder` | **Creeping Barrage.** Each impact throws a dirt curtain; a ground bolt zips from each crater to the next; a trench scar stays. Echo: lightning runs the whole line back | Flashes step through the clouds in time with the march | CRANE · SIDE dolly at march speed+hh · PUSH low head-on@echo · WIDE |
| `cathedral` | **Nave of Light.** Eight ribs of light rise and meet in a vault; stained-glass panels between them; a gear rose window at the apex; a kite-shaped arc lattice in front. Echo: a bell toll runs down the ribs | The sky *brightens*; god rays through the rose window | CRANE · LOW inside, looking up+SLO6 · ORB120 · WIDE |
| `thunder_rampart` | **The Rampart.** Stone merlons rise in sequence along the line; a lightning curtain hangs between brass pylons with insulator gears; a dark trap glyph at the aim | A storm line parallel to the wall feeds the pylons | CRANE · SIDE dolly along the wall · RACK wall→trap · LOW@echo · WIDE |
| `amber_prison` | **Honey Glass.** An amber dome with a honeycomb pattern and honey running down it; victims are cased in amber plates under a stopped cog. Echo: the cells light one by one. Decoration inside runs at 0.6 speed | A golden haze, slow gold motes | CRANE · ORB90 slow · PUSH on a victim+SLO6 · TOP · WIDE |
| `headsman` | **The Verdict.** The blow is one 12-block crescent, white core, orange rim, held as an impact frame; the cut opens into a rift that bleeds fire; the caster's after-images mark the blink. Echo: a hollow slash crossing the first | A glowing slash across the clouds | WHIP to profile · HOLD@imp · LOW behind the victim@echo+SLO6 · WIDE short |
| `crimson_harvest` | **Reaping.** A 180° crescent with red petals; a red thread from each victim winds onto a spinning gear behind the caster and comes out green as a healing helix. Echo: the return sweep | A red moon behind the caster, crimson veil | WHIP to low front (moon behind) · ORB90 along the threads · SLO6@echo · WIDE |
| `storm_riposte` | **Counter.** While the parry waits, six lightning needles float round the caster. When it fires (later, no camera) all six and a sky bolt strike the attacker at once | The cloud ring turns and tightens while it waits | WHIP · ORB180 round the caster · RET (60 ticks) |
| `great_communion` | **Communion.** A tree of light: a braided trunk, a branch arcing to every ally and landing in petals, a canopy ring of leaves; flowers open on the ground. Echo: bright nodes travel the branches | The sky brightens; petals fall over 30 blocks | CRANE · ORB120 climbing the trunk · RACK trunk→ally · TOP · WIDE |
| `bulwark_hymn` | **Hymn in Stone.** Stone plates rise in four concentric rings, one per bass note, fly to the allies and lock with a rivet flash; stave lines with mote notes ring the caster. Echo: seams re-forge, glowing | Standing-wave rings pulse in the sky on the beat | CRANE · TOP cut on the beats · PUSH on an ally+SLO6 · ORB90 · WIDE |
| `mercy_and_malice` | **The Ledger.** Two interlocked ground gears: a light one throws motes to allies, a dark one draws red threads from enemies; the threads change colour through an orb at the caster. The chain is a violet tether | Two half-discs: light on the allies' side, dark on the other | CRANE · TOP · SIDE along the divide+RACK ally→enemy · SLO6@echo · WIDE |
| `hunter_killer` | **Search and Destroy.** A gear reticle locks onto each victim in turn; arcs; then a 12-tick sweeping beam that leaves a molten cut line cooling on the ground. Echo: a second cut crossing the first | A red designator line from a small sky circle through the drone | WHIP · RIDE the drone · SIDE+SLO6 · TOP (the X) |
| `dive_bomber` | **One Way.** A corkscrew contrail and after-images down the dive; fireball and dust ring; a void flower of rift petals opens in the crater | The contrail from high altitude | CRANE · RIDE the dive (FOV widening, hh rising) · HOLD@imp · LOW@echo+SLO6 · TOP |
| `sunfall` | **Noon.** A small sun (white core, looping prominences) sinks from +30 onto the caster; a fire wall to the full radius. One second later gear teeth of stone rise all round the ring, a gear as wide as the blast, and lightning jumps tooth to tooth. Echo: the corona again | The sky goes white-gold, then an eclipse ring and a halo | CRANE · LOW up at the sun+DZ · TOP@burst · ORB120@echo · WIDE far |
| `leviathans_breath` | **From the Deep.** A flood of freezing mist with dark undertow ribbons running back; ice ribs rise in two rows down the cone, a ribcage tunnel. First victim: an iceberg bursts with arcs. Echo: the ribs crack (`minecraft:entity.elder_guardian.curse`) | A deep blue-green veil, caustic light on the ground, snow | WHIP · SIDE dolly through the ribs · PUSH@burst+SLO8 · LOW under the ribs@echo · WIDE |
| `titans_court` | **Kneel.** Double-size plates orbit the caster as a crown; the fault line thrusts up a colonnade of stone in sequence, lit by arcs; victims get downward pressure streaks and flattened dust rings | A huge gear lowers 4 blocks overhead, a ceiling pressing down | WHIP · LOW behind the caster · SIDE dolly along the colonnade · TOP@echo · WIDE |
| `colossal_lance` | **Spear of the World.** Three telegraph rings stack upward; the column erupts and pierces the sky circle, which shatters into burning gear fragments. Echo: a second column of visible hex segments; debris rains | A punched cloud ring; falling gear shards | CRANE · TOP@tell · HOLD@fire · LOW tilting up after a launched target+SLO8 · WIDE far |

Every massive list ends with RET. Per set piece: at most 1,200 ribbon segments, 400 decal tiles, 1,500 mesh quads and 2,000 particles (section 11); each class declares its counts in its header.

## 8. Camera v2

**Kept:** first person until release; skip on a movement key, Esc or any screen; the PvP-tag stop; the wall raycast; the cut when hurt; the 100-tick gap; caster only. Total length at most 130 ticks, inside the server's `CINEMATIC_TICKS` (140), so the PvP stop still covers it.

**Beat-anchored, not clocked.** A shot is `{type, params, anchor, min, max}`. It starts when its anchor beat arrives, or when the previous shot reaches `max`. Beats: `rel` release, `imp` first impact, `burst` a delayed stage, `echo`, `shell(n)`, `tell`, `lock`, `quiet`, `land`, `fire`, `last`. Most are known ahead (`fx_delay_ticks`, barrage impact ticks, pillar delay, echo delay), so the camera is in place *before* the burst. For an instant spell the first impact is seen in first person; a 4-tick WHIP then lands on the P5 bloom, and P6 gets the slow beat. A shot whose beat never arrives (a blade that has not struck yet) ends at its `max`, and the list goes to RET.

| Code | Shot |
|---|---|
| CRANE | Up and back over the shoulder (today's shot 2), 14 to 20 ticks |
| WHIP | Whip pan: up to 120° of yaw in 4 ticks, FOV x1.12; it hides the cut |
| PUSH | Fast push-in on a subject, ease-out, 8 to 12 ticks |
| DZ | Dolly-zoom: the camera recedes 6 → 14 blocks while FOV narrows so the subject keeps its size |
| ORBn | Orbit n degrees round the focus, radius 1.6 x size, height 0.35 x radius |
| LOW | 0.4 blocks above the ground, looking up: the shot that shows the sky piece |
| TOP | Straight down from 1.5 x size, turning 20°: circles and cracks read as a mandala |
| RIDE | Behind a shell, drone or lance head, at most 12 ticks |
| SIDE | Side-on tracking dolly (today's shot 3) |
| RACK a→b | The look point slides from a near subject to a far one in 6 ticks while FOV snaps 1.0 → 0.82 (with a blur pulse from section 9; Minecraft has no depth of field) |
| SLOn | Slow beat for n ticks on the current shot: `VfxClock` x0.3, FOV x0.9, sounds pitched down 20 % |
| HOLD | Freeze: `VfxClock` hit-stop for 2 to 3 ticks, camera still, an impact frame (section 9) |
| WIDE | High orbit over the aftermath (today's shot 4) |
| RET | Blend back into the player's eyes, 14 ticks |
| +hh, +roll | Handheld noise; roll up to 12° |

- **Slow motion is ours only.** The world and the server never slow down. Only the mod's decoration clock does; tells keep real time.
- **Handheld** is the shake model below with a small constant floor; the director reads it, so shake no longer switches off during a cinematic.
- **Cuts** test three candidate positions (the planned one, its mirror, 3 blocks higher) and take the first with a clear line to the subject, then apply the wall raycast.
- **Limits:** FOV factor 0.6 to 1.3; outside a WHIP at most 12° of turn per tick; letterbox bars slide in over 6 ticks.
- **Config `cinematicIntensity`:** `full`, `calm` (no WHIP, roll, SLO, DZ or RIDE: today's feel with the new framing), `off`.
- **Testable:** `ShotScript` stays free of Minecraft types, like `ShotPlan`; one unit test per shot type plus a test that all 28 lists fit 130 ticks.

### Camera shake: a trauma model

One value, **trauma** (0 to 1), per client. Events add to it; it decays on its own. The camera offset is `trauma² × max angle × noise(time)`, with smooth Perlin noise per axis (yaw, pitch, roll, each its own seed), sampled at render time. So it trembles and settles instead of jittering, and it is the same at any frame rate. Angles only: the view moves, the aim does not.

| Channel | When | Small | Medium | Massive | Set piece |
|---|---|---|---|---|---|
| **Tremble**: fast noise (12 Hz), a trauma floor that grows with the charge | P1, caster only | up to 0.05 | 0.05 → 0.15 | 0.10 → 0.30 | 0.10 → 0.35 |
| **Kick**: a pitch impulse on a damped spring, back in 6 ticks, plus trauma | P3 | 0.3°, +0.05 | 0.8°, +0.15 | 1.5°, +0.30 | 2.5°, +0.50 |
| **Rumble**: slow noise (6 Hz), trauma added at the hit; each echo adds 60 % of it | P5, P6 | +0.10 within 8 blocks, caster only | +0.25 within 16 | +0.50 within 32 | +0.80 within 48 |
| **Sway**: a 0.4 Hz drift of roll and pitch, 0.3°, fading over 3 s | P7 | – | – | yes | yes |

- **Distance:** rumble falls off as `(1 − d/R)²` from the hit, so a big spell shakes nearby players too.
- **Decay:** 1.5 per second (small, medium), 0.8 per second (massive, set piece).
- **Limits at 100 %:** yaw and pitch 2.5°, roll 3°. The charge tremble never exceeds 0.2°, which is 7 cm of drift at 20 blocks.
- **Fairness (kept):** never for a player the caster could harm.
- **Setting:** the existing `screenShake` slider (0 to 100 %, default 60) becomes "Camera shake" and scales all four channels. It is separate from `screenFilters`. `cinematicIntensity: calm` drops the sway.
- **Code:** `CameraShake` holds the maths with no Minecraft types and is unit-tested (accumulation, decay, continuity of the noise, the limits).

## 9. Screen filters (post-processing)

The mod's own `PostChain` (not `GameRenderer.postEffect`, which vanilla replaces), with uniforms set per frame. Checked in the NeoForge 21.1.228 jar: the `PostChain` constructor, `process(float)`, `resize` and `setUniform(String, float)` are public.

**At most 3 passes at once**, chosen each frame by an arbiter in `ScreenFx`; nothing runs while every strength is zero.

| Slot | Pass | Holds |
|---|---|---|
| **C** | Composite, full resolution, always the one main pass | UV distortion (ripple, shimmer, swirl) → scene sample with aberration and radial taps → colour (desaturate with colour pop, grade, two-tone, white-out) → ink edges (Sobel on luminance) → vignette, grain |
| **B** | Bright pass + blur, two passes at half resolution | One mode at a time: *bloom* (round), *streak* (wide horizontal: the anamorphic flare), *rays* (radial from the light's screen position: god rays) |
| **F** | Feedback, one pass | Blends the previous frame for after-images and motion blur. It takes B's place while it runs |
| **O** | Overlay: plain GUI quads, no pass | Speed lines, letterbox, frosted lens, breath fog, edge cracks, dust, ember specks, hit flash |

Intensity is a percentage of the full strength, by cast scale (S small, M medium, Mv massive, SP set piece).

| Filter | Slot | Who and when | S | M | Mv | SP | With `reduceFlashing` |
|---|---|---|---|---|---|---|---|
| Hit flash (soft vignette, 2 ticks, alpha 0.08) | O | Every spell, P5 | 100 | – | – | – | Kept |
| Bloom on bright spell pixels | B bloom | Every element, P3 to P6 | 0 | 30 | 60 | 100 | Same |
| Refraction ripple travelling with the shockwave (2 rings at most) | C | Sphere, Pillar and shell bursts, P5 and P6 | 0 | 0 | 60 | 100 | Same |
| World desaturated to 35 %, only the spell's hue stays saturated | C | Massive charge, P1 to P2, fading over 6 ticks | 0 | 0 | 50 | 100 | Same |
| Toon ink edges | C | The beat: P2 lock and every HOLD | 0 | 0 | 0 | 100 | Same |
| Impact frame: 1 to 3 two-tone frames, inverted or black-and-white, inked in the element colour | C | P5 on HOLD | 0 | 0 | 60 (1 frame) | 100 | One held black-and-white frame, 2-tick fades, no inversion |
| Chromatic aberration + radial blur from the aim point | C | P3 | 0 | 30 | 60 | 100 | Not repeated within 10 ticks |
| After-image and motion blur | F | P3 for 4 to 6 ticks; WHIP and RIDE | 0 | 0 | 50 | 100 | Same |
| Anamorphic flare and light streaks | B streak | Line beams, Pillar, sky bolts, P3 to P5 | 0 | 20 | 60 | 100 | Same |
| Soft halo and god rays | B rays | Life, P5 to P7 | 0 | 0 | 50 | 100 | Same |
| Lightning white-out + sky flicker | C + `SkyVeil` | Storm, P5 and each sky bolt | 0 | 0 | 40 | 80 | A 4-tick brightening of at most 0.15, once per 10 ticks; no flicker |
| Frosted lens + breath fog at the rim | O | Frost, P5 to P7, viewer inside the radius | 0 | 30 | 60 | 100 | Same |
| Heat shimmer (edge and lower-third wobble) + ember specks | C + O | Fire, P5 to P7, inside the radius | 0 | 30 | 60 | 100 | Same |
| Screen-edge cracks + dust, snapping in with the hit, fading over 20 ticks | O | Earth, P5 | 0 | 30 | 60 | 100 | Same |
| Negative swirl round the focus | C | Void, P2 and P5 | 0 | 0 | 50 | 100 | A dark desaturated swirl, no inversion |
| Element grade + vignette | C | Massives, P2 to P7 | 0 | 0 | 60 | 100 | Same |
| Speed lines from the aim point | O | P3 and RIDE, caster only | 0 | 40 | 70 | 100 | Same |
| Pressure wave: the air draws in for 2 ticks, then a lit, bending front runs out | C | Blasts (below) | 0 | 40 | 70 | 100 | Same |
| Burning light with rays at the blast | C | Blasts | 0 | 40 | 70 | 100 | Smaller and dimmer, most of the screen untouched |
| Printed dots (halftone) in the spell's colour | C | Blasts | 0 | 30 | 65 | 100 | Same |
| Torn picture: shifted slices and split colours | C | Storm blasts | 0 | 30 | 65 | 100 | Slices change half as often |
| Charred, burning screen edges | C | Fire, Void and neutral blasts | 0 | 30 | 65 | 100 | Same |
| Broken glass | C | Blasts of force 0.75 and up | 0 | 0 | 60 | 100 | Same |
| Film grain + letterbox bars | C + O | During a cinematic only | – | – | – | 100 | Same |

**Blasts** (`BlastForce`, `BlastFx`): a hit's force is 0.7 x its Power runes (0.3 each, 0.45 polished, at most 1) + 0.3 for a burst (Sphere, shell, Pillar, crushing well) + 0.15 for a fiery burst, or + 0.1 for a bolt with Power. From 0.4 on it explodes. Force also lifts every filter but the flashes up to 1.5 sizes, so small Power spells get some of the bigger ones' filters. Never for Life.

**A massive's default sequence:** P1 colour pop and grade fade in → P2 ink edges → P3 aberration, radial blur, after-image, speed lines (C + F) → P4 bloom or streaks (C + B) → P5 impact frame on HOLD, then ripple and the element's edge → P6 a second ripple → P7 grade, grain and edge fade out.

**Signature filter per set piece** (on top of its element's): ink edges and impact frame for `headsman`; negative swirl and colour pop for `event_horizon`, `gravewell`, `collapse_shell`; god rays for `sunfall`, `cathedral`, `great_communion`, `bulwark_hymn`; white-out and flicker for `thunderhead`, `dynamo_storm`, `storm_riposte`, `thunder_rampart`; frosted lens for `whiteout`, `winter_citadel`, `leviathans_breath`; heat shimmer for `kiln_heart`, `dragons_exhale`, `artillery_strike`, `siege_barrage`, `dive_bomber`; edge cracks for `titans_court`, `colossal_lance`, `rolling_thunder`, `worldbreaker`; streak for `hunter_killer`; a red colour pop for `crimson_harvest`; an amber grade with a soft rim blur for `amber_prison`; a grade that turns from light to dark on the echo for `mercy_and_malice`. Non-massive spells take their dominant element's rows at S or M.

- **Who sees it:** the caster in full; other viewers scaled by distance to nothing at 16 (medium), 32 (massive) or 48 blocks (set piece). Never a player the caster could harm (the server's existing fairness flag); before release, the caster only.
- **Config:** `screenFilters` = `off` / `subtle` (slot C and overlays only at x0.4: no distortion, no inversion, no B or F) / `full`. A separate `reduceFlashing`, **on by default**, changes the strobing filters as the table says, and no full-screen luminance change repeats within 10 ticks.
- **Also honoured:** vanilla's Distortion Effects slider scales ripple, shimmer, swirl, blur and aberration; vanilla's Hide Lightning Flashes mutes the white-out and sky flicker.
- **Shader packs:** when one is active, slots C, B and F are skipped. The overlays still work.

## 11. Budgets and LOD (targets, to be measured)

| Per cast, decoration only | Small | Medium | Massive | Set piece |
|---|---|---|---|---|
| Particles (today 60 / 200 / 600 / 1,300) | 100 | 320 | 800 | 2,000 |
| Ribbon segments | 48 | 160 | 400 | 1,200 |
| Decal quads (terrain tiles count) | 12 | 40 | 120 | 400 |
| Mesh quads | 0 | 96 | 300 | 1,500 |

- **Richness comes from ribbons, decals and meshes,** which are a few quads each, not from particle counts.
- **Global live caps:** particles 2,000 → 3,000 (still a client setting); ribbons 64 → 128; decals 32 → 64; spectacle pools 96 → 192 ribbons and 48 → 96 decals; 16 meshes. Only one set piece and one sky per client at a time: the nearest wins, the others fall back to the massive tier.
- **Over the cap,** drop in this order: P7, P6 decoration, P4. Never a tell, never the P5 core.
- **Fill rate:** at most 3 screen-filling additive layers at once. Wide ribbons and meshes use textured sprites at alpha 0.6 or less, which also ends the white-out of finding 4.
- **LOD (unchanged, plus one tier):** under 16 blocks full; 16 to 48 half the particles, no sub-emitters, debris or after-images; 48 to 96 silhouette only (ribbons, meshes, decals, core sprites, tells); beyond 96 nothing, except a massive's silhouette and sky to 128.
- **Quality:** `reduced` keeps every phase with half the layers and no P6 bloom; `minimal` is tells only. `othersMultiplier` stays.
- **Frame-time targets** within 16 blocks: small 0.3 ms, massive 1 ms (today's goal), set piece 2.5 ms. `VfxShoot` should write average and worst frame time per variant to `report.txt`.
