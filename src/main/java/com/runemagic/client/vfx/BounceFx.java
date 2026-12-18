package com.runemagic.client.vfx;

import com.runemagic.vfx.FxBounce;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * A ricochet: a brass gear glyph snaps onto the block where the spell struck, sparks fan out along its new way, and the
 * note rings higher with every bounce, so the ear counts them as the eye follows.
 */
public final class BounceFx {

    private static final int BRASS = 0xFFC247, SPARK = 0xFFE6A0;

    /** Debug (screenshots): bounces seen. */
    public static int debugBounces;

    private BounceFx() {
    }

    public static void start(FxBounce p) {
        if (Minecraft.getInstance().level == null) return;
        debugBounces++;
        double beauty = FxClient.beauty(p.caster(), p.at());
        FxContext ctx = new FxContext(p.at().hashCode() ^ p.count(), p.scale(), beauty, true, FxMath.BUDGET[p.scale()] / 3);
        FxLook look = FxLook.of(p.element(), p.cw());
        int tint = look.tint();
        Vec3 n = p.normal(), at = p.at().add(n.scale(0.04));
        Vec3 u = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), v = n.cross(u).normalize();
        // each bounce is stronger, and looks it
        float k = 1 + 0.22f * Math.min(6, p.count() - 1), r = (0.85f + 0.3f * p.scale()) * k;
        glyph(ctx, at, u, v, r, VfxTextures.GLYPH_BRASS, 0xFFFFFF, 9, false);
        glyph(ctx, at.add(n.scale(0.02)), u, v, r * 0.55f, VfxTextures.GLYPH_INNER, tint, -14, true);
        glyph(ctx, at.add(n.scale(0.01)), u, v, r * 1.5f, VfxTextures.GROUND_GLOW, tint, 0, true);
        ctx.ring(at.add(n.scale(0.05)), n, r * 1.9f, false, SPARK, true, 7, 0.9f);
        ctx.flash(at.add(n.scale(0.1)), r * 1.5f, 0xFFFFFF, 0.9f, 4);
        ctx.flash(at.add(n.scale(0.1)), r * 2.6f, tint, 0.6f, 7);
        int c = ctx.count(16 * k, 1);
        for (int i = 0; i < c; i++) {
            // most along the new way, some skidding over the face
            boolean skid = i % 3 == 0;
            Vec3 rnd = new Vec3(ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.5);
            Vec3 d = skid ? rnd.subtract(n.scale(rnd.dot(n))).normalize().add(n.scale(0.15)) : p.out().add(rnd.scale(0.9)).normalize();
            VfxParticle s = ctx.particle(at.add(n.scale(0.05)), VfxTextures.SPARK_STREAK, new int[]{0xFFFFFF, SPARK, i % 2 == 0 ? BRASS : tint},
                    true, 0.15f, ctx.life(12));
            FxContext.velocity(s, d.scale(skid ? 0.2 : 0.3 + 0.25 * ctx.geo.nextDouble()));
            s.gravity = 0.02;
            s.drag = 0.9;
            s.stretch = 0.45f;
            ctx.add(s, false);
        }
        float pitch = (float) Math.min(2, 0.9 * Math.pow(2, p.count() * 2 / 12.0));
        FxSound.play("minecraft:block.anvil.land", at, 0.45f, Math.min(2, pitch * 1.5f));
        FxSound.play("minecraft:block.amethyst_block.hit", at, 1.8f, pitch);
        CameraShake.rumble(0.08f + 0.05f * p.scale(), at, 14, FxClient.source(p.caster(), p.scale()));
    }

    private static void glyph(FxContext ctx, Vec3 at, Vec3 u, Vec3 v, float half, VfxSprite sprite, int rgb, float spin, boolean additive) {
        VfxDecal d = new VfxDecal(at, u, v, half, sprite, rgb);
        d.spin = spin;
        d.popTicks = 2;
        d.holdTicks = 5;
        d.fadeTicks = 9;
        d.additive = additive;
        ctx.add(d, sprite == VfxTextures.GLYPH_BRASS);
    }
}
