package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * S2C charge event, to every player near the caster: a charge began, is ready to launch, or ended without
 * a cast. A charge that ends in a cast sends no end of its own: the {@link CastFx} is it. All three carry everything,
 * so a player who came near during the hold can still draw the ready state. Cosmetic only.
 *
 * @param caster    entity id of the caster (a Deployer's fake player has no entity on the client: use {@code origin})
 * @param phase     {@link #START}, {@link #READY} or {@link #CANCEL}
 * @param ticks     server ticks from the start until the cast is ready
 * @param power     0 to 1, how big the spell is (from its stress and the massive flag)
 * @param element   main element id, e.g. {@code runemagic:fire}; empty if none
 * @param shape     shape id of the effect carrying it, e.g. {@code runemagic:point}
 * @param delivery  the wand's delivery ({@code direct}, {@code shell}, ...)
 * @param origin    the caster's eyes when this was sent
 * @param direction the caster's aim when this was sent
 * @param cw        the main element turns clockwise
 * @param flags     {@link #UPLIFT}, {@link #TRIGGER}, {@link #ZENITH}, {@link #MASSIVE}, {@link #WELL}, {@link #OVERCHARGE}
 * @param template  massive template id, e.g. {@code runemagic:sunfall}; empty if none
 */
public record ChargeFx(int caster, int phase, int ticks, float power, String element, String shape, String delivery,
                       Vec3 origin, Vec3 direction, boolean cw, int flags, String template) implements CustomPacketPayload {

    public static final int START = 0, READY = 1, CANCEL = 2;
    public static final int UPLIFT = 1, TRIGGER = 2, ZENITH = 4, MASSIVE = 8, WELL = 16, OVERCHARGE = 32;

    public static final Type<ChargeFx> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "charge_fx"));
    public static final StreamCodec<FriendlyByteBuf, ChargeFx> CODEC = StreamCodec.ofMember(ChargeFx::write, ChargeFx::read);

    @Override
    public Type<ChargeFx> type() {
        return TYPE;
    }

    public ChargeFx at(int newPhase, Vec3 newOrigin, Vec3 newDirection) {
        return new ChargeFx(caster, newPhase, ticks, power, element, shape, delivery, newOrigin, newDirection, cw, flags, template);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeByte(phase);
        buf.writeVarInt(ticks);
        buf.writeFloat(power);
        buf.writeUtf(element, 128);
        buf.writeUtf(shape, 128);
        buf.writeUtf(delivery, 32);
        buf.writeVec3(origin);
        buf.writeVec3(direction);
        buf.writeBoolean(cw);
        buf.writeByte(flags);
        buf.writeUtf(template, 128);
    }

    private static ChargeFx read(FriendlyByteBuf buf) {
        return new ChargeFx(buf.readVarInt(), buf.readByte(), buf.readVarInt(), buf.readFloat(), buf.readUtf(128),
                buf.readUtf(128), buf.readUtf(32), buf.readVec3(), buf.readVec3(), buf.readBoolean(), buf.readByte(),
                buf.readUtf(128));
    }
}
