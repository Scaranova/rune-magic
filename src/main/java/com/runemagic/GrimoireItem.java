package com.runemagic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Optional;

/** A wand with {@link GrimoirePages#COUNT} pages, one spell on each; it casts the open one. */
public class GrimoireItem extends WandItem {

    public GrimoireItem(Properties props, String specId) {
        super(props, specId);
    }

    public static GrimoirePages pages(ItemStack stack) {
        return stack.getOrDefault(ModContent.PAGES.get(), GrimoirePages.NEW);
    }

    /** The grid on a page, open or not; null if nothing was ever written there. */
    public static WandGrid page(ItemStack stack, int i) {
        GrimoirePages p = pages(stack);
        return i == p.current() ? stack.get(ModContent.GRID.get()) : p.pages().get(i).grid().orElse(null);
    }

    /** Opens a page: the grid and its free-runes mark move together, so no page can pass its runes off as paid for. */
    public static void open(ItemStack stack, int page) {
        GrimoirePages p = pages(stack);
        if (page < 0 || page >= GrimoirePages.COUNT || page == p.current()) return;
        GrimoirePages.Page next = p.pages().get(page);
        GrimoirePages.Page closing = new GrimoirePages.Page(Optional.ofNullable(stack.get(ModContent.GRID.get())),
                stack.getOrDefault(ModContent.CREATIVE_RUNES.get(), false));
        stack.set(ModContent.PAGES.get(), p.turn(page, closing));
        stack.set(ModContent.GRID.get(), next.grid().orElse(null));
        stack.set(ModContent.CREATIVE_RUNES.get(), next.creative() ? true : null);
    }

    /** A player's request to turn to a page: only of the Grimoire really in that hand, and not while it is charging. */
    static void request(ServerPlayer player, InteractionHand hand, int page) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof GrimoireItem) || player.isUsingItem() || player.isSpectator()) return;
        if (page < 0 || page >= GrimoirePages.COUNT || page == pages(stack).current()) return;
        open(stack, page);
        player.containerMenu.broadcastChanges();
        player.serverLevel().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN,
                SoundSource.PLAYERS, 0.8f, 1);
    }

    /** Turning a page must not play the drawing animation of a new item. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack from, ItemStack to, boolean slotChanged) {
        return slotChanged || from.getItem() != to.getItem();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, ctx, lines, flag);
        lines.add(Component.translatable("tooltip.runemagic.grimoire", pages(stack).current() + 1, GrimoirePages.COUNT,
                Component.keybind("key.runemagic.grimoire")).withStyle(ChatFormatting.DARK_GRAY));
    }
}
