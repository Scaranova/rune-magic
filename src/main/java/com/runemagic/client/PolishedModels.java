package com.runemagic.client;

import com.runemagic.ItemIds;
import com.runemagic.ModContent;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Gives rune item models the {@code runemagic:polished} predicate their overrides switch on. */
@EventBusSubscriber(modid = ItemIds.MOD, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PolishedModels {

    private PolishedModels() {
    }

    @SubscribeEvent
    public static void onSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ModContent.RUNES.values().forEach(rune -> ItemProperties.register(rune.get(),
                ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "polished"),
                (stack, level, entity, seed) -> stack.has(ModContent.POLISHED.get()) ? 1f : 0f)));
    }
}
