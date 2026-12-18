package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxRenderer;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

/** The piece for a massive spell of the player's own making: its main element at massive size. */
final class Family {

    private Family() {
    }

    static Piece of(String element) {
        Piece p = Piece.of(element).cast(s -> Sky.circle(s, s.feet, 14, 30, 90));
        return p.impact((s, at) -> {
            Vec3 g = s.on(at);
            double r = s.radius();
            switch (element) {
                case "fire" -> pillar(s, g, r, 30);
                case "frost" -> spires(s, g, 6 + r, 14, 7);
                case "storm" -> {
                    for (int i = 0; i < 7; i++) {
                        Vec3 hit = i == 0 ? g : s.round(g, 4 + r + s.rnd.nextDouble() * 9, s.rnd.nextDouble() * 6.3);
                        strike(s, hit, i * 4);
                    }
                }
                case "earth" -> {
                    spires(s, g, 5 + r, 12, 5);
                    s.burst(g, 60, VfxTextures.STONE_PLATE, false, 0.7, 40, 0.4, 0.9, 0.05, 0x8A7458, 0x5A4A38);
                    s.stain(g, 8 + r, VfxTextures.CRACK_WEB, 0xFFFFFF, 10);
                }
                case "void" -> vortex(s, g, 12 + r, true);
                case "life" -> {
                    vortex(s, g, 12 + r, false);
                    s.fountain(g, 40, 6, r + 4, VfxTextures.PETAL, false, 0.35, 50, 0.08, 0xFFFFFF, 0xC8FFC8);
                }
                default -> pillar(s, g, r, 28);
            }
        });
    }

    static void pillar(Show s, Vec3 g, double radius, double height) {
        s.beam(g, g.add(0, height, 0), 3 + radius * 0.4, 46);
        s.fountain(g, 30, 8, 1.5 + radius * 0.3, VfxTextures.FLAME_LICK, true, 1.3, 26, 0.7, 0xFFF0B0, s.tone.rgb(), 0x401008);
    }

    /** A ring of tapering spikes bursting out of the ground. */
    static void spires(Show s, Vec3 g, double radius, int n, double height) {
        spires(s, g, radius, n, height, false);
    }

    static void iceSpires(Show s, Vec3 g, double radius, int n, double height) {
        spires(s, g, radius, n, height, true);
    }

    private static void spires(Show s, Vec3 g, double radius, int n, double height, boolean ice) {
        Show.Tone tone = ice ? Show.tone("frost") : s.tone;
        for (int i = 0; i < n; i++) {
            double a = i / (double) n * Math.PI * 2;
            Vec3 b = s.round(g, radius + s.rnd.nextDouble() * 2, a);
            double h = height * (0.6 + 0.6 * s.rnd.nextDouble());
            Vec3 lean = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(h * 0.25);
            s.later(i % 4, () -> {
                Vec3 axis = lean.add(0, h, 0);
                if (ice && s.ctx.beauty >= 0.75 && VfxRenderer.hasMeshRoom()) {
                    // Six faces share the exact foot and tip of the ribbon fallback.
                    VfxMesh shard = new VfxMesh(VfxMesh.Shape.CONE, b, 0.7f, VfxTextures.FROST_SHEET, 90, 6, 1, 0.03);
                    shard.axis = axis.normalize();
                    shard.height = (float) axis.length();
                    shard.rgb = tone.rgb();
                    shard.additive = false;
                    shard.alpha = 0.96f;
                    shard.rim = 0.28f;
                    shard.growTicks = 3;
                    shard.fadeTicks = 14;
                    if (s.ctx.add(shard, false)) return;
                }
                s.spike(b, lean.scale(0.1), b.add(axis), 1.4, 90, tone.hot(), tone.rgb());
            });
        }
    }

    /** A sky bolt onto {@code hit}, {@code delay} ticks from now. */
    static void strike(Show s, Vec3 hit, int delay) {
        s.later(delay, () -> {
            s.bolt(hit.add(s.rnd.nextDouble() * 6 - 3, 32, s.rnd.nextDouble() * 6 - 3), hit, 1.4, s.tone.rgb());
            s.flash(hit.add(0, 1, 0), 5, s.tone.hot(), 0.8, 5);
            s.wave(hit, 5, s.tone.rgb(), 8, 0);
            s.sound("minecraft:entity.lightning_bolt.impact", hit, 2f, 0.8f + s.rnd.nextFloat() * 0.3f);
        });
    }

    /** Ribbons spiralling in (void) or up and out (life). */
    static void vortex(Show s, Vec3 g, double big, boolean inward) {
        for (int k = 0; k < 6; k++) {
            double a = k / 6.0 * Math.PI * 2;
            var arm = inward ? Show.spiral(g, big, 0.5, 0.4, 5, 1.1, a) : Show.spiral(g, 0.5, big * 0.45, 0, 20, -1.1, a);
            s.later(k, () -> s.ribbon(arm, 0.9, 60, 0xFFFFFF, s.tone.rgb(), s.tone.dark()));
        }
        if (inward) s.mesh(VfxMesh.Shape.DOME, g, big * 0.3, 0, VfxTextures.VOID_STAIN, 0x0A0010, 60).additive = false;
    }
}
