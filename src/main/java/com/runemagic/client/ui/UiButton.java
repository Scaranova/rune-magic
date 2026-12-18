package com.runemagic.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.function.BooleanSupplier;

/** A brass button; with {@link #lit} it glows while that holds (Save with something to save, the open tab). */
public final class UiButton extends Button {

    private final String icon;
    private BooleanSupplier lit = () -> false, usable = () -> true;

    public UiButton(int x, int y, int w, int h, Component label, String icon, OnPress press) {
        super(x, y, w, h, label, press, DEFAULT_NARRATION);
        this.icon = icon;
    }

    public UiButton lit(BooleanSupplier when) {
        lit = when;
        return this;
    }

    public UiButton usable(BooleanSupplier when) {
        usable = when;
        active = when.getAsBoolean();
        return this;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        active = usable.getAsBoolean();
        boolean on = lit.getAsBoolean(), hot = active && isHoveredOrFocused();
        int x = getX(), y = getY();
        Ui.plate(g, on ? "button_lit" : !active ? "button_off" : hot ? "button_hover" : "button", 24, 20, 4, 9, x, y, width, height, -1);
        Component label = getMessage();
        int color = !active && !on ? Ui.DIM : hot ? 0xFFFFF0C4 : Ui.CREAM;
        int w = Ui.width(label), iw = icon == null ? 0 : 11, left = x + (width - w - iw) / 2, ty = y + (height - 8) / 2;
        if (icon != null) {
            if (!on) Ui.icon(g, icon, left + 5, ty + 5, 0xFF1A110C);
            Ui.icon(g, icon, left + 4, ty + 4, on ? 0xFF3A2208 : color);
        }
        if (on) g.drawString(net.minecraft.client.Minecraft.getInstance().font, label, left + iw, ty, 0xFF3A2208, false);
        else Ui.text(g, label, left + iw, ty, color);
        if (on && hot) Ui.outline(g, x + 1, y + 1, width - 2, height - 2, 0xFFFFFFFF);
    }

    @Override
    public void playDownSound(SoundManager sounds) {
        Ui.sound(SoundEvents.COPPER_HIT, 1.5f, 0.6f);
    }
}
