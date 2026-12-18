package com.runemagic.client.vfx;

import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.vfx.CastFx;
import com.runemagic.vfx.FxBarrage;
import com.runemagic.vfx.FxImpact;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Artillery Strike. The barrage packet arrives at cast: a brass flare climbs
 * over the aimed spot, a turning gear circle the size of the scatter lies on the ground with a marker on every landing
 * point (the dodge window, shown to everyone in range), then each shell falls from the sky with a smoke trail and a
 * falling whistle. A shell's impact is the server's usual impact event, recognised here by its caster and landing
 * point: on top of the Sphere's own burst it adds a flame burst, a dust ring, debris of the block it hit (read only) and
 * a smoke column for 2.5 seconds. Shake is measured from the barrage centre, one flash for the whole barrage, and all
 * the shells share one particle budget and a cap of four sounds at a time.
 */
public final class BarrageFx {

    /** Shells start to fall this long before they land (and never before the flare has had 10 ticks). */
    static final int FALL_TICKS = 20, FIRST_FALL = 10;
    /** At most this many barrage sounds start within {@link #SOUND_WINDOW} ticks. */
    static final int SOUND_CAP = 4, SOUND_WINDOW = 4;
    /** A shell impact is the one whose landing point lies this close to the impact's centre. */
    static final double MATCH = 0.75;
    private static final int BRASS = 0xFFC247, SPARK = 0xFFE6A0, SMOKE = 0x6E655C, DUST = 0xB8A88A;

    /** Debug (screenshots): barrages received and shell impacts recognised. */
    public static int debugBarrages, debugShells;

    /** One running barrage. */
    static final class Run {
        final FxBarrage b;
        final long start;
        final FxContext ctx;
        final boolean[] landed;
        /** Each shell's own pool for its Sphere burst, so late shells are as full as early ones. */
        final int[][] burst;
        final long[] sounds = new long[SOUND_CAP];
        boolean flashed, centred;

        Run(FxBarrage b, long start, FxContext ctx) {
            this.b = b;
            this.start = start;
            this.ctx = ctx;
            this.landed = new boolean[b.landings().size()];
            this.burst = new int[landed.length][];
            for (int i = 0; i < burst.length; i++) burst[i] = new int[]{FxMath.SHELL_BUDGET};
        }

        int last() {
            return b.impactTicks().stream().mapToInt(Integer::intValue).max().orElse(0);
        }

        /** A sound slot, if fewer than {@link #SOUND_CAP} barrage sounds started in the last few ticks. */
        boolean sound(long now) {
            for (int i = 0; i < sounds.length; i++) {
                if (now - sounds[i] >= SOUND_WINDOW || sounds[i] == 0) {
                    sounds[i] = Math.max(1, now);
                    return true;
                }
            }
            return false;
        }
    }

    /** A shell's impact as recognised: its barrage, its index, and whether it is the shell's first landing. */
    record Shell(Run run, int index, boolean first) {
        Vec3 centre() {
            return run.b.centre();
        }

        int take() {
            return FxMath.takeShell(run.burst[index], first);
        }
    }

    private static final List<Run> runs = new ArrayList<>();

    private BarrageFx() {
    }

    private static long now() {
        return VfxRenderer.gameTicks();
    }

