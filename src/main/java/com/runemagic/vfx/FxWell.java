package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** S2C: a gravity well opened at {@code at} for {@code ticks}; {@code crush}: it ends in an implosion. Scale as {@link CastFx}, force as {@link BlastForce}. */
public record FxWell(int caster, Vec3 at, float radius, int ticks, boolean crush, String element, boolean cw, int scale, float force) implements CustomPacketPayload {

    public static final Type<FxWell> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx_well"));
    public static final StreamCodec<FriendlyByteBuf, FxWell> CODEC = StreamCodec.ofMember(FxWell::write, FxWell::read);

    @Override
    public Type<FxWell> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeVec3(at);
        buf.writeFloat(radius);
        buf.writeVarInt(ticks);
        buf.writeBoolean(crush);
        buf.writeUtf(element, 128);
        buf.writeBoolean(cw);
        buf.writeVarInt(scale);
        buf.writeFloat(force);
    }

    private static FxWell read(FriendlyByteBuf buf) {
        return new FxWell(buf.readVarInt(), buf.readVec3(), buf.readFloat(), buf.readVarInt(), buf.readBoolean(), buf.readUtf(128), buf.readBoolean(), buf.readVarInt(),
                Math.max(0, Math.min(1, buf.readFloat())));
    }
}
