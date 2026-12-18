package com.runemagic;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.Map;

/** Items and data components. */
public final class ModContent {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ItemIds.MOD);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, ItemIds.MOD);
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ItemIds.MOD);

    /** The grid placed in a wand. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WandGrid>> GRID =
            COMPONENTS.registerComponentType("grid", b -> b.persistent(WandGrid.CODEC).networkSynchronized(WandGrid.STREAM_CODEC));
    /** Mana reserve in the wand (honey, mB, per the spell rules). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MANA =
            COMPONENTS.registerComponentType("mana", b -> b.persistent(Codec.intRange(0, Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** Set when a creative player put runes in the grid without paying: removing them gives nothing back. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> CREATIVE_RUNES =
            COMPONENTS.registerComponentType("creative_runes", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    /** A Grimoire's closed pages and which one is open. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GrimoirePages>> PAGES =
            COMPONENTS.registerComponentType("grimoire_pages", b -> b.persistent(GrimoirePages.CODEC).networkSynchronized(GrimoirePages.STREAM_CODEC));
    /** A rune finished by sandpaper in its sequenced assembly (Create): costs less stress in a grid. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> POLISHED =
            COMPONENTS.registerComponentType("polished", b -> b.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));
    /** A grid written onto a spell card, with the wand spec it was written from. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpellCard>> SPELL_CARD =
            COMPONENTS.registerComponentType("spell_card", b -> b.persistent(SpellCard.CODEC).networkSynchronized(SpellCard.STREAM_CODEC));

    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<SpellCardCopyRecipe>> SPELL_CARD_COPY =
            RECIPE_SERIALIZERS.register("spell_card_copy", () -> new SimpleCraftingRecipeSerializer<>(SpellCardCopyRecipe::new));

    public static final Map<String, DeferredItem<WandItem>> WANDS = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<RuneItem>> RUNES = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<? extends Item>> PARTS = new LinkedHashMap<>();

    public static final DeferredItem<RuneManualItem> MANUAL =
            ITEMS.registerItem(ItemIds.MANUAL, RuneManualItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<TrainingDummyItem> DUMMY =
            ITEMS.registerItem(ItemIds.DUMMY, TrainingDummyItem::new, new Item.Properties().stacksTo(16));

    static {
        ItemIds.WANDS.forEach((path, spec) -> WANDS.put(path,
                ITEMS.registerItem(path, p -> path.equals(ItemIds.GRIMOIRE) ? new GrimoireItem(p, spec) : new WandItem(p, spec), new Item.Properties().stacksTo(1))));
        ItemIds.RUNES.forEach((path, piece) -> RUNES.put(path,
                ITEMS.registerItem(path, p -> new RuneItem(p, piece), new Item.Properties().stacksTo(16))));
        for (String path : ItemIds.PARTS) {
            PARTS.put(path, switch (path) {
                case "incomplete_rune" -> ITEMS.registerItem(path, com.simibubi.create.content.processing.sequenced.SequencedAssemblyItem::new,
                        new Item.Properties().stacksTo(16));
                case "spell_card" -> ITEMS.registerItem(path, SpellCardItem::new, new Item.Properties().stacksTo(16));
                default -> ITEMS.registerSimpleItem(path, new Item.Properties().stacksTo(16));
            });
        }
    }

    private ModContent() {
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        RECIPE_SERIALIZERS.register(modBus);
        modBus.addListener(ModContent::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(MANUAL.get());
            event.accept(DUMMY.get());
        }
        if (event.getTabKey() == CreativeModeTabs.COMBAT) WANDS.values().forEach(event::accept);
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            RUNES.values().forEach(event::accept);
            PARTS.forEach((path, item) -> {
                if (!ItemIds.TRANSITIONAL.contains(path)) event.accept(item);
            });
        }
    }
}
