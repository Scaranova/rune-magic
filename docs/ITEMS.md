# Verified external items

Checked against `create-1.21.1-6.0.10.jar` and the vanilla 1.21.1 client jar (neoform cache). "Verified" means:
the id has an `item.*`/`block.*` key in the jar's `en_us.json`, **and** the proof file produces it (unconditional,
non-compat recipe), drops it (loot table), or places it (worldgen feature wired by a NeoForge biome modifier).
Bucket items are filled by a game mechanic; `create:honey` is a fluid id, not an item.

`src/test/resources/known_items.txt` holds exactly the ids marked **yes**. Add an id there only after verifying it the same way.
Tags (`c:*`, `minecraft:*` tags) are not item ids and are not covered.

## Allowed

| id | source jar | how obtained | proof (path in jar) | verified |
|---|---|---|---|---|
| `create:crimsite` | create-1.21.1-6.0.10.jar | overworld worldgen (striated ores) | `data/create/worldgen/configured_feature/striated_ores_overworld.json` | yes |
| `create:asurine` | create-1.21.1-6.0.10.jar | overworld worldgen (striated ores) | `data/create/worldgen/configured_feature/striated_ores_overworld.json` | yes |
| `create:veridium` | create-1.21.1-6.0.10.jar | overworld worldgen (striated ores) | `data/create/worldgen/configured_feature/striated_ores_overworld.json` | yes |
| `create:ochrum` | create-1.21.1-6.0.10.jar | overworld worldgen (striated ores) | `data/create/worldgen/configured_feature/striated_ores_overworld.json` | yes |
| `create:limestone` | create-1.21.1-6.0.10.jar | overworld worldgen (striated ores) | `data/create/worldgen/configured_feature/striated_ores_overworld.json` | yes |
| `create:scoria` | create-1.21.1-6.0.10.jar | worldgen (nether + overworld striated ores); also smelt soul sand | `data/create/worldgen/configured_feature/striated_ores_nether.json` | yes |
| `create:scorchia` | create-1.21.1-6.0.10.jar | nether worldgen; also 8 scoria + black dye (crafting/palettes/scorchia.json) | `data/create/worldgen/configured_feature/striated_ores_nether.json` | yes |
| `create:zinc_ore` | create-1.21.1-6.0.10.jar | worldgen | `data/create/worldgen/configured_feature/zinc_ore.json` | yes |
| `create:deepslate_zinc_ore` | create-1.21.1-6.0.10.jar | worldgen | `data/create/worldgen/configured_feature/zinc_ore.json` | yes |
| `create:raw_zinc` | create-1.21.1-6.0.10.jar | mine zinc ore | `data/create/loot_table/blocks/zinc_ore.json` | yes |
| `create:zinc_ingot` | create-1.21.1-6.0.10.jar | smelt raw zinc | `data/create/recipe/smelting/zinc_ingot_from_raw_ore.json` | yes |
| `create:zinc_nugget` | create-1.21.1-6.0.10.jar | craft from zinc ingot | `data/create/recipe/crafting/materials/zinc_nugget_from_decompacting.json` | yes |
| `create:rose_quartz` | create-1.21.1-6.0.10.jar | craft: quartz + redstone | `data/create/recipe/crafting/materials/rose_quartz.json` | yes |
| `create:polished_rose_quartz` | create-1.21.1-6.0.10.jar | sandpaper polishing of rose quartz | `data/create/recipe/sandpaper_polishing/rose_quartz.json` | yes |
| `create:cinder_flour` | create-1.21.1-6.0.10.jar | crushing wheels: netherrack (recipe is disabled only if exnihilosequentia is installed) | `data/create/recipe/crushing/netherrack.json` | yes |
| `create:powdered_obsidian` | create-1.21.1-6.0.10.jar | crushing wheels: obsidian | `data/create/recipe/crushing/obsidian.json` | yes |
| `create:experience_nugget` | create-1.21.1-6.0.10.jar | crushing wheels: ores, e.g. gold ore (chance) | `data/create/recipe/crushing/gold_ore.json` | yes |
| `create:electron_tube` | create-1.21.1-6.0.10.jar | craft: polished rose quartz + iron sheet | `data/create/recipe/crafting/materials/electron_tube.json` | yes |
| `create:super_glue` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/super_glue.json` | yes |
| `create:builders_tea` | create-1.21.1-6.0.10.jar | spout: fill glass bottle with tea | `data/create/recipe/filling/builders_tea.json` | yes |
| `create:tree_fertilizer` | create-1.21.1-6.0.10.jar | craft: 2 small flowers + coral + bone meal | `data/create/recipe/crafting/appliances/tree_fertilizer.json` | yes |
| `create:blaze_cake_base` | create-1.21.1-6.0.10.jar | compacting: egg + sugar + cinder flour | `data/create/recipe/compacting/blaze_cake.json` | yes |
| `create:blaze_cake` | create-1.21.1-6.0.10.jar | spout: blaze cake base + 250 mB lava | `data/create/recipe/filling/blaze_cake.json` | yes |
| `create:sand_paper` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/materials/sand_paper.json` | yes |
| `create:andesite_alloy` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/mixing/andesite_alloy.json` | yes |
| `create:brass_ingot` | create-1.21.1-6.0.10.jar | heated mixing: copper + zinc | `data/create/recipe/mixing/brass_ingot.json` | yes |
| `create:brass_nugget` | create-1.21.1-6.0.10.jar | craft from brass ingot | `data/create/recipe/crafting/materials/brass_nugget_from_decompacting.json` | yes |
| `create:precision_mechanism` | create-1.21.1-6.0.10.jar | sequenced assembly | `data/create/recipe/sequenced_assembly/precision_mechanism.json` | yes |
| `create:andesite_casing` | create-1.21.1-6.0.10.jar | andesite alloy applied on stripped log | `data/create/recipe/item_application/andesite_casing_from_log.json` | yes |
| `create:brass_casing` | create-1.21.1-6.0.10.jar | brass ingot applied on stripped log | `data/create/recipe/item_application/brass_casing_from_log.json` | yes |
| `create:copper_casing` | create-1.21.1-6.0.10.jar | copper ingot applied on stripped log | `data/create/recipe/item_application/copper_casing_from_log.json` | yes |
| `create:copper_nugget` | create-1.21.1-6.0.10.jar | craft from copper ingot | `data/create/recipe/crafting/materials/copper_nugget.json` | yes |
| `create:copper_sheet` | create-1.21.1-6.0.10.jar | mechanical press: copper ingot | `data/create/recipe/pressing/copper_ingot.json` | yes |
| `create:iron_sheet` | create-1.21.1-6.0.10.jar | mechanical press: iron ingot | `data/create/recipe/pressing/iron_ingot.json` | yes |
| `create:golden_sheet` | create-1.21.1-6.0.10.jar | mechanical press: gold ingot | `data/create/recipe/pressing/gold_ingot.json` | yes |
| `create:brass_sheet` | create-1.21.1-6.0.10.jar | mechanical press: brass ingot | `data/create/recipe/pressing/brass_ingot.json` | yes |
| `create:sturdy_sheet` | create-1.21.1-6.0.10.jar | sequenced assembly (powdered obsidian chain) | `data/create/recipe/sequenced_assembly/sturdy_sheet.json` | yes |
| `create:cogwheel` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/deploying/cogwheel.json` | yes |
| `create:large_cogwheel` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/deploying/large_cogwheel.json` | yes |
| `create:shaft` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/shaft.json` | yes |
| `create:clutch` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/clutch.json` | yes |
| `create:gearshift` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/gearshift.json` | yes |
| `create:speedometer` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/speedometer.json` | yes |
| `create:stressometer` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/stressometer_from_conversion.json` | yes |
| `create:propeller` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/propeller.json` | yes |
| `create:whisk` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/whisk.json` | yes |
| `create:brass_hand` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/brass_hand.json` | yes |
| `create:goggles` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/goggles.json` | yes |
| `create:wheat_flour` | create-1.21.1-6.0.10.jar | millstone: wheat | `data/create/recipe/milling/wheat.json` | yes |
| `create:dough` | create-1.21.1-6.0.10.jar | craft / mixing: wheat flour + water | `data/create/recipe/crafting/appliances/dough.json` | yes |
| `create:bar_of_chocolate` | create-1.21.1-6.0.10.jar | spout / compacting: chocolate fluid | `data/create/recipe/compacting/chocolate.json` | yes |
| `create:honeyed_apple` | create-1.21.1-6.0.10.jar | spout: apple + honey | `data/create/recipe/filling/honeyed_apple.json` | yes |
| `create:sweet_roll` | create-1.21.1-6.0.10.jar | spout: bread + milk | `data/create/recipe/filling/sweet_roll.json` | yes |
| `create:chocolate_glazed_berries` | create-1.21.1-6.0.10.jar | spout: sweet berries + chocolate | `data/create/recipe/filling/chocolate_glazed_berries.json` | yes |
| `create:cardboard` | create-1.21.1-6.0.10.jar | press: pulp | `data/create/recipe/pressing/cardboard.json` | yes |
| `create:pulp` | create-1.21.1-6.0.10.jar | mixing / craft | `data/create/recipe/mixing/cardboard_pulp.json` | yes |
| `create:rose_quartz_lamp` | create-1.21.1-6.0.10.jar | craft | `data/create/recipe/crafting/kinetics/rose_quartz_lamp.json` | yes |
| `minecraft:iron_ingot` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/husk.json` | yes |
| `minecraft:iron_nugget` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/bastion_other.json` | yes |
| `minecraft:gold_ingot` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/bastion_other.json` | yes |
| `minecraft:gold_nugget` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/igloo_chest.json` | yes |
| `minecraft:copper_ingot` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/drowned.json` | yes |
| `minecraft:raw_iron` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/iron_ore.json` | yes |
| `minecraft:raw_gold` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/gold_ore.json` | yes |
| `minecraft:raw_copper` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/copper_ore.json` | yes |
| `minecraft:iron_block` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/iron_block.json` | yes |
| `minecraft:gold_block` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/gold_block.json` | yes |
| `minecraft:copper_block` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/copper_block.json` | yes |
| `minecraft:redstone` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/witch.json` | yes |
| `minecraft:quartz` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/bastion_treasure.json` | yes |
| `minecraft:amethyst_shard` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/chests/ancient_city.json` | yes |
| `minecraft:lapis_lazuli` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/lapis_ore.json` | yes |
| `minecraft:glowstone_dust` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/witch.json` | yes |
| `minecraft:diamond` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/diamond_ore.json` | yes |
| `minecraft:emerald` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/evoker.json` | yes |
| `minecraft:coal` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/coal_ore.json` | yes |
| `minecraft:charcoal` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/campfire.json` | yes |
| `minecraft:flint` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/gravel.json` | yes |
| `minecraft:blaze_powder` | minecraft_1.21.1_client.jar | recipe | `data/minecraft/recipe/blaze_powder.json` | yes |
| `minecraft:blaze_rod` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/blaze.json` | yes |
| `minecraft:fire_charge` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/ruined_portal.json` | yes |
| `minecraft:magma_cream` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/magma_cube.json` | yes |
| `minecraft:lava_bucket` | minecraft_1.21.1_client.jar | use a bucket on a lava source | `- (game mechanic)` | yes |
| `minecraft:snowball` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/snow.json` | yes |
| `minecraft:snow_block` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/snow_block.json` | yes |
| `minecraft:ice` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/ice.json` | yes |
| `minecraft:packed_ice` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/packed_ice.json` | yes |
| `minecraft:blue_ice` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/blue_ice.json` | yes |
| `minecraft:powder_snow_bucket` | minecraft_1.21.1_client.jar | use a bucket on powder snow | `- (game mechanic)` | yes |
| `minecraft:lightning_rod` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/lightning_rod.json` | yes |
| `minecraft:breeze_rod` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/breeze.json` | yes |
| `minecraft:wind_charge` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/trial_chambers/reward_common.json` | yes |
| `minecraft:andesite` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/andesite.json` | yes |
| `minecraft:stone` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/stone.json` | yes |
| `minecraft:cobblestone` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/cobblestone.json` | yes |
| `minecraft:obsidian` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/obsidian.json` | yes |
| `minecraft:clay_ball` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/clay.json` | yes |
| `minecraft:brick` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/archaeology/desert_well.json` | yes |
| `minecraft:glistering_melon_slice` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/ruined_portal.json` | yes |
| `minecraft:golden_apple` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/igloo_chest.json` | yes |
| `minecraft:golden_carrot` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/bastion_other.json` | yes |
| `minecraft:ghast_tear` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/ghast.json` | yes |
| `minecraft:honeycomb` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/chests/trial_chambers/corridor.json` | yes |
| `minecraft:bucket` | minecraft_1.21.1_client.jar | craft: 3 iron ingots (for the honey-bucket refill: the empty bucket is handed back) | `data/minecraft/recipe/bucket.json` | yes |
| `minecraft:honey_bottle` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/trial_chambers/reward_common.json` | yes |
| `minecraft:apple` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/oak_leaves.json` | yes |
| `minecraft:wheat` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/wheat.json` | yes |
| `minecraft:sugar` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/witch.json` | yes |
| `minecraft:egg` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/chests/village/village_fletcher.json` | yes |
| `minecraft:bone` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/stray.json` | yes |
| `minecraft:bone_meal` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/cod.json` | yes |
| `minecraft:ender_pearl` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/enderman.json` | yes |
| `minecraft:ender_eye` | minecraft_1.21.1_client.jar | recipe | `data/minecraft/recipe/ender_eye.json` | yes |
| `minecraft:echo_shard` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/chests/ancient_city.json` | yes |
| `minecraft:chorus_fruit` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/chorus_plant.json` | yes |
| `minecraft:phantom_membrane` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/phantom.json` | yes |
| `minecraft:fermented_spider_eye` | minecraft_1.21.1_client.jar | recipe | `data/minecraft/recipe/fermented_spider_eye.json` | yes |
| `minecraft:spider_eye` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/witch.json` | yes |
| `minecraft:wither_rose` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/wither_rose.json` | yes |
| `minecraft:slime_ball` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/slime.json` | yes |
| `minecraft:string` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/cat.json` | yes |
| `minecraft:feather` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/parrot.json` | yes |
| `minecraft:leather` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/cow.json` | yes |
| `minecraft:gunpowder` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/ghast.json` | yes |
| `minecraft:prismarine_shard` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/guardian.json` | yes |
| `minecraft:prismarine_crystals` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/guardian.json` | yes |
| `minecraft:nautilus_shell` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/gameplay/fishing/treasure.json` | yes |
| `minecraft:rabbit_foot` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/entities/rabbit.json` | yes |
| `minecraft:nether_wart` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/nether_wart.json` | yes |
| `minecraft:soul_sand` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/soul_sand.json` | yes |
| `minecraft:netherrack` | minecraft_1.21.1_client.jar | loot | `data/minecraft/loot_table/blocks/netherrack.json` | yes |
| `minecraft:stick` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/witch.json` | yes |
| `minecraft:oak_planks` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/oak_planks.json` | yes |
| `minecraft:paper` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/shipwreck_map.json` | yes |
| `minecraft:book` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/bookshelf.json` | yes |
| `minecraft:glass` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/glass.json` | yes |
| `minecraft:glass_pane` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/blocks/glass_pane.json` | yes |
| `minecraft:glass_bottle` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/entities/witch.json` | yes |
| `minecraft:compass` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/ancient_city.json` | yes |
| `minecraft:clock` | minecraft_1.21.1_client.jar | loot + recipe | `data/minecraft/loot_table/chests/ruined_portal.json` | yes |
| `minecraft:spyglass` | minecraft_1.21.1_client.jar | recipe | `data/minecraft/recipe/spyglass.json` | yes |
| `minecraft:hay_block` | minecraft_1.21.1_client.jar | recipe (9 wheat) | `data/minecraft/recipe/hay_block.json` | yes |
| `minecraft:slime_block` | minecraft_1.21.1_client.jar | recipe (9 slime balls) | `data/minecraft/recipe/slime_block.json` | yes |
| `create:honey` | create-1.21.1-6.0.10.jar | FLUID (tag `c:honey`). Honey bottle emptied = 250 mB; heated mixing of a honey block = 1000 mB (`mixing/honey.json`); Create pipes pull it from a full bee nest / beehive | `data/create/recipe/emptying/honey_bottle.json` | yes |
| `create:honey_bucket` | create-1.21.1-6.0.10.jar | fill an empty bucket with `create:honey` (spout, or bucket on a source); tag `c:buckets/honey` | `data/c/tags/item/buckets/honey.json` | yes |

## Banned: registered but NOT obtainable in survival

No recipe, loot table, worldgen, tag or any other file under `data/` in the jar mentions these ids. Never use them.

| id | registered (lang key) | references under `data/` |
|---|---|---|
| `create:chromatic_compound` | yes | 0 |
| `create:refined_radiance` | yes | 0 |
| `create:shadow_steel` | yes | 0 |

## Traps

- Mana is `create:honey`. Vanilla 1.21.1 has no honey fluid or honey bucket. Prefer the fluid tag `c:honey` (`create:honey` + `create:flowing_honey`) for ingredients.
- Other consumers of honey: Create honey bottle (250), honeyed apple (250), honey block (1000); `simulated:honey_glue` (500). No clash.

- `create:tree_fertilizer` has two recipes: the usable one is `crafting/appliances/tree_fertilizer.json`; `crafting/tree_fertilizer.json` only loads with `upgrade_aquatic`.
- `create:blaze_cake` needs `create:blaze_cake_base` first.
- `create:experience_nugget` comes from crushing wheels (chance outputs), so it is mid-game, not early.
- A lang key alone proves nothing (see the banned three). Their casings (`create:refined_radiance_casing`, `create:shadow_steel_casing`) have loot tables but depend on the banned items: not listed either.