    public static void start(FxBarrage b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || b.landings().isEmpty()) return;
        Spectacle.onStage(FxStage.BARRAGE, b, b.centre());
        long now = now();
        runs.removeIf(r -> now - r.start > r.last() + 60L);
        // others' barrages are capped (a wall of Deployers); the player's own always plays, its cinematic frames it
        boolean own = FxClient.isLocal(b.caster());
        long others = runs.stream().filter(r -> !FxClient.isLocal(r.b.caster())).count();
        BarrageGate.route(own, others, () -> tells(b), () -> show(b, own));
    }

    private static void show(FxBarrage b, boolean own) {
        long now = now();
        debugBarrages++;
        double beauty = FxClient.barrageBeauty(b.caster(), b.centre());
        FxContext ctx = new FxContext(b.seed(), CastFx.MASSIVE, beauty, true, FxMath.BUDGET[CastFx.MASSIVE]);
        Run run = new Run(b, now, ctx);
        runs.add(run);
        flare(run);
        for (int i = 0; i < b.landings().size(); i++) {
            int land = b.impactTicks().get(i);
            int from = Math.max(FIRST_FALL, land - FALL_TICKS);
            int index = i;
            VfxEmitter.later(from, () -> fall(run, index, land - from));
        }
        if (own) {
            CinematicDirector.focus(b.centre(), b.radius() + 4, run.last() + 12);
        }
    }

    // ---- tick 0: the dodge window, then the flare ----

    private static Vec3 floor(FxBarrage b) {
        Vec3 c = b.centre();
        Vec3 g = FxContext.ground(c.add(0, 1, 0), 4);
        return (g != null ? g : c).add(0, 0.03, 0);
    }

    private static void flare(Run run) {
        FxBarrage b = run.b;
        FxContext ctx = run.ctx;
        Vec3 floor = floor(b);
        int last = run.last();
        // a brass flare climbs over the spot and hangs there, sparking, until the last shell is down
        Vec3 top = floor.add(0, 9, 0);
        VfxRibbon climb = new VfxRibbon(List.of(floor, floor.add(0, 4.5, 0), top), 0.18f, 14);
        climb.ramp = new int[]{0xFFFFFF, BRASS, 0xFF8A3A};
        climb.growTicks = 6;
        climb.fadeTicks = 8;
        VfxRenderer.add(climb);
        VfxEmitter.later(6, () -> {
            ctx.flash(top, 2.6f, SPARK, 0.95f, 8);
            for (int i = 0; i < 14; i++) {
                double a = ctx.geo.nextDouble() * Math.PI * 2, s = 0.12 + 0.12 * ctx.geo.nextDouble();
                VfxParticle p = ctx.particle(top, VfxTextures.SPARK_STREAK, new int[]{0xFFFFFF, BRASS, 0xFF6A2A}, true, 0.16f, ctx.life(22));
                FxContext.velocity(p, new Vec3(Math.cos(a) * s, 0.05 + 0.1 * ctx.geo.nextDouble(), Math.sin(a) * s));
                p.gravity = 0.012;
                p.drag = 0.94;
                ctx.add(p, false);
                if (Minecraft.getInstance().level != null && i % 3 == 0) {
                    Minecraft.getInstance().level.addParticle(ParticleTypes.FIREWORK, top.x, top.y, top.z, p.vx, p.vy, p.vz);
                }
            }
        });
        // the hanging flare: a pulsing brass light that drifts down slowly over the spot, a tell
        VfxParticle light = new VfxParticle(top.x, top.y, top.z, last + 6);
        light.sprite = VfxTextures.SOFT_DOT;
        light.ramp = new int[]{SPARK, BRASS, 0xFF7A30};
        light.additive = true;
        light.size = 1.4f;
        light.alpha = 0.9f;
        light.flicker = true;
        light.vy = -0.03;
        light.alphaCurve = VfxParticle.AlphaCurve.HARD;
        light.tell = true;
        VfxRenderer.add(light);
        long now = now();
        if (run.sound(now)) FxSound.play("minecraft:entity.firework_rocket.launch", floor, 2.5f, 0.7f);
        VfxEmitter.later(6, () -> {
            if (run.sound(now())) FxSound.play("minecraft:entity.firework_rocket.blast_far", top, 3f, 0.8f);
        });
        if (run.sound(now)) FxSound.play("minecraft:block.bell.use", floor, 2f, 0.6f);
    }

    /** A warm glow, the turning gear circle the size of the scatter and a marker on every landing point. */
    private static void tells(FxBarrage b) {
        Vec3 floor = floor(b);
        int last = b.impactTicks().stream().mapToInt(Integer::intValue).max().orElse(0);
        float r = Math.max(2, b.radius());
        VfxDecal glow = VfxDecal.flat(floor.add(0, 0.01, 0), r * 1.3f, VfxTextures.GROUND_GLOW, BRASS);
        glow.additive = true;
        glow.alpha = 0.55f;
        glow.popTicks = 6;
        glow.holdTicks = last;
        glow.fadeTicks = 16;
        glow.curve = VfxDecal.Curve.BURST;
        glow.scaleFrom = 0.3f;
        glow.tell = true;
        VfxRenderer.add(glow);
        VfxDecal circle = VfxDecal.flat(floor.add(0, 0.02, 0), r, VfxTextures.GROUND_CIRCLE, 0xFFFFFF);
        circle.spin = 1.6f;
        circle.popTicks = 6;
        circle.holdTicks = last;
        circle.fadeTicks = 12;
        circle.alpha = 0.9f;
        circle.tell = true;
        VfxRenderer.add(circle);
        VfxDecal inner = VfxDecal.flat(floor.add(0, 0.03, 0), r * 0.42f, VfxTextures.GLYPH_INNER, 0xFFFFFF);
        inner.spin = -3.2f;
        inner.popTicks = 8;
        inner.holdTicks = last;
        inner.fadeTicks = 12;
        inner.tell = true;
        VfxRenderer.add(inner);
        // a marker on every landing point, closing in as its shell comes down
        for (int i = 0; i < b.landings().size(); i++) {
            Vec3 at = b.landings().get(i);
            Vec3 lg = FxContext.ground(at.add(0, 0.5, 0), 3);
            Vec3 m = (lg != null ? lg : at).add(0, 0.04, 0);
            int land = b.impactTicks().get(i);
            VfxDecal mark = VfxDecal.flat(m, 0.9f, VfxTextures.SHOCKWAVE_RING, 0xFF6A2A);
            mark.curve = VfxDecal.Curve.COLLAPSE;
            mark.scaleFrom = 0.25f;
            mark.popTicks = Math.max(4, land);
            mark.holdTicks = 0;
            mark.fadeTicks = 2;
            mark.additive = true;
            mark.alpha = 0.85f;
            mark.tell = true;
            VfxRenderer.add(mark);
            VfxDecal pip = VfxDecal.flat(m.add(0, 0.01, 0), 0.32f, VfxTextures.MARK_PIP, 0xFF8A3A);
            pip.popTicks = 4 + i;
            pip.holdTicks = Math.max(1, land - 4 - i);
            pip.fadeTicks = 2;
            pip.additive = true;
            pip.tell = true;
            VfxRenderer.add(pip);
        }
    }

    // ---- the fall ----

    /** Shell {@code i} falls for {@code ticks} ticks onto its landing point: a hot streak with a smoke trail. */
    private static void fall(Run run, int i, int ticks) {
        FxBarrage b = run.b;
        FxContext ctx = run.ctx;
        Vec3 land = b.landings().get(i);
        // from high above, a little off to one side, so the trail reads as a lob coming in
        Vec3 off = b.centre().subtract(land);
        Vec3 drift = off.lengthSqr() < 1e-4 ? new Vec3(1.5, 0, 0) : new Vec3(-off.x, 0, -off.z).normalize().scale(2.5);
        Vec3 sky = land.add(drift.x, b.fallFrom(), drift.z);
        int n = Math.max(1, ticks);
        if (run.sound(now())) FxSound.play("minecraft:entity.firework_rocket.launch", land.add(0, 10, 0), 1.6f, 1.7f);
        Vec3[] prev = {sky};
        VfxRenderer.add(VfxEmitter.of(age -> {
            double t = Math.min(1, (age + 1) / (double) n);
            // falling: slow at the top, fast at the bottom
            Vec3 head = sky.add(land.subtract(sky).scale(t * t));
            VfxRibbon streak = new VfxRibbon(List.of(prev[0], head), 0.32f, 5);
            streak.ramp = new int[]{0xFFFFFF, SPARK, 0xFF7A30};
            streak.alpha = 0.95f;
            streak.fadeTicks = 4;
            VfxRenderer.add(streak);
            VfxParticle core = ctx.particle(head, VfxTextures.SOFT_DOT, new int[]{0xFFFFFF, SPARK}, true, 0.7f, 2);
            core.tell = true;
            VfxRenderer.add(core);
            if (age % 2 == 0) {
                VfxParticle puff = ctx.particle(prev[0], VfxTextures.SMOKE_PUFF, new int[]{0x9A928A, SMOKE}, false, 0.55f, ctx.life(26));
                puff.alpha = 0.55f;
                puff.sizeCurve = VfxParticle.SizeCurve.GROW;
                puff.growTo = 2.2f;
                puff.emissive = false;
                puff.vy = 0.01;
                ctx.add(puff, false);
            }
            if (age == n / 2 && run.sound(now())) FxSound.play("minecraft:entity.firework_rocket.launch", head, 1.8f, 1.1f);
            prev[0] = head;
            return age + 1 < n;
        }));
    }

    // ---- the impact ----

    /** The barrage shell this impact is, if any (by caster and landing point); marks it landed. */
    static Shell match(FxImpact fx) {
        long now = now();
        for (Iterator<Run> it = runs.iterator(); it.hasNext(); ) {
            Run run = it.next();
            if (now - run.start > run.last() + 60L) {
                it.remove();
                continue;
            }
            if (run.b.caster() != fx.caster()) continue;
            int found = -1;
            for (int i = 0; i < run.landed.length; i++) {
                if (run.b.landings().get(i).distanceTo(fx.end()) > MATCH) continue;
                if (!run.landed[i]) {
                    run.landed[i] = true;
                    return new Shell(run, i, true);
                }
                if (found < 0) found = i;
            }
            if (found >= 0) return new Shell(run, found, false);
        }
        return null;
    }

    /**
     * A shell came down (or its echo struck again, {@code first} false: lighter). Flame burst, dust ring, debris of the
     * block under it, a smoke column for 2.5 seconds, the explosion; shake from the barrage centre.
     */
    static void impact(Shell s, Vec3 at) {
        debugShells++;
        Run run = s.run();
        FxContext ctx = run.ctx;
        Minecraft mc = Minecraft.getInstance();
        Vec3 g0 = FxContext.ground(at.add(0, 0.5, 0), 3);
        Vec3 g = g0 != null ? g0 : at;
        double k = s.first() ? 1 : 0.5;
        // a flame burst out of the crater
        int flames = (int) Math.round(10 * k);
        for (int i = 0; i < flames; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, sp = 0.08 + 0.14 * ctx.geo.nextDouble();
            VfxParticle f = ctx.particle(g.add(0, 0.3, 0), VfxTextures.FLAME_LICK, new int[]{0xFFF2C0, 0xFFB040, 0xC8401A}, true,
                    (float) (0.9 + 0.6 * ctx.geo.nextDouble()), ctx.life(14));
            FxContext.velocity(f, new Vec3(Math.cos(a) * sp, 0.12 + 0.18 * ctx.geo.nextDouble(), Math.sin(a) * sp));
            f.drag = 0.88;
            f.sizeCurve = VfxParticle.SizeCurve.SHRINK;
            f.roll = (float) (ctx.deco.nextDouble() * Math.PI * 2);
            ctx.add(f, false);
        }
        ctx.flash(g.add(0, 0.8, 0), (float) (3.2 * k + 1), 0xFFD890, 0.85f, 5);
        // a dust ring running out over the ground
        ctx.ring(g.add(0, 0.05, 0), null, (float) (4.5 * k + 1), false, DUST, false, 12, 0.8f);
        // debris of the block the shell hit (read only: nothing changes in the world)
        BlockPos under = BlockPos.containing(g.subtract(0, 0.1, 0));
        BlockState state = mc.level != null ? mc.level.getBlockState(under) : null;
        int rgb = DUST;
        if (state != null && !state.isAir() && mc.level != null) {
            int col = state.getMapColor(mc.level, under).col;
            if (col != 0) rgb = col;
        }
        int bits = (int) Math.round(12 * k);
        for (int i = 0; i < bits; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, sp = 0.1 + 0.2 * ctx.geo.nextDouble();
            VfxParticle p = ctx.particle(g.add(0, 0.2, 0), VfxTextures.PEBBLE, new int[]{rgb}, false, (float) (0.14 + 0.12 * ctx.geo.nextDouble()), ctx.life(30));
            FxContext.velocity(p, new Vec3(Math.cos(a) * sp, 0.3 + 0.25 * ctx.geo.nextDouble(), Math.sin(a) * sp));
            p.gravity = 0.045;
            p.drag = 0.97;
            p.frame = ctx.geo.nextInt(4);
            p.emissive = false;
            p.roll = (float) (ctx.deco.nextDouble() * Math.PI * 2);
            p.rollSpeed = (float) ((ctx.deco.nextDouble() - 0.5) * 0.5);
            if (ctx.add(p, false) && state != null && !state.isAir() && i % 3 == 0 && mc.level != null) {
                mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), g.x, g.y + 0.2, g.z, p.vx, p.vy, p.vz);
            }
        }
        // a smoke column rising for 2.5 seconds
        if (s.first()) {
            VfxRenderer.add(VfxEmitter.of(age -> {
                if (age % 3 == 0) {
                    double h = 0.4 + age * 0.06;
                    VfxParticle puff = ctx.particle(g.add((ctx.geo.nextDouble() - 0.5) * 0.8, h, (ctx.geo.nextDouble() - 0.5) * 0.8),
                            VfxTextures.SMOKE_PUFF, new int[]{0x4A433D, SMOKE, 0x8C847C}, false, 0.9f + age * 0.012f, ctx.life(34));
                    puff.vy = 0.07;
                    puff.drag = 0.97;
                    puff.alpha = 0.7f;
                    puff.emissive = false;
                    puff.sizeCurve = VfxParticle.SizeCurve.GROW;
                    puff.growTo = 2.6f;
                    puff.roll = (float) (ctx.deco.nextDouble() * Math.PI * 2);
                    puff.rollSpeed = (float) ((ctx.deco.nextDouble() - 0.5) * 0.04);
                    ctx.add(puff, false);
                }
                return age < 50;
            }));
        }
        long now = now();
        if (run.sound(now)) FxSound.play("minecraft:entity.generic.explode", at, s.first() ? 3f : 1.6f, s.first() ? 0.75f : 1f);
        // shake from the barrage centre (full for whom it hits), one flash for the whole barrage
        var me = mc.player;
        if (me == null) return;
        double d = me.position().distanceTo(s.centre());
        double share = !FxClient.isLocal(run.b.caster()) && FxClient.affected(run.b.caster()) ? 1 : 1 - d / 32;
        if (share > 0) FxCamera.shake((s.first() ? 0.45 : 0.2) * share);
        if (s.first() && !run.flashed && d < 24) {
            run.flashed = true;
            FxCamera.flash();
        }
    }

    /** Where the spectacle tier shows this impact: the first shell's full show at the barrage centre, the rest where they land. */
    static Vec3 spectacleFocus(Shell s, Vec3 focus) {
        if (s.run().centred) return focus;
        s.run().centred = true;
        return s.centre();
    }

    static void clear() {
        runs.clear();
    }
}
