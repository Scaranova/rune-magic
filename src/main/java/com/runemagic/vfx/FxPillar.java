package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * A Pillar's tell, sent once at cast to every player near its ground point, enemies included (the gear circle is their
 * dodge window): the circle at {@code centre} on the ground, then {@code delayTicks} ticks after this packet the column
 * rises {@code height} blocks. The hits themselves arrive later as a usual {@link FxImpact}.
 *
 * @param caster     entity id of the caster
 * @param centre     the ground point under the aim (the circle's centre; the column rises from here)
 * @param radius     radius of the circle and the column
 * @param height     height of the column
 * @param delayTicks ticks from this packet to the column rising
 * @param lift       the column's vertical push: positive when it carries Uplift clockwise (launches), negative when
 *                   counter-clockwise (slams), 0 with no Uplift (the column only carries its element)
 * @param element    the element id the column carries (its colour), "" for none
 * @param cw         whether that element turns clockwise
 * @param scale      the cast's {@link CastFx} scale: a massive column is taller and wider, with rings, and plays the cinematic
 * @param shake      whether this recipient may feel the shake (as {@link FxBundle#shake()}: never a player the caster
 *                   could harm); set per recipient by {@link #send}
 * @param upliftMain whether Uplift is the column's main rune (as many clockwise Uplift as element runes, or
 *                   more), so the launch is the spell and hits hard: the impact should look and sound it
 * @param force      what the cast's Power runes give ({@link BlastForce}), 0 to 1: how violent it looks
 */
public record FxPillar(int caster, Vec3 centre, float radius, float height, int delayTicks, float lift,
                       String element, boolean cw, int scale, boolean shake, boolean upliftMain, float force)
        implements CustomPacketPayload {

    public static final Type<FxPillar> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx_pillar"));
    public static final StreamCodec<FriendlyByteBuf, FxPillar> CODEC = StreamCodec.ofMember(FxPillar::write, FxPillar::read);

    @Override
    public Type<FxPillar> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeVec3(centre);
        buf.writeFloat(radius);
        buf.writeFloat(height);
        buf.writeVarInt(Math.max(0, delayTicks));
        buf.writeFloat(lift);
        buf.writeUtf(element, 128);
        buf.writeBoolean(cw);
        buf.writeByte(scale);
        buf.writeBoolean(shake);
        buf.writeBoolean(upliftMain);
        buf.writeFloat(force);
    }

    private static FxPillar read(FriendlyByteBuf buf) {
        return new FxPillar(buf.readVarInt(), buf.readVec3(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                buf.readFloat(), buf.readUtf(128), buf.readBoolean(),
                Math.max(0, Math.min(2, buf.readByte())), buf.readBoolean(), buf.readBoolean(),
                Math.max(0, Math.min(1, buf.readFloat())));
    }

    /** Sends the tell to the real players within the massive range of its centre, within each one's events per tick. */
    public static void send(net.minecraft.server.level.ServerLevel level, FxPillar pillar) {
        var source = level.getEntity(pillar.caster());
        for (var p : CastFxServer.near(level, pillar.centre(), CastFxServer.MASSIVE_RANGE)) {
            if (!CastFxServer.take(p, 1)) continue;
            boolean shake = source != null && CastFxServer.shake(source, p);
            CastFxServer.deliver(p, new FxPillar(pillar.caster(), pillar.centre(), pillar.radius(), pillar.height(),
                    pillar.delayTicks(), pillar.lift(), pillar.element(), pillar.cw(), pillar.scale(), shake,
                    pillar.upliftMain(), pillar.force()));
        }
    }
}
