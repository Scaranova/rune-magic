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
 * S2C cast event (docs/VFX.md section 2): sent once at release, to every player near the caster. It carries the
 * glyph circle: scale, wand material, core speed and the turning cells in power order. What the spell does where comes
 * in {@link FxImpact} events. Cosmetic only; the client never sends anything back.
 *
 * @param caster   entity id of the caster (a Deployer's fake player too)
 * @param origin   where the spell starts (the caster's eyes, as on the server)
 * @param look     aim vector
 * @param seed     drives every random choice in the cast's visuals, so all observers see the same picture
 * @param scale    {@link #SMALL}, {@link #MEDIUM} or {@link #MASSIVE} (section 3)
 * @param material wand material ({@code andesite} or {@code brass}), picks the glyph
 * @param coreRpm  core speed, turns the glyph ring
 * @param cells    turning cells in the order power reached them (the glyph ripple)
 */
public record CastFx(int caster, Vec3 origin, Vec3 look, int seed, int scale, String material, float coreRpm,
                     List<Cell> cells, boolean spectacle) implements CustomPacketPayload {

    public static final int SMALL = 0, MEDIUM = 1, MASSIVE = 2;
    private static final int MAX_CELLS = 64;

    /** A turning cell: piece id, grid position, speed and direction (true = clockwise). */
    public record Cell(String piece, int row, int col, float rpm, boolean cw) {
    }

    public static final Type<CastFx> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "cast_fx"));
    public static final StreamCodec<FriendlyByteBuf, CastFx> CODEC = StreamCodec.ofMember(CastFx::write, CastFx::read);

    @Override
    public Type<CastFx> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeVec3(origin);
        buf.writeVec3(look);
        buf.writeInt(seed);
        buf.writeByte(scale);
        buf.writeUtf(material, 32);
        buf.writeFloat(coreRpm);
        buf.writeBoolean(spectacle);
        buf.writeVarInt(Math.min(cells.size(), MAX_CELLS));
        for (int i = 0; i < Math.min(cells.size(), MAX_CELLS); i++) {
            Cell c = cells.get(i);
            buf.writeUtf(c.piece(), 128);
            buf.writeByte(c.row());
            buf.writeByte(c.col());
            buf.writeFloat(c.rpm());
            buf.writeBoolean(c.cw());
        }
    }

    /** The commonest element among the runes (the spell's look), or "" for none. */
    public String element() {
        java.util.Map<String, Integer> n = new java.util.HashMap<>();
        for (Cell c : cells) {
            String p = c.piece().substring(c.piece().indexOf(':') + 1);
            if (p.matches("fire|frost|storm|earth|life|void")) n.merge(p, 1, Integer::sum);
        }
        return n.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse("");
    }

    /** What its Power runes give ({@link BlastForce}). */
    public float force() {
        return BlastForce.ofRunes(cells.stream().map(Cell::piece).toList(), element());
    }

    private static CastFx read(FriendlyByteBuf buf) {
        int caster = buf.readVarInt();
        Vec3 origin = buf.readVec3();
        Vec3 look = buf.readVec3();
        int seed = buf.readInt();
        int scale = Math.max(SMALL, Math.min(MASSIVE, buf.readByte()));
        String material = buf.readUtf(32);
        float rpm = buf.readFloat();
        boolean spectacle = buf.readBoolean();
        int n = FxEffect.bounded(buf.readVarInt(), MAX_CELLS);
        List<Cell> cells = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            cells.add(new Cell(buf.readUtf(128), buf.readByte(), buf.readByte(), buf.readFloat(), buf.readBoolean()));
        }
        return new CastFx(caster, origin, look, seed, scale, material, rpm, cells, spectacle);
    }
}
