package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * A live trap as one player may see it (docs/VFX.md, traps): shown, changed, or gone. The server decides the view;
 * a player who may not see a trap never receives it.
 *
 * @param live      false: the trap is gone (fired, expired, out of view); the other fields are unused
 * @param full      the owner's and allies' view: the element-tinted glyph with its arming ring ({@code effect} set).
 *                  False: the faint ring that players the owner could harm see up close ({@code effect} null)
 * @param armTicks  ticks until it arms, from now
 * @param lifeTicks ticks it has left, from now
 */
public record TrapFx(int id, boolean live, boolean full, Vec3 at, float radius, int armTicks, int lifeTicks,
                     FxEffect effect) implements CustomPacketPayload {

    public static final Type<TrapFx> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "trap_fx"));
    public static final StreamCodec<FriendlyByteBuf, TrapFx> CODEC = StreamCodec.ofMember(TrapFx::write, TrapFx::read);

    static TrapFx gone(int id) {
        return new TrapFx(id, false, false, Vec3.ZERO, 0, 0, 0, null);
    }

    @Override
    public Type<TrapFx> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeBoolean(live);
        if (!live) return;
        buf.writeBoolean(full && effect != null);
        buf.writeVec3(at);
        buf.writeFloat(radius);
        buf.writeVarInt(Math.max(0, armTicks));
        buf.writeVarInt(Math.max(0, lifeTicks));
        if (full && effect != null) effect.write(buf);
    }

    private static TrapFx read(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        if (!buf.readBoolean()) return gone(id);
        boolean full = buf.readBoolean();
        Vec3 at = buf.readVec3();
        float radius = buf.readFloat();
        int arm = buf.readVarInt(), life = buf.readVarInt();
        return new TrapFx(id, true, full, at, radius, arm, life, full ? FxEffect.read(buf) : null);
    }
}
