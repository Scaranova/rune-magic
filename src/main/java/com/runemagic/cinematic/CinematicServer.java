package com.runemagic.cinematic;

import com.runemagic.Config;
import com.runemagic.Net;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.SpellRules;
import com.runemagic.engine.WandSpec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Server half of spell cinematics: decides whether a finished cast gets one and tells the caster's client.
 * Fire and forget: nothing here feeds back into the spell, and the server never waits for the camera.
 */
public final class CinematicServer {

    private static final int MAX_POINTS = 16;
    private static final double AIM_RANGE = 24;
    /** Longest a cinematic runs on the client from the release (crane, longest impact shot, wide, return), with slack. */
    static final int CINEMATIC_TICKS = 140;
    /** Server tick at which each player last dealt damage to, or took damage from, another player. */
    private static final Map<UUID, Integer> lastPlayerDamage = new HashMap<>();
    /** Server tick until which each player may be watching a cinematic (or holding a charge for one). */
    private static final Map<UUID, Integer> watchingUntil = new HashMap<>();
    /** Tests only: when set, payloads go here instead of over the network. */
    public static BiConsumer<ServerPlayer, CustomPacketPayload> sink;

    private CinematicServer() {
    }

    public static void onDamage(LivingDamageEvent.Post event) {
        // the original damage: a hit that absorption ate whole is still a fight
        if (event.getEntity() instanceof ServerPlayer victim && event.getOriginalDamage() > 0
                && event.getSource().getEntity() instanceof Player attacker) tag(attacker, victim);
    }

    /**
     * Tags both players as fighting: any harmful application, damage or not (roots, silences, absorbed hits). One of
     * them watching a cinematic (an Artillery Strike's shells land after it began) is sent back to their own view,
     * once, unless the server allows cinematics while tagged.
     */
    public static void tag(Player attacker, Player victim) {
        if (attacker == victim || !(victim instanceof ServerPlayer v)) return;
        int now = v.server.getTickCount();
        lastPlayerDamage.put(victim.getUUID(), now);
        lastPlayerDamage.put(attacker.getUUID(), now);
        if (Config.CINEMATICS_WHILE_PVP_TAGGED.get()) return;
        stopIfWatching(v, now);
        if (attacker instanceof ServerPlayer a && !(a instanceof FakePlayer)) stopIfWatching(a, now);
    }

    private static void stopIfWatching(ServerPlayer p, int now) {
        Integer until = watchingUntil.remove(p.getUUID());
        if (until != null && until >= now) send(p, Net.CinematicStop.INSTANCE);
    }

    /** {@code player}'s client was sent a cinematic (or a charge for one) that may run {@code ticks} from now. */
    public static void watching(ServerPlayer player, int ticks) {
        int until = player.server.getTickCount() + ticks;
        watchingUntil.merge(player.getUUID(), until, Math::max);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        lastPlayerDamage.clear();
        watchingUntil.clear();
    }

    /**
     * @param keyMoments where the cast hit or fired a trigger, in order; may be empty
     * @param flagged    the spell's template or card asks for a cinematic regardless of its stress
     */
    public static void afterCast(ServerPlayer caster, SpellRules rules, WandSpec wand, CompileResult result, List<Vec3> keyMoments,
                                 boolean flagged) {
        if (!rules.wantsCinematic(result.stress(), result.capacity(), wand.brassClass(), flagged)) return;
        if (!Config.CINEMATICS_WHILE_PVP_TAGGED.get() && isTagged(caster)) return;
        Vec3 eye = caster.getEyePosition();
        Vec3 aim = caster.level().clip(new ClipContext(eye, eye.add(caster.getLookAngle().scale(AIM_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getLocation();
        if (wand.traits().delivery().equals("imbue")) {
            // the blow is struck by hand, later and close: frame the ground just ahead, not the end of the look
            Vec3 look = caster.getLookAngle().multiply(1, 0, 1);
            if (look.lengthSqr() > 1e-6) aim = caster.position().add(look.normalize().scale(3)).add(0, 1, 0);
        }
        List<Vec3> points = List.copyOf(keyMoments.subList(0, Math.min(MAX_POINTS, keyMoments.size())));
        if (send(caster, new Net.Cinematic(aim, points))) watching(caster, CINEMATIC_TICKS);
    }

    /**
     * A hold for a cast that will get a cinematic began. Same rules as {@link #afterCast}; the client's camera waits
     * for the release, and a hold that ends without a cast simply sends nothing more.
     */
    public static void charge(ServerPlayer caster, SpellRules rules, WandSpec wand, CompileResult result, int chargeTicks,
                              boolean flagged) {
        if (!rules.wantsCinematic(result.stress(), result.capacity(), wand.brassClass(), flagged)) return;
        if (!Config.CINEMATICS_WHILE_PVP_TAGGED.get() && isTagged(caster)) return;
        if (send(caster, new Net.CinematicCharge(chargeTicks))) watching(caster, chargeTicks + 20);
    }

    /** Sends to a client with the mod; false when it could not (a vanilla client, a test player without a sink). */
    private static boolean send(ServerPlayer p, CustomPacketPayload payload) {
        if (sink != null) {
            sink.accept(p, payload);
            return true;
        }
        if (p.connection == null || !p.connection.hasChannel(payload)) return false;
        PacketDistributor.sendToPlayer(p, payload);
        return true;
    }

    private static boolean isTagged(ServerPlayer player) {
        Integer at = lastPlayerDamage.get(player.getUUID());
        return at != null && player.server.getTickCount() - at < Config.CINEMATIC_PVP_TAG_SECONDS.get() * 20;
    }
}
