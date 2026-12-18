package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * An Artillery Strike barrage, sent once at cast to every player near its centre, enemies included (the flare is their
 * dodge window): the flare and scatter circle at {@code centre}, then one shell per landing point, falling to land
 * {@code impactTicks[i]} ticks after this packet. Each shell's impact then arrives as a usual {@link FxImpact}.
 *
 * @param caster   entity id of the caster
 * @param seed     the barrage's scatter seed
 * @param fallFrom height above each landing point that the shells fall from
 * @param shake    whether this recipient may feel the barrage's shake (as {@link FxBundle#shake()}: never a player the
 *                 caster could harm); set per recipient by {@link #send}
 */
public record FxBarrage(int caster, int seed, Vec3 centre, float radius, float fallFrom, List<Vec3> landings,
                        List<Integer> impactTicks, boolean shake) implements CustomPacketPayload {

    /** More shells than any barrage fires; a bigger packet is cut. */
    static final int MAX_SHELLS = 16;

    public static final Type<FxBarrage> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx_barrage"));
    public static final StreamCodec<FriendlyByteBuf, FxBarrage> CODEC = StreamCodec.ofMember(FxBarrage::write, FxBarrage::read);

    public FxBarrage {
        int n = Math.min(MAX_SHELLS, Math.min(landings.size(), impactTicks.size()));
        landings = List.copyOf(landings.subList(0, n));
        impactTicks = List.copyOf(impactTicks.subList(0, n));
    }

    @Override
    public Type<FxBarrage> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeInt(seed);
        buf.writeVec3(centre);
        buf.writeFloat(radius);
        buf.writeFloat(fallFrom);
        buf.writeVarInt(landings.size());
        for (int i = 0; i < landings.size(); i++) {
            buf.writeVec3(landings.get(i));
            buf.writeVarInt(Math.max(0, impactTicks.get(i)));
        }
        buf.writeBoolean(shake);
    }

    private static FxBarrage read(FriendlyByteBuf buf) {
        int caster = buf.readVarInt(), seed = buf.readInt();
        Vec3 centre = buf.readVec3();
        float radius = buf.readFloat(), fallFrom = buf.readFloat();
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_SHELLS) throw new io.netty.handler.codec.DecoderException("barrage of " + n + " shells");
        List<Vec3> at = new ArrayList<>(n);
        List<Integer> ticks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            at.add(buf.readVec3());
            ticks.add(buf.readVarInt());
        }
        return new FxBarrage(caster, seed, centre, radius, fallFrom, at, ticks, buf.readBoolean());
    }

    /** What a barrage costs against a player's events per tick: the flare, and a tell for each shell. */
    public int units() {
        return 1 + landings.size();
    }

    /**
     * Sends a barrage to the real players within the massive range of its centre (the test sink in tests), within each
     * one's events per tick ({@link CastFxServer#MAX_PER_TICK}): a wall of Deployers cannot flood a client.
     */
    public static void send(net.minecraft.server.level.ServerLevel level, FxBarrage barrage) {
        var source = level.getEntity(barrage.caster());
        for (var p : CastFxServer.near(level, barrage.centre(), CastFxServer.MASSIVE_RANGE)) {
            if (!CastFxServer.take(p, barrage.units())) continue;
            boolean shake = source != null && CastFxServer.shake(source, p);
            CastFxServer.deliver(p, new FxBarrage(barrage.caster(), barrage.seed(), barrage.centre(), barrage.radius(),
                    barrage.fallFrom(), barrage.landings(), barrage.impactTicks(), shake));
        }
    }
}
