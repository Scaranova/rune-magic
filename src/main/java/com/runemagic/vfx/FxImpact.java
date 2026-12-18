package com.runemagic.vfx;

import com.runemagic.ItemIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * S2C impact event (docs/VFX.md section 2): one effect resolved on the server, with its real geometry and the
 * entities it really hit, in hit order. Core-stage effects, triggered stages, chain hops and (later) traps and shells
 * all draw from this, never from a client guess.
 *
 * @param caster   caster entity id (the wand tip for core-stage shapes, the tether end for drains)
 * @param seed     the cast seed plus {@code hop}, so every observer draws the same jitter
 * @param hop      index of this effect within the cast, in resolution order
 * @param scale    the cast's scale ({@link CastFx#SMALL} ...)
 * @param depth    0 for the core stage, n for a stage triggered n times deep (its particle budget halves per level)
 * @param effect   shape, stats and elements
 * @param origin   where the shape starts (the caster's eyes for the core stage, the trigger point otherwise)
 * @param dir      aim of the shape
 * @param end      where the shape stopped: a Point's hit or block, a Line's end; the origin for a Sphere
 * @param hits     entities hit, in hit order, with the values actually applied to each
 * @param links    extra hops drawn as links (a Storm chain's jumps), from and to
 * @param reaction reaction id if one fired here, else empty
 */
public record FxImpact(int caster, int seed, int hop, int scale, int depth, FxEffect effect, Vec3 origin, Vec3 dir,
                       Vec3 end, List<Hit> hits, List<Link> links, String reaction) implements CustomPacketPayload {

    private static final int MAX_HITS = 64, MAX_LINKS = 64;

    /**
     * A victim: entity id, where it was hit (body centre), and the values the server applied, e.g.
     * {@code root_ticks}, {@code burn_ticks}, {@code slow_ticks}, {@code heal}, {@code damage}. A value that was
     * cancelled (a third root) is absent, so the client draws nothing for it.
     */
    public record Hit(int entity, Vec3 pos, Map<String, Double> applied) {
        public double applied(String key) {
            return applied.getOrDefault(key, 0.0);
        }
    }

    /** One link of a chain: element, polarity and the two ends (body centres). */
    public record Link(String element, boolean cw, Vec3 from, Vec3 to) {
    }

    public static final Type<FxImpact> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "fx_impact"));
    public static final StreamCodec<FriendlyByteBuf, FxImpact> CODEC = StreamCodec.ofMember(FxImpact::write, FxImpact::read);

    @Override
    public Type<FxImpact> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(caster);
        buf.writeInt(seed);
        buf.writeVarInt(hop);
        buf.writeByte(scale);
        buf.writeByte(depth);
        effect.write(buf);
        buf.writeVec3(origin);
        buf.writeVec3(dir);
        buf.writeVec3(end);
        int nh = Math.min(hits.size(), MAX_HITS);
        buf.writeVarInt(nh);
        for (int i = 0; i < nh; i++) {
            Hit h = hits.get(i);
            buf.writeVarInt(h.entity());
            buf.writeVec3(h.pos());
            FxEffect.writeStats(buf, h.applied());
        }
        int nl = Math.min(links.size(), MAX_LINKS);
        buf.writeVarInt(nl);
        for (int i = 0; i < nl; i++) {
            Link l = links.get(i);
            buf.writeUtf(l.element(), 128);
            buf.writeBoolean(l.cw());
            buf.writeVec3(l.from());
            buf.writeVec3(l.to());
        }
        buf.writeUtf(reaction, 128);
    }

    private static FxImpact read(FriendlyByteBuf buf) {
        int caster = buf.readVarInt();
        int seed = buf.readInt();
        int hop = buf.readVarInt();
        int scale = Math.max(CastFx.SMALL, Math.min(CastFx.MASSIVE, buf.readByte()));
        int depth = buf.readByte();
        FxEffect effect = FxEffect.read(buf);
        Vec3 origin = buf.readVec3();
        Vec3 dir = buf.readVec3();
        Vec3 end = buf.readVec3();
        int nh = FxEffect.bounded(buf.readVarInt(), MAX_HITS);
        List<Hit> hits = new ArrayList<>(nh);
        for (int i = 0; i < nh; i++) hits.add(new Hit(buf.readVarInt(), buf.readVec3(), FxEffect.readStats(buf)));
        int nl = FxEffect.bounded(buf.readVarInt(), MAX_LINKS);
        List<Link> links = new ArrayList<>(nl);
        for (int i = 0; i < nl; i++) links.add(new Link(buf.readUtf(128), buf.readBoolean(), buf.readVec3(), buf.readVec3()));
        String reaction = buf.readUtf(128);
        return new FxImpact(caster, seed, hop, scale, depth, effect, origin, dir, end, hits, links, reaction);
    }
}
