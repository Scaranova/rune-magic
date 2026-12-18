package com.runemagic.client.post;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * The screen filters that need no shader (docs/VFX-PASS2.md section 9, slot O): plain quads under the HUD. They also
 * work with a shader pack.
 */
final class ScreenOverlay {

    private static final ResourceLocation SPEED = vfx("speed_line"), FROST = vfx("frost_rim"), CRACK = vfx("crack_web"), EMBER = vfx("ember");

    private ScreenOverlay() {
    }

    private static ResourceLocation vfx(String name) {
        return ResourceLocation.fromNamespaceAndPath("runemagic", "textures/vfx/" + name + ".png");
    }

    static void draw(GuiGraphics g, List<ScreenFx.Playing> playing, double time) {
        int w = g.guiWidth(), h = g.guiHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        for (ScreenFx.Playing p : playing) {
            float s = Math.min(1, p.now(time));
            if (s <= 0) continue;
            double age = time - p.start();
            switch (p.filter()) {
                case HIT_FLASH -> edges(g, w, h, p.rgb(), 0.08f * s, 0.5f);
                case SPEED_LINES -> speedLines(g, w, h, (int) (time / 2), s);
                case FROST_LENS -> {
                    g.setColor(1, 1, 1, 0.85f * s);
                    RenderSystem.enableBlend();
                    g.blit(FROST, 0, 0, w, h, 0, 0, 256, 256, 256, 256);
                    g.setColor(1, 1, 1, 1);
                    // breath fogging the lower rim
                    float breath = 0.16f * s * (float) (0.6 + 0.4 * Math.sin(time * 0.16));
                    g.fillGradient(0, h * 3 / 4, w, h, 0x00E8F4FF, alpha(0xE8F4FF, breath));
                }
                case HEAT_SHIMMER -> {
                    g.fillGradient(0, h * 2 / 3, w, h, 0x00FF7A1E, alpha(0xFF6A10, 0.16f * s));
                    embers(g, w, h, time, s);
                }
                case EDGE_CRACKS -> cracks(g, w, h, p.hashCode(), s);
                case CINEMA_FRAME -> {
                    int bar = (int) (h * 0.09 * Math.min(1, Math.min(age / 6, (p.ticks() - age) / 6)));
                    g.fill(0, 0, w, bar, 0xFF000000);
                    g.fill(0, h - bar, w, h, 0xFF000000);
                }
                default -> {
                }
            }
        }
        g.flush();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    private static int alpha(int rgb, float a) {
        return (int) (Math.max(0, Math.min(1, a)) * 255) << 24 | rgb & 0xFFFFFF;
    }

    /** A soft frame of light round the screen, {@code depth} of the way in. */
    private static void edges(GuiGraphics g, int w, int h, int rgb, float a, float depth) {
        int c = alpha(rgb, a), none = rgb & 0xFFFFFF, d = (int) (h * depth);
        g.fillGradient(0, 0, w, d, c, none);
        g.fillGradient(0, h - d, w, h, none, c);
    }

    /** Streaks rushing out from the aim point, in the caster's view the screen's centre; redrawn every two ticks. */
    private static void speedLines(GuiGraphics g, int w, int h, int step, float s) {
        double reach = Math.hypot(w, h) / 2;
        int n = 34;
        for (int i = 0; i < n; i++) {
            double a = (i + rnd(step, i)) / n * 360;
            double from = reach * (0.5 + 0.28 * rnd(step, i + 100));
            int length = (int) (reach * (0.25 + 0.4 * rnd(step, i + 200)));
            int wide = 2 + (int) (3 * rnd(step, i + 300));
            g.pose().pushPose();
            g.pose().translate(w / 2.0, h / 2.0, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees((float) a));
            g.setColor(1, 1, 1, s * (0.25f + 0.45f * (float) rnd(step, i + 400)));
            RenderSystem.enableBlend();
            g.blit(SPEED, -wide / 2, (int) from, wide, length, 0, 0, 8, 32, 8, 32);
            g.pose().popPose();
        }
        g.setColor(1, 1, 1, 1);
    }

    private static void embers(GuiGraphics g, int w, int h, double time, float s) {
        for (int i = 0; i < 18; i++) {
            double life = time / (40 + 30 * rnd(7, i)) + rnd(8, i), t = life - Math.floor(life);
            int round = (int) Math.floor(life);
            // along the two sides and the bottom, never over the middle of the view
            double side = rnd(round, i + 20), x = side < 0.5 ? side * 0.5 : 1 - (1 - side) * 0.5;
            x += 0.02 * Math.sin(time * 0.15 + i);
            int size = 2 + (int) (3 * rnd(round, i + 40));
            g.setColor(1, 0.65f - 0.25f * (float) t, 0.2f, s * (float) (1 - t) * 0.8f);
            RenderSystem.enableBlend();
            g.blit(EMBER, (int) (x * w), (int) (h * (1 - 0.75 * t)), size, size, 0, 8 * (int) (t * 4), 8, 8, 8, 32);
        }
        g.setColor(1, 1, 1, 1);
    }

    /** The screen's corners and sides crack from outside in, with dust behind. */
    private static void cracks(GuiGraphics g, int w, int h, int seed, float s) {
        int c = alpha(0x3A2A1A, 0.45f * s), none = 0x3A2A1A;
        g.fillGradient(0, 0, w, h / 5, c, none);
        g.fillGradient(0, h * 4 / 5, w, h, none, c);
        double[][] at = {{0, 0}, {1, 0}, {0, 1}, {1, 1}};
        g.setColor(1, 1, 1, 0.6f * s);
        for (int i = 0; i < at.length; i++) {
            int size = (int) (h * (0.3 + 0.12 * rnd(seed, i + 10)));
            g.pose().pushPose();
            g.pose().translate(at[i][0] * w, at[i][1] * h, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees((float) (360 * rnd(seed, i + 20))));
            RenderSystem.enableBlend();
            g.blit(CRACK, -size / 2, -size / 2, size, size, 0, 0, 32, 32, 32, 32);
            g.pose().popPose();
        }
        g.setColor(1, 1, 1, 1);
    }

    private static double rnd(int seed, int i) {
        long x = seed * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL;
        x ^= x >>> 31;
        x *= 0xBF58476D1CE4E5B9L;
        x ^= x >>> 29;
        return (x & 0xFFFFFF) / (double) 0x1000000;
    }
}
