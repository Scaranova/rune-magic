package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * The tell of a spell cast from above (Zenith), sent to every player near its target, enemies included: a glint
 * at {@code sky}, and {@code delayTicks} ticks after this packet the spell comes down towards {@code target} (a ray, a
 * cone or a burst at the target, whose usual {@link FxImpact} follows; on an artillery wand, a shell leaving {@code sky}).
 *
 * @param caster     entity id of the caster
 * @param sky        the point above the caster the spell is cast from (under any roof)
 * @param target     where the way down stops: the creature, surface or point aimed at, or a block in between
 * @param delayTicks ticks from this packet to the strike (or to the shell leaving the sky point)
 * @param shape      the shape id ({@code runemagic:line}, ...)
 * @param element    the first element id it carries (its colour), "" for none
 * @param cw         whether that element turns clockwise
 * @param scale      the cast's {@link CastFx} scale
 * @param shell      a shell leaves the sky point (an artillery wand): no beam is drawn
 * @param follow     entity id of the creature the strike moves with until it lands (blade blow, drone), -1 for none
 */
public record FxZenith(int caster, Vec3 sky, Vec3 target, int delayTicks, String shape, String element, boolean cw,
                       int scale, boolean shell, int follow) implements CustomPacketPayload {

    public static final Type<FxZenith> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx_zenith"));
    public static final StreamCodec<FriendlyByteBuf, FxZenith> CODEC = StreamCodec.ofMember(FxZenith::write, FxZenith::read);

    @Override
    public Type<FxZenith> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeVec3(sky);
        buf.writeVec3(target);
        buf.writeVarInt(Math.max(0, delayTicks));
        buf.writeUtf(shape, 128);
        buf.writeUtf(element, 128);
        buf.writeBoolean(cw);
        buf.writeByte(scale);
        buf.writeBoolean(shell);
        buf.writeVarInt(follow + 1);
    }

    private static FxZenith read(FriendlyByteBuf buf) {
        return new FxZenith(buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readVarInt(), buf.readUtf(128),
                buf.readUtf(128), buf.readBoolean(), Math.max(0, Math.min(2, buf.readByte())),
                buf.readBoolean(), buf.readVarInt() - 1);
    }

    /** Sends the tell to the real players within the massive range of its target, within each one's events per tick. */
    public static void send(net.minecraft.server.level.ServerLevel level, FxZenith tell) {
        for (var p : CastFxServer.near(level, tell.target(), CastFxServer.MASSIVE_RANGE)) {
            if (CastFxServer.take(p, 1)) CastFxServer.deliver(p, tell);
        }
    }
}
