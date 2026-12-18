package com.runemagic.client.vfx;

import com.runemagic.client.post.ScreenFx;
import com.runemagic.vfx.ChargeFx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Charges under way near this client, by caster entity id, from the server's charge packets (orders 95 and 96): one
 * {@link ChargeShow} each, from the start of the hold until the cast, the fizzle, or the charge being lost sight of.
 */
public final class Charges {

    /** Charges drawn in full at once, nearest first; the others keep their wand circle. */
    private static final int FULL = 6;
    /** Ticks a charge outlives its caster's hold, should the packet that ends it never come. */
    private static final int LOST = 40, LOST_DEPLOYER = 20;

    private static final Map<Integer, ChargeShow> ACTIVE = new HashMap<>();
    /** Casts and fizzles playing out their last ticks. */
    private static final List<ChargeShow> ENDING = new ArrayList<>();

    private Charges() {
    }

    static void register() {
        VfxRenderer.register((partial, frozen) -> {
            for (ChargeShow s : ENDING) s.frame(partial, frozen);
            for (ChargeShow s : ACTIVE.values()) s.frame(partial, frozen);
        });
        ChargeHand.register();
    }

    public static void accept(ChargeFx p) {
        if (Minecraft.getInstance().level == null) return;
        switch (p.phase()) {
            case ChargeFx.START -> {
                end(p.caster());
                ACTIVE.put(p.caster(), new ChargeShow(p));
            }
            case ChargeFx.READY -> ACTIVE.computeIfAbsent(p.caster(), k -> new ChargeShow(p)).ready();
            default -> finish(p.caster(), true);
        }
    }

    /** The cast happened. */
    public static void end(int caster) {
        finish(caster, false);
    }

    private static void finish(int caster, boolean fizzle) {
        ChargeShow s = ACTIVE.remove(caster);
        if (s == null) return;
        s.end(fizzle);
        ENDING.add(s);
        if (FxClient.isLocal(caster)) Spectacle.skyRelease();
    }

    /** The caster's charge, or null. */
    static ChargeShow of(int caster) {
        return ACTIVE.get(caster);
    }

    static ChargeShow own() {
        var me = Minecraft.getInstance().player;
        return me == null ? null : of(me.getId());
    }

    /** Debug (screenshots): the local charge in a line. */
    public static String debug() {
        ChargeShow s = own();
        return s == null ? "no charge" : String.format(java.util.Locale.ROOT, "tier %d, power %.2f, %d ticks, %s %s cw %b, flags %d, template %s, at %.2f, ready %b",
                s.tier, s.packet.power(), s.packet.ticks(), s.element, s.shape, s.cw, s.packet.flags(), s.packet.template(), s.progress(0), s.isReady());
    }

    static void clear() {
        ACTIVE.clear();
        ENDING.clear();
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        ENDING.removeIf(s -> !s.tick(false));
        if (ACTIVE.isEmpty()) return;
        for (Integer id : List.copyOf(ACTIVE.keySet())) {
            if (ACTIVE.get(id).idle >= (mc.level.getEntity(id) == null ? LOST_DEPLOYER : LOST)) finish(id, true);
        }
        List<ChargeShow> near = new ArrayList<>(ACTIVE.values());
        near.sort(Comparator.comparingDouble(ChargeShow::distance));
        for (int i = 0; i < near.size(); i++) {
            ChargeShow s = near.get(i);
            s.tick(i < FULL);
            screen(mc, s);
        }
    }

    /** The filters, the tremble of the view and the sky of a charge; a set piece's own come from {@link Spectacle}. */
    private static void screen(Minecraft mc, ChargeShow s) {
        Entity e = mc.level.getEntity(s.packet.caster());
        if (!(e instanceof Player player)) return;
        float p = (float) s.progress(0);
        if (!s.packet.template().isEmpty()) {
            Spectacle.onHold(player, s.packet.template(), p, s.age == 1);
        } else {
            int tier = s.tier == ChargePlan.MASSIVE ? 2 : Math.min(1, s.tier);
            ScreenFx.charge(p, s.tone.rgb(), FxClient.holdSource(player.getId(), tier));
            if (s.tier == ChargePlan.MASSIVE && FxClient.isLocal(player.getId())) {
                Spectacle.skyHold(player.position(), FxLook.path(s.packet.element()), p * 0.7f);
            }
        }
    }
}
