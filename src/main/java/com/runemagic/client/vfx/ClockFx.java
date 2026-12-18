package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

/** The Escapement: a clock wheel that jumps one tooth at each beat, on the ground where it beats or at the wand. */
final class ClockFx {

    private ClockFx() {
    }

    /** The wheel on the ground. It is struck at every beat, and opens at the last. */
    static void wheel(FxContext ctx, Vec3 at, int beats, int ticks, int rgb) {
        Vec3 g = FxContext.ground(at, 4);
        Vec3 c = (g != null ? g : at).add(0, 0.04, 0);
        int life = beats * ticks;
        VfxDecal band = VfxDecal.flat(c, 2.1f, VfxTextures.CIRCLE_TICKS, rgb);
        VfxDecal gear = VfxDecal.flat(c.add(0, 0.01, 0), 1.35f, VfxTextures.SKY_GEAR, 0xFFD98A);
        VfxDecal hand = VfxDecal.flat(c.add(0, 0.02, 0), 0.26f, VfxTextures.CLOCK_HAND, 0xFFFFFF);
        hand.aspect = 4;
        band.additive = true;
        band.alpha = 0.9f;
        gear.alpha = 0.85f;
        for (VfxDecal d : new VfxDecal[]{band, gear, hand}) {
            d.popTicks = 4;
            d.holdTicks = life;
            d.fadeTicks = 8;
            d.tell = true;
            VfxRenderer.add(d);
        }
        // the hand goes once round over the burst; it leans back, then jumps
        float step = 360f / beats;
        VfxRenderer.add(VfxEmitter.of(age -> {
            int in = age % ticks;
            double turned = age / ticks + (in >= ticks - 2 ? -0.12 : in == 0 && age > 0 ? -0.35 : 0);
            hand.angle = (float) (turned * step);
            gear.angle = -hand.angle;
            band.angle = hand.angle * 0.5f;
            if (age > 0 && in == 0) strike(ctx, c, age / ticks, beats, rgb);
            return age < life;
        }));
    }

    private static void strike(FxContext ctx, Vec3 c, int k, int beats, int rgb) {
        boolean last = k >= beats;
        ctx.ring(c.add(0, 0.03, 0), null, last ? 3.4f : 2.3f, false, last ? 0xFFE9B0 : rgb, true, last ? 10 : 6, last ? 0.95f : 0.6f);
        click(c, k, beats);
    }

    /** A beat that leaves the wand: a small wheel across the aim, one tooth further each time. */
    static void atWand(FxContext ctx, Vec3 tip, Vec3 dir, int k, int beats, int rgb) {
        ShapeFx.Frame f = ShapeFx.Frame.of(dir);
        boolean last = k >= beats;
        Vec3 c = tip.add(dir.normalize().scale(0.35));
        VfxDecal wheel = new VfxDecal(c, f.right(), f.up(), last ? 0.46f : 0.3f, VfxTextures.CIRCLE_TICKS, rgb);
        VfxDecal gear = new VfxDecal(c.add(dir.normalize().scale(0.05)), f.right(), f.up(), last ? 0.3f : 0.2f, VfxTextures.PLANET_COG, 0xFFD98A);
        wheel.additive = true;
        wheel.angle = wheel.pAngle = 360f * k / beats;
        gear.angle = gear.pAngle = -wheel.angle;
        for (VfxDecal d : new VfxDecal[]{wheel, gear}) {
            d.popTicks = 2;
            d.holdTicks = last ? 6 : 2;
            d.fadeTicks = 4;
            ctx.add(d, false);
        }
        click(c, k, beats);
    }

    private static void click(Vec3 at, int k, int beats) {
        boolean last = k >= beats;
        FxSound.play("minecraft:block.comparator.click", at, 0.5f, 0.8f + 0.7f * k / Math.max(1, beats));
        if (last) FxSound.play("minecraft:block.bell.use", at, 0.35f, 1.6f);
    }
}
