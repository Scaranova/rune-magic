package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * One packet per cast, recipient and tick: the cast's glyph event (null when only later effects resolved) and the
 * effects it resolved this tick.
 *
 * @param shake whether this recipient may feel the cast's screen shake; the server leaves it out for players the
 *              caster could harm, since a victim must keep a steady view
 */
public record FxBundle(boolean shake, CastFx cast, List<FxImpact> impacts) implements CustomPacketPayload {

    static final int MAX_IMPACTS = 64;

    public static final Type<FxBundle> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx"));
    public static final StreamCodec<FriendlyByteBuf, FxBundle> CODEC = StreamCodec.ofMember(FxBundle::write, FxBundle::read);

    @Override
    public Type<FxBundle> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBoolean(shake);
        buf.writeBoolean(cast != null);
        if (cast != null) CastFx.CODEC.encode(buf, cast);
        int n = Math.min(impacts.size(), MAX_IMPACTS);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) FxImpact.CODEC.encode(buf, impacts.get(i));
    }

    private static FxBundle read(FriendlyByteBuf buf) {
        boolean shake = buf.readBoolean();
        CastFx cast = buf.readBoolean() ? CastFx.CODEC.decode(buf) : null;
        int n = FxEffect.bounded(buf.readVarInt(), MAX_IMPACTS);
        List<FxImpact> impacts = new ArrayList<>(n);
        for (int i = 0; i < n; i++) impacts.add(FxImpact.CODEC.decode(buf));
        return new FxBundle(shake, cast, impacts);
    }
}
