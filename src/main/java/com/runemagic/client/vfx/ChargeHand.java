package com.runemagic.client.vfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.runemagic.client.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A charge on the caster's own body: the arm trembles near the end of a big one. Nothing here moves the aim,
 * and nothing is drawn on the screen: the circle at the wand alone shows the charge and the ready spell.
 */
public final class ChargeHand {

    private ChargeHand() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> {
            var me = Minecraft.getInstance().player;
            if (me != null && e.getHand() == me.getUsedItemHand()) shake(Charges.own(), e.getPoseStack(), 0.011f, e.getPartialTick());
        });
        NeoForge.EVENT_BUS.addListener((RenderPlayerEvent.Pre e) ->
                shake(Charges.of(e.getEntity().getId()), e.getPoseStack(), 0.014f, e.getPartialTick()));
    }

    private static void shake(ChargeShow s, PoseStack pose, float blocks, float partial) {
        if (s == null) return;
        double level = ChargePlan.tremble(s.tier, s.progress(partial), s.isReady()) * (s.soft ? 0.4 : 1)
                * ClientConfig.SCREEN_SHAKE.get() / 60.0;
        if (level <= 0) return;
        float t = s.age + partial, k = (float) (blocks * level);
        pose.translate(k * Mth.sin(t * 2.9f), k * Mth.sin(t * 3.7f + 1), k * 0.5f * Mth.sin(t * 2.3f + 2));
    }
}
