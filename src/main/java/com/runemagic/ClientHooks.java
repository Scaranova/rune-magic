package com.runemagic;

import com.runemagic.client.WandScreen;
import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.vfx.FxClient;
import com.runemagic.vfx.FxBundle;
import com.runemagic.vfx.FxImpact;
import com.runemagic.vfx.TrapFx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Client-only entry points; only ever called when the level is client side. */
public final class ClientHooks {

    private ClientHooks() {
    }

    public static void playCinematic(Vec3 aim, List<Vec3> keyMoments) {
        CinematicDirector.start(aim, keyMoments);
    }

    public static void chargeCinematic(int chargeTicks) {
        CinematicDirector.charge(chargeTicks);
    }

    public static void stopCinematic() {
        CinematicDirector.cancel();
    }

    public static void charge(com.runemagic.vfx.ChargeFx p) {
        com.runemagic.client.vfx.Charges.accept(p);
    }

    public static void fx(FxBundle b) {
        // whom the bundle affects is noted first: the cast's own filters must already know
        if (b.cast() != null) FxClient.newCast(b.cast().caster());
        for (FxImpact i : b.impacts()) FxClient.noteAffected(i);
        if (b.cast() != null) {
            com.runemagic.client.vfx.Charges.end(b.cast().caster());
            FxClient.fairness(b.cast().caster(), b.shake());
            FxClient.cast(b.cast(), b.shake());
        }
        for (FxImpact i : b.impacts()) {
            FxClient.fairness(i.caster(), b.shake());
            FxClient.impact(i);
        }
    }

    public static void trapFx(TrapFx t) {
        FxClient.trap(t);
    }

    /** An Artillery Strike barrage began: its flare, scatter circle and falling shells. */
    public static void barrage(com.runemagic.vfx.FxBarrage b) {
        com.runemagic.client.vfx.Spectacle.onStage(com.runemagic.client.vfx.FxStage.BARRAGE, b, b.centre());
        com.runemagic.client.vfx.BarrageFx.start(b);
    }

    /**
     * A Pillar's ground circle began: it fires {@code delayTicks} later. The circle, beam,
     * shockwave and trails are all {@code PillarFx}.
     */
    public static void pillar(com.runemagic.vfx.FxPillar p) {
        FxClient.fairness(p.caster(), p.shake());
        com.runemagic.client.vfx.PillarFx.start(p);
    }

    /** The tell of a spell cast from above: a glyph at its sky point, then its beam or shell. */
    public static void zenith(com.runemagic.vfx.FxZenith p) {
        com.runemagic.client.vfx.ZenithFx.start(p);
    }

    /** A gravity well opened: it turns and drags for its time, then closes or implodes. */
    public static void well(com.runemagic.vfx.FxWell p) {
        com.runemagic.client.vfx.WellFx.start(p);
    }

    /** A spell bounced off a block. */
    public static void bounce(com.runemagic.vfx.FxBounce p) {
        com.runemagic.client.vfx.BounceFx.start(p);
    }

    public static void openManual() {
        java.util.List<net.minecraft.network.chat.Component> pages = new java.util.ArrayList<>();
        for (int i = 1; i <= RuneManualItem.PAGES; i++) {
            pages.add(net.minecraft.network.chat.Component.translatable("manual.runemagic.page." + i));
        }
        Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.BookViewScreen(
                new net.minecraft.client.gui.screens.inventory.BookViewScreen.BookAccess(pages)));
    }

    public static void openWandScreen(InteractionHand hand) {
        Minecraft.getInstance().setScreen(new WandScreen(hand));
    }
}
