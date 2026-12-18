package com.runemagic.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.runemagic.ItemIds;
import com.runemagic.engine.Cell;
import com.runemagic.engine.Grid;
import com.runemagic.engine.PieceDef;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.WandSpec;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The look every screen of the mod shares: brass frames, planks, sockets and cogs as pixel art, one texel per interface
 * pixel (tools/art/ui/GenUi.java), in the game's own lettering. Everything lands on whole pixels and nothing is
 * scaled, turned or blurred: what turns does so in drawn steps.
 */
public final class Ui {

    public static final int GOLD = 0xFFF0C56A, CREAM = 0xFFF4E8D0, SAND = 0xFFB9A88E, DIM = 0xFF7C7068, RED = 0xFFFF7461,
            GREEN = 0xFF7FDE9A, HONEY = 0xFFF5B83D, SYNERGY = 0xFF6FE8D2, CW = 0xFF7FDE9A, CCW = 0xFFFFA45C;

    private static final Map<String, ResourceLocation> TEX = new HashMap<>();

    private Ui() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, path);
    }

    static ResourceLocation tex(String name) {
        return TEX.computeIfAbsent(name, n -> id("textures/gui/ui/" + n + ".png"));
    }

    /** Seconds since the game started, for slow ornaments. */
    public static double time() {
        return Util.getMillis() / 1000.0;
    }

    // ---- lettering ----

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    public static MutableComponent title(Component c) {
        return Component.empty().append(c);
    }

    public static MutableComponent title(String s) {
        return title(Component.literal(s));
    }

    public static MutableComponent body(Component c) {
        return Component.empty().append(c);
    }

    public static MutableComponent body(String s) {
        return body(Component.literal(s));
    }

    public static MutableComponent tr(String key, Object... args) {
        return body(Component.translatable(key, args));
    }

    public static int width(Component c) {
        return font().width(c);
    }

    public static void text(GuiGraphics g, Component c, float x, float y, int argb) {
        g.drawString(font(), c.getVisualOrderText(), Math.round(x), Math.round(y), argb, true);
    }

    /** Dark letters cut into brass. */
    public static void engraved(GuiGraphics g, Component c, float cx, float y, int argb) {
        Component t = c.copy().withStyle(net.minecraft.ChatFormatting.BOLD);
        int x = Math.round(cx - width(t) / 2f), top = Math.round(y);
        g.drawString(font(), t.getVisualOrderText(), x + 1, top + 1, 0xFFFFE39A, false);
        g.drawString(font(), t.getVisualOrderText(), x, top, argb, false);
    }

    public static void centered(GuiGraphics g, Component c, float x, float y, int argb) {
        text(g, c, x - width(c) / 2f, y, argb);
    }

    public static void right(GuiGraphics g, Component c, float x, float y, int argb) {
        text(g, c, x - width(c), y, argb);
    }

    /** Text at two or more times its size, so its pixels stay square. */
    public static void large(GuiGraphics g, Component c, float cx, float y, int times, int argb) {
        g.pose().pushPose();
        g.pose().translate(Math.round(cx - width(c) * times / 2f), Math.round(y), 0);
        g.pose().scale(times, times, 1);
        text(g, c, 0, 0, argb);
        g.pose().popPose();
    }

    /** Cut with dots to fit a width. */
    public static void fitted(GuiGraphics g, String s, float x, float y, int max, int argb) {
        if (font().width(s) > max) s = font().plainSubstrByWidth(s, max - font().width("...")).stripTrailing() + "...";
        text(g, Component.literal(s), x, y, argb);
    }

    /** Wrapped lines, 9 px apart; returns the height used. */
    public static int wrapped(GuiGraphics g, Component c, int x, int y, int max, int argb) {
        int h = 0;
        for (FormattedCharSequence line : font().split(c, max)) {
            if (g != null) g.drawString(font(), line, x, y + h, argb, true);
            h += 9;
        }
        return h;
    }

    // ---- shapes ----

    public static int alpha(int argb, double a) {
        return (int) Math.round((argb >>> 24) * Math.max(0, Math.min(1, a))) << 24 | argb & 0xFFFFFF;
    }

    private static void begin() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
    }

    private static void end() {
        RenderSystem.enableCull();
    }

    private static void vertices(BufferBuilder b, Matrix4f m, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int c) {
        b.addVertex(m, x0, y0, 0).setUv(u0, v0).setColor(c);
        b.addVertex(m, x0, y1, 0).setUv(u0, v1).setColor(c);
        b.addVertex(m, x1, y1, 0).setUv(u1, v1).setColor(c);
        b.addVertex(m, x1, y0, 0).setUv(u1, v0).setColor(c);
    }

    private static BufferBuilder textured(GuiGraphics g, String name) {
        return textured(g, tex(name));
    }

    private static BufferBuilder textured(GuiGraphics g, ResourceLocation texture) {
        g.flush();
        begin();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texture);
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    public static void image(GuiGraphics g, String name, float x, float y, int w, int h, int argb) {
        frame(g, name, x, y, w, h, 0, 1, argb);
    }

    /** One of {@code frames} pictures stacked in a texture. */
    public static void frame(GuiGraphics g, String name, float x, float y, int w, int h, int frame, int frames, int argb) {
        int px = Math.round(x), py = Math.round(y);
        float v = Math.floorMod(frame, frames) / (float) frames;
        BufferBuilder b = textured(g, name);
        vertices(b, g.pose().last().pose(), px, py, px + w, py + h, 0, v, 1, v + 1f / frames, argb);
        BufferUploader.drawWithShader(b.buildOrThrow());
        end();
    }

    /** A plate of any size: the corners once, the edges and the middle repeated, never stretched. */
    public static void plate(GuiGraphics g, String name, int tw, int th, int cw, int ch, float fx, float fy, int w, int h, int argb) {
        int x = Math.round(fx), y = Math.round(fy);
        int[][] across = strips(w, tw, Math.min(cw, w / 2)), down = strips(h, th, Math.min(ch, h / 2));
        BufferBuilder b = textured(g, name);
        Matrix4f m = g.pose().last().pose();
        for (int[] d : down) {
            for (int[] a : across) {
                vertices(b, m, x + a[0], y + d[0], x + a[0] + a[2], y + d[0] + d[2], a[1] / (float) tw, d[1] / (float) th,
                        (a[1] + a[2]) / (float) tw, (d[1] + d[2]) / (float) th, argb);
            }
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        end();
    }

    /** Along one side: {place, texel, length} of each piece. */
    private static int[][] strips(int size, int tex, int corner) {
        List<int[]> out = new java.util.ArrayList<>();
        out.add(new int[]{0, 0, corner});
        int middle = tex - 2 * corner;
        for (int at = corner; at < size - corner; at += middle) out.add(new int[]{at, corner, Math.min(middle, size - corner - at)});
        out.add(new int[]{size - corner, tex - corner, corner});
        return out.toArray(new int[0][]);
    }

    /** A brass frame around planks, or around dark slate where there is much to read. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h, boolean slate) {
        plate(g, slate ? "panel_slate" : "panel", 52, 52, 10, 10, x, y, w, h, -1);
    }

    /** The name plate over a screen. */
    public static void plaque(GuiGraphics g, float x, float y, int w) {
        plate(g, "plaque", 40, 22, 10, 11, x, y, w, 22, -1);
    }

    /** A filled box without its four corner pixels. */
    public static void round(GuiGraphics g, float fx, float fy, int w, int h, int argb) {
        int x = Math.round(fx), y = Math.round(fy);
        if (w < 3 || h < 3) {
            g.fill(x, y, x + w, y + h, argb);
            return;
        }
        g.fill(x + 1, y, x + w - 1, y + 1, argb);
        g.fill(x, y + 1, x + w, y + h - 1, argb);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, argb);
    }

    /** The edge of {@link #round}. */
    public static void outline(GuiGraphics g, float fx, float fy, int w, int h, int argb) {
        int x = Math.round(fx), y = Math.round(fy);
        g.fill(x + 1, y, x + w - 1, y + 1, argb);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, argb);
        g.fill(x, y + 1, x + 1, y + h - 1, argb);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    /** Light in three square steps. */
    public static void glow(GuiGraphics g, float cx, float cy, int size, int argb) {
        for (int k = 3; k >= 1; k--) {
            int s = size * k / 3 / 2 * 2;
            round(g, Math.round(cx) - s / 2, Math.round(cy) - s / 2, s, s, alpha(argb, 0.3));
        }
    }

    /** A heading and its rule. */
    public static void heading(GuiGraphics g, Component c, float x, float y, int w, int argb) {
        text(g, c, x, y, argb);
        int from = width(c) + 3;
        rule(g, x + from, y + 4, w - from, argb);
    }

    /** A line that breaks up into dots. */
    public static void rule(GuiGraphics g, float fx, float fy, int w, int argb) {
        int x = Math.round(fx), y = Math.round(fy), c = alpha(argb, 0.55);
        int solid = Math.max(0, w * 2 / 3);
        g.fill(x, y, x + solid, y + 1, c);
        for (int at = solid + 1; at < w; at += 2 + (at - solid) / 6) g.fill(x + at, y, x + at + 1, y + 1, c);
    }

    /** A wash of colour in four steps, from the left. */
    public static void wash(GuiGraphics g, float fx, float fy, int w, int h, int argb) {
        int x = Math.round(fx), y = Math.round(fy);
        for (int i = 0; i < 4; i++) g.fill(x + w * i / 4, y, x + w * (i + 1) / 4, y + h, alpha(argb, 1 - i * 0.27));
    }

    /** Text running out of its box: its last lines sink into the dark in steps. */
    public static void sink(GuiGraphics g, int x, int y, int w, int h) {
        for (int i = 0; i < 4; i++) g.fill(x, y + h * i / 4, x + w, y + h * (i + 1) / 4, 0x262126 | (50 + 55 * i) << 24);
    }

    // ---- runes ----

    /** The colour a rune's sign glows in. */
    public static int color(PieceDef d) {
        if (d == null) return SAND;
        if (d.kind() != PieceDef.Kind.RUNE) return 0xFFE9D9B0;
        return switch (d.family()) {
            case ELEMENT -> switch (path(d.id())) {
                case "fire" -> 0xFFFF9A3C;
                case "frost" -> 0xFF8FDCFF;
                case "storm" -> 0xFFAFA4FF;
                case "earth" -> 0xFFD9B070;
                case "life" -> 0xFF8EE86A;
                case "void" -> 0xFFC77DFF;
                default -> 0xFFFFC9A0;
            };
            case SHAPE -> 0xFFFFDF8C;
            case MODIFIER -> 0xFFFFBBD6;
            case TRIGGER -> 0xFFFF7A66;
        };
    }

    public static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    /** A white 8 x 8 sign in a colour. */
    public static void icon(GuiGraphics g, String name, float cx, float cy, int argb) {
        image(g, "icon/" + name, cx - 4, cy - 4, 8, 8, argb);
    }

    private static String sprite(PieceDef d) {
        String item = d == null || !d.id().startsWith(ItemIds.MOD + ":") ? null : ItemIds.runeItemFor(d.id());
        return item == null ? "rune/blank_rune" : "rune/" + item;
    }

    /** The rim of a rune that works with the one in question, blinking slowly. */
    public static void partner(GuiGraphics g, int x, int y, boolean bright) {
        int c = !bright ? 0xFF2F7A6E : time() % 0.8 < 0.4 ? SYNERGY : 0xFF3FA896;
        image(g, "socket_rim", x, y, 18, 18, c);
        for (int[] o : new int[][]{{0, 0}, {15, 0}, {0, 15}, {15, 15}}) g.fill(x + o[0], y + o[1], x + o[0] + 3, y + o[1] + 3, c);
    }

    /** Which of a cog's four drawn steps shows after {@code teeth} teeth have passed. */
    public static int step(double teeth) {
        return (int) Math.floor((teeth - Math.floor(teeth)) * 4);
    }

    /** A rune as its 16 x 16 item sprite, its teeth moved on by some teeth. Runes other mods add show their first letter. */
    public static void rune(GuiGraphics g, PieceDef d, float cx, float cy, double teeth, boolean polished, float alpha) {
        int x = Math.round(cx) - 8, y = Math.round(cy) - 8;
        frame(g, sprite(d), x, y, 16, 16, step(teeth), 4, alpha(-1, alpha));
        if (sprite(d).endsWith("blank_rune") && d != null) text(g, Component.literal(d.name().substring(0, 1)), x + 5, y + 4, alpha(color(d), alpha));
        if (polished) polish(g, x, y, alpha);
    }

    /** The glint of the polished item, on its own clock: rest, then one sweep. */
    private static void polish(GuiGraphics g, int x, int y, float alpha) {
        int tick = (int) (time() * 20 % 58), f = tick < 50 ? 0 : tick - 49;
        BufferBuilder b = textured(g, id("textures/item/polished_overlay.png"));
        vertices(b, g.pose().last().pose(), x, y, x + 16, y + 16, 0, f / 9f, 1, (f + 1) / 9f, alpha(-1, alpha));
        BufferUploader.drawWithShader(b.buildOrThrow());
        end();
    }

    public static void core(GuiGraphics g, float cx, float cy, double teeth) {
        frame(g, "rune/core", Math.round(cx) - 8, Math.round(cy) - 8, 16, 16, step(teeth), 4, -1);
    }

    /** Only a rune's sign on its dark disc, 10 x 10, for small pictures and lines of text. */
    public static void sign(GuiGraphics g, PieceDef d, boolean core, float cx, float cy) {
        int x = Math.round(cx) - 5, y = Math.round(cy) - 5;
        BufferBuilder b = textured(g, core ? "rune/core" : sprite(d));
        vertices(b, g.pose().last().pose(), x, y, x + 10, y + 10, 2 / 16f, 2 / 64f, 12 / 16f, 12 / 64f, -1);
        BufferUploader.drawWithShader(b.buildOrThrow());
        end();
    }

    /** A small still picture of a wand and its runes; cells of 18 pixels hold whole runes, smaller ones their signs. */
    public static void wandPicture(GuiGraphics g, RuneRegistry reg, WandSpec spec, Grid grid, int x, int y, int cell) {
        for (int r = 0; r < grid.height(); r++) {
            for (int c = 0; c < grid.width(); c++) {
                Cell at = new Cell(r, c);
                if (!spec.isSlot(at)) continue;
                int px = x + c * cell, py = y + r * cell;
                String id = grid.get(at);
                boolean core = Grid.CORE_ID.equals(id);
                if (cell >= 18) {
                    image(g, "socket", px, py, 18, 18, -1);
                    if (core) core(g, px + 9, py + 9, 0);
                    else if (id != null) rune(g, reg.piece(id), px + 9, py + 9, 0, grid.isPolished(at), 1);
                } else {
                    int rim = core ? 0xFFD9A447 : id != null ? color(reg.piece(id)) : 0xFF5B4030;
                    g.fill(px, py, px + cell - 1, py + cell - 1, 0xFF18110D);
                    if (id != null) sign(g, reg.piece(id), core, px + cell / 2, py + cell / 2);
                    outline(g, px, py, cell - 1, cell - 1, rim);
                }
            }
        }
    }

    // ---- gauges and sounds ----

    /** A tank filled to a fraction, marked every eight pixels; what the next cast takes blinks. */
    public static void tube(GuiGraphics g, int x, int y, int w, int h, double filled, double taken, int argb) {
        g.fill(x, y, x + w, y + h, 0xFF23160C);
        g.fill(x + 1, y + h, x + w, y + h + 1, 0xFF8A5E2A);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF120C0A);
        int full = (int) Math.round((w - 2) * Math.max(0, Math.min(1, filled)));
        int cut = (int) Math.round((w - 2) * Math.max(0, Math.min(Math.min(1, filled), taken)));
        int end = x + 1 + full;
        g.fill(x + 1, y + 1, end, y + h - 1, argb);
        if (cut > 0) g.fill(end - cut, y + 1, end, y + h - 1, time() % 1 < 0.5 ? 0xFFFFF0B8 : 0xFFE8873A);
        if (full > 0) {
            g.fill(x + 1, y + 1, end, y + 2, 0x60FFFFFF);
            g.fill(x + 1, y + h - 2, end, y + h - 1, 0x40000000);
        }
        for (int at = x + 8; at < x + w - 1; at += 8) g.fill(at, y + h - 3, at + 1, y + h - 1, 0x70000000);
    }

    public static void sound(SoundEvent s, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    /** A framed note: a coloured title over lines of text, kept inside the screen. */
    public static void tooltip(GuiGraphics g, Component name, int color, List<Component> lines, double mx, double my, int sw, int sh) {
        tooltip(g, name, color, lines, List.of(), mx, my, sw, sh);
    }

    /** With the signs of the runes that work with this one in a last row. */
    public static void tooltip(GuiGraphics g, Component name, int color, List<Component> lines, List<PieceDef> partners, double mx, double my, int sw, int sh) {
        MutableComponent t = title(name);
        int w = width(t);
        for (Component l : lines) w = Math.max(w, Math.min(180, width(l)));
        int h = 12;
        for (Component l : lines) h += wrapped(null, l, 0, 0, w, 0);
        if (!lines.isEmpty()) h += 3;
        Component with = tr("screen.runemagic.ui.works_with");
        if (!partners.isEmpty()) {
            w = Math.max(w, Math.max(width(with), partners.size() * 12));
            h += 24;
        }
        int x = (int) mx + 12, y = (int) my - 8;
        if (x + w + 8 > sw) x = (int) Math.max(8, mx - w - 14);
        y = Math.max(8, Math.min(y, sh - h - 8));
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        plate(g, "tip", 24, 24, 4, 4, x - 7, y - 7, w + 14, h + 12, -1);
        text(g, t, x, y, color);
        if (!lines.isEmpty()) rule(g, x, y + 10, w, color);
        int ly = y + 14;
        for (Component l : lines) ly += wrapped(g, l, x, ly, w, CREAM);
        if (!partners.isEmpty()) {
            text(g, with, x, ly + 3, SYNERGY);
            for (int i = 0; i < partners.size(); i++) sign(g, partners.get(i), false, x + 5 + 12 * i, ly + 18);
        }
        g.pose().popPose();
    }
}
