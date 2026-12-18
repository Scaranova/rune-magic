package com.runemagic.client.vfx;

import com.runemagic.client.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The white flash of massive casts (docs/VFX.md section 10): at most 0.2 alpha for 3 ticks, spaced by the screen flashes' shared
 * timer. The shake is {@link CameraShake}.
 */
public final class FxCamera {

    private static final int FLASH_TICKS = 3;

    private static int flashAge = FLASH_TICKS;

    private FxCamera() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        CameraShake.register();
        NeoForge.EVENT_BUS.addListener(FxCamera::overlay);
    }

    private static void tick() {
        if (flashAge < FLASH_TICKS) flashAge++;
    }

    /** Shakes the view by up to {@code degrees}; callers with an {@link FxSource} use {@link CameraShake} itself. */
    static void shake(double degrees) {
        CameraShake.atLeast(degrees);
    }

    static void flash() {
        if (!ClientConfig.FLASHES.get() || !com.runemagic.client.post.ScreenFx.takeFlash()) return;
        flashAge = 0;
    }

    private static void overlay(RenderGuiEvent.Post e) {
        if (flashAge >= FLASH_TICKS) return;
        float t = (flashAge + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / FLASH_TICKS;
        float a = 0.2f * (1 - Math.min(1, t));
        if (a <= 0) return;
        GuiGraphics g = e.getGuiGraphics();
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        int edge = ((int) (a * 255) << 24) | 0xFFF6E8;
        int middle = ((int) (a * 0.35f * 255) << 24) | 0xFFF6E8;
        // brighter at the edges than in the middle: a vignette, not a white-out
        g.fillGradient(0, 0, w, h / 2, edge, middle);
        g.fillGradient(0, h / 2, w, h, middle, edge);
    }
}
