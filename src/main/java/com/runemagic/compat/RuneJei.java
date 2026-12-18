package com.runemagic.compat;

import com.runemagic.ItemIds;
import com.runemagic.ModContent;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** JEI info pages. JEI finds this class by its annotation; without JEI it is never loaded. */
@JeiPlugin
public class RuneJei implements IModPlugin {

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "info");
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        ModContent.RUNES.forEach((path, item) -> {
            String piece = ItemIds.RUNES.get(path);
            String key = "tooltip.runemagic." + piece.substring(piece.indexOf(':') + 1);
            boolean element = java.util.List.of("fire", "frost", "storm", "earth", "life", "void", "escapement")
                    .contains(piece.substring(piece.indexOf(':') + 1));
            Component text = Component.translatable(key + ".desc");
            if (element) {
                text = Component.empty().append(text).append("\n").append(Component.translatable(key + ".cw"))
                        .append("\n").append(Component.translatable(key + ".ccw"));
            }
            registration.addItemStackInfo(new ItemStack(item.get()), text,
                    Component.translatable("tooltip.runemagic.speed_force"));
        });
        ModContent.WANDS.values().forEach(item -> registration.addItemStackInfo(new ItemStack(item.get()),
                Component.translatable("jei.runemagic.wand")));
    }
}
