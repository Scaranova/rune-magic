package com.runemagic;

import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Grid;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.WandSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A spell card. Blank: sneak + use with a wand in the other hand writes the wand's grid onto one card. Written: a
 * Create Deployer holding it casts the spell with honey from an adjacent tank. Copies: crafting (written + blanks).
 */
public class SpellCardItem extends Item {

    /** Tooltips are rebuilt every frame: each stack's spell is compiled once, and again if its card or the rune data changes. */
    private final Map<ItemStack, Compiled> tooltips = Collections.synchronizedMap(new WeakHashMap<>());

    private record Compiled(SpellCard card, RuneRegistry reg, CompileResult result) {
    }

    public SpellCardItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack card = player.getItemInHand(hand);
        SpellCard written = card.get(ModContent.SPELL_CARD.get());
        if (DeployerCasting.isDeployer(player)) {
            if (level.isClientSide || written == null) return InteractionResultHolder.pass(card);
            return DeployerCasting.castCard(player, written) ? InteractionResultHolder.consume(card) : InteractionResultHolder.fail(card);
        }
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (written == null && player.isShiftKeyDown() && other.getItem() instanceof WandItem wand) {
            if (!level.isClientSide) write(player, card, other, wand);
            return InteractionResultHolder.sidedSuccess(card, level.isClientSide);
        }
        if (!level.isClientSide) {
            message(player, written == null ? "Sneak + use with a wand in the other hand to write its spell"
                    : "Load this card into a Deployer to cast it", ChatFormatting.GRAY);
        }
        return InteractionResultHolder.pass(card);
    }

    static void write(Player player, ItemStack cards, ItemStack wandStack, WandItem wand) {
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(wand.specId());
        if (spec == null) return;
        Grid grid = WandItem.grid(wandStack, spec);
        CompileResult result = new SpellCompiler(reg).compile(grid, spec);
        if (!result.ok()) {
            message(player, result.errors().get(0).message(), ChatFormatting.RED);
            return;
        }
        ItemStack card = cards.split(1);
        card.set(ModContent.SPELL_CARD.get(), new SpellCard(wand.specId(), WandGrid.of(grid)));
        if (!player.getInventory().add(card)) player.drop(card, false);
        message(player, "Spell written (stress " + result.stress() + ", " + result.manaCost() + " "
                + reg.rules().manaUnit() + " per cast)", ChatFormatting.GOLD);
    }

    private static void message(Player player, String text, ChatFormatting style) {
        player.displayClientMessage(Component.literal(text).withStyle(style), true);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(ModContent.SPELL_CARD.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        SpellCard card = stack.get(ModContent.SPELL_CARD.get());
        if (card == null) {
            lines.add(Component.literal("Blank. Sneak + use with a wand in the other hand: write its spell").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        int runes = (int) card.grid().cells().stream().filter(c -> !c.isEmpty()).count();
        RuneRegistry reg = RuneData.client();
        WandSpec spec = reg == null ? null : reg.wand(card.wand());
        String from = spec == null ? card.wand() : spec.width() + "x" + spec.height() + ", " + RuneItem.fmt(spec.rpm()) + " RPM";
        lines.add(Component.literal(runes + " pieces, written from a " + from + " wand").withStyle(ChatFormatting.GRAY));
        if (spec != null && card.grid().width() == spec.width() && card.grid().height() == spec.height()) {
            Compiled cached = tooltips.get(stack);
            if (cached == null || cached.reg() != reg || !cached.card().equals(card)) {
                cached = new Compiled(card, reg, new SpellCompiler(reg).compile(card.grid().toGrid(), spec));
                tooltips.put(stack, cached);
            }
            CompileResult result = cached.result();
            if (result.ok()) {
                lines.add(Component.literal("Stress " + result.stress() + ", " + result.manaCost() + " " + reg.rules().manaUnit()
                        + " " + reg.rules().manaLabel() + " per cast").withStyle(ChatFormatting.GOLD));
            }
        }
        lines.add(Component.literal("A blueprint: its runes stay in the wand, honey is paid on every cast").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.literal("Deployer: casts with honey from an adjacent tank").withStyle(ChatFormatting.DARK_GRAY));
    }
}
