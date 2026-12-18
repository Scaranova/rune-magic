package com.runemagic.client.ui;

import com.runemagic.ItemIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The mod's item notes in any inventory: dark plates with a brass rim. */
public final class ItemNotes {

    private ItemNotes() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((RenderTooltipEvent.Color e) -> {
            if (!ours(e.getItemStack())) return;
            e.setBackgroundStart(0xF82B2622);
            e.setBackgroundEnd(0xF81A1310);
            e.setBorderStart(0xFFD9A447);
            e.setBorderEnd(0xFF6B4420);
        });
    }

    private static boolean ours(ItemStack s) {
        return !s.isEmpty() && ItemIds.MOD.equals(BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace());
    }
}
