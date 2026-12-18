package com.runemagic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Create integration hooks: wands as honey tanks (Spout, Item Drain) and the polished-rune tooltip. */
public final class CreateCompat {

    private CreateCompat() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(CreateCompat::capabilities);
        NeoForge.EVENT_BUS.addListener(CreateCompat::tooltip);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        ModContent.WANDS.values().forEach(w -> event.registerItem(Capabilities.FluidHandler.ITEM,
                (stack, ctx) -> new WandFluidHandler(stack, w.get().specId()), w.get()));
    }

    private static void tooltip(ItemTooltipEvent event) {
        if (event.getItemStack().has(ModContent.POLISHED.get())) {
            event.getToolTip().add(1, Component.literal("Polished").withStyle(ChatFormatting.AQUA));
        }
    }
}
