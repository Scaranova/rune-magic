package com.runemagic;

import com.runemagic.engine.PieceDef;
import com.runemagic.engine.RuneRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;

/** A rune: one grid piece, placed into a wand through the grid screen. */
public class RuneItem extends Item {

    private final String pieceId;

    public RuneItem(Properties props, String pieceId) {
        super(props);
        this.pieceId = pieceId;
    }

    public String pieceId() {
        return pieceId;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        RuneRegistry reg = RuneData.client();
        PieceDef def = reg == null ? null : reg.piece(pieceId);
        if (def == null) return;
        String role = def.kind() == PieceDef.Kind.RUNE ? def.family().name().toLowerCase(Locale.ROOT)
                : def.kind().name().toLowerCase(Locale.ROOT);
        lines.add(Component.translatable("tooltip.runemagic.role", Component.translatable("tooltip.runemagic.kind." + role),
                fmt(def.stress())).withStyle(ChatFormatting.GRAY));
        String key = "tooltip.runemagic." + pieceId.substring(pieceId.indexOf(':') + 1);
        lines.add(Component.translatable(key + ".desc").withStyle(ChatFormatting.WHITE));
        if (!flag.hasShiftDown()) {
            lines.add(Component.translatable("tooltip.runemagic.shift").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        if (def.readsDirection()) {
            lines.add(Component.translatable(key + ".cw").withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable(key + ".ccw").withStyle(ChatFormatting.AQUA));
        }
        lines.add(Component.translatable("tooltip.runemagic.meshing").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.runemagic.speed_force").withStyle(ChatFormatting.GRAY));
    }

    static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }
}
