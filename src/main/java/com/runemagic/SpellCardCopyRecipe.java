package com.runemagic;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** One written spell card + N blank cards: N copies, and the written card stays in the grid (like book cloning). */
public class SpellCardCopyRecipe extends CustomRecipe {

    public SpellCardCopyRecipe(CraftingBookCategory category) {
        super(category);
    }

    /** Index of the single written card, or -1 if the grid is not exactly one written card plus at least one blank. */
    private static int written(CraftingInput input) {
        int written = -1, blanks = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.isEmpty()) continue;
            if (!s.is(ModContent.PARTS.get("spell_card").get())) return -1;
            if (s.has(ModContent.SPELL_CARD.get())) {
                if (written >= 0) return -1;
                written = i;
            } else {
                blanks++;
            }
        }
        return blanks > 0 ? written : -1;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return written(input) >= 0;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        int w = written(input);
        if (w < 0) return ItemStack.EMPTY;
        int blanks = (int) java.util.stream.IntStream.range(0, input.size())
                .filter(i -> i != w && !input.getItem(i).isEmpty()).count();
        return input.getItem(w).copyWithCount(blanks);
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> out = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        int w = written(input);
        if (w >= 0) out.set(w, input.getItem(w).copyWithCount(1));
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModContent.SPELL_CARD_COPY.get();
    }
}
