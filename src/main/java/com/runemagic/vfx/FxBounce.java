package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** S2C: a spell bounced off a block at {@code at}, its {@code count}-th bounce, and flies on along {@code out}. Scale as {@link CastFx}. */
public record FxBounce(int caster, Vec3 at, Vec3 normal, Vec3 out, int count, String element, boolean cw, int scale) implements CustomPacketPayload {

    public static final Type<FxBounce> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx_bounce"));
    public static final StreamCodec<FriendlyByteBuf, FxBounce> CODEC = StreamCodec.ofMember(FxBounce::write, FxBounce::read);

    @Override
    public Type<FxBounce> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeVec3(at);
        buf.writeVec3(normal);
        buf.writeVec3(out);
        buf.writeVarInt(count);
        buf.writeUtf(element, 128);
        buf.writeBoolean(cw);
        buf.writeVarInt(scale);
    }

    private static FxBounce read(FriendlyByteBuf buf) {
        return new FxBounce(buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readVec3(), buf.readVarInt(), buf.readUtf(128), buf.readBoolean(), buf.readVarInt());
    }
}
