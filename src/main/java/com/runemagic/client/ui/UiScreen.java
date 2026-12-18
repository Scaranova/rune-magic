package com.runemagic.client.ui;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A screen in the mod's own look. It lays out for at least {@link #MIN_W} x {@link #MIN_H} pixels: in a smaller window
 * everything is drawn smaller, so {@code width}, {@code height} and every coordinate below are in that layout.
 */
public abstract class UiScreen extends Screen {

    private static final int MIN_W = 424, MIN_H = 236;

    /** Window pixels per layout pixel, 1 unless the window is very small. */
    protected float ui = 1;
    private final long opened = Util.getMillis();

    protected UiScreen(Component title) {
        super(title);
    }

    @Override
    protected final void init() {
        int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
        ui = Math.min(1, Math.min(w / (float) MIN_W, h / (float) MIN_H));
        // in a small window, still a whole number of real pixels to one of ours
        double gs = minecraft.getWindow().getGuiScale();
        if (ui < 1 && ui * gs >= 1) ui = (float) (Math.floor(ui * gs + 1e-4) / gs);
        width = (int) Math.ceil(w / ui);
        height = (int) Math.ceil(h / ui);
        layout();
    }

    protected abstract void layout();

    /** Frames and everything under the widgets. */
    protected abstract void paint(GuiGraphics g, int mx, int my, float partial);

    /** Everything over the widgets: notes, the rune in hand. */
    protected void over(GuiGraphics g, int mx, int my, float partial) {
    }

    @Override
    public final void render(GuiGraphics g, int mx, int my, float partial) {
        int x = (int) (mx / ui), y = (int) (my / ui);
        g.pose().pushPose();
        g.pose().scale(ui, ui, 1);
        super.render(g, x, y, partial);
        over(g, x, y, partial);
        g.pose().popPose();
    }

    @Override
    public final void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        double t = Ui.time();
        g.fill(0, 0, width, height, 0xB0140D0A);
        // the works behind the plates, and sparks rising off them
        bigCog(g, 2, height - 8, t * 0.5);
        bigCog(g, 88, height + 22, -t * 0.5 + 0.5);
        bigCog(g, width - 10, 18, -t * 0.5);
        bigCog(g, width - 96, -12, t * 0.5 + 0.5);
        for (int i = 0; i < 18; i++) {
            double life = (t * (0.035 + 0.02 * (i % 5)) + i * 0.377) % 1;
            int x = (int) (width * ((i * 0.6180339) % 1) + 6 * Math.sin(t * 0.5 + i)), y = (int) (height * (1.05 - 1.1 * life)), s = 1 + i % 2;
            g.fill(x, y, x + s, y + s, life < 0.4 ? 0xFFFFD36B : life < 0.7 ? 0xD0E8873A : 0x909A4A22);
        }
        double in = Math.min(1, (Util.getMillis() - opened) / 220.0), out = 1 - (1 - in) * (1 - in) * (1 - in);
        g.pose().pushPose();
        g.pose().translate(0, (int) Math.round(14 * (1 - out)), 0);
        paint(g, mx, my, partial);
        g.pose().popPose();
    }

    private static void bigCog(GuiGraphics g, int cx, int cy, double teeth) {
        Ui.frame(g, "bigcog", cx - 48, cy - 48, 96, 96, (int) Math.floor(teeth * 6), 6, 0xFF4A3524);
    }

    /** Clips to a box given in layout pixels. */
    protected void clip(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.enableScissor(Math.round(x0 * ui), Math.round(y0 * ui), Math.round(x1 * ui), Math.round(y1 * ui));
    }

    // ---- the mouse, in layout pixels ----

    protected boolean click(double mx, double my, int button) {
        return false;
    }

    protected boolean release(double mx, double my, int button) {
        return false;
    }

    protected boolean scroll(double mx, double my, double by) {
        return false;
    }

    @Override
    public final boolean mouseClicked(double mx, double my, int button) {
        return click(mx / ui, my / ui, button) || super.mouseClicked(mx / ui, my / ui, button);
    }

    @Override
    public final boolean mouseReleased(double mx, double my, int button) {
        return release(mx / ui, my / ui, button) || super.mouseReleased(mx / ui, my / ui, button);
    }

    @Override
    public final boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return super.mouseDragged(mx / ui, my / ui, button, dx / ui, dy / ui);
    }

    @Override
    public final boolean mouseScrolled(double mx, double my, double dx, double dy) {
        return scroll(mx / ui, my / ui, dy) || super.mouseScrolled(mx / ui, my / ui, dx, dy);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A thin scroll bar; nothing when all fits. */
    protected static void scrollBar(GuiGraphics g, int x, int y, int h, double at, double content) {
        if (content <= h) return;
        g.fill(x, y, x + 4, y + h, 0xFF140E0B);
        int size = (int) Math.max(12, h * h / content), top = y + (int) Math.round((h - size) * at / (content - h));
        g.fill(x, top, x + 4, top + size, 0xFF6B4420);
        g.fill(x, top, x + 3, top + size - 1, 0xFFD9A447);
        g.fill(x, top, x + 3, top + 1, 0xFFFFE39A);
    }
}
